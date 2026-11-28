package com.example.suboptimizer

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.security.KeyStore
import java.security.GeneralSecurityException
import java.time.LocalDate
import java.time.ZoneId
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val Context.myBoxDataStore by preferencesDataStore(name = "mybox_storage")
private const val AUTO_REFRESH_AFTER_MILLIS = 15 * 60 * 1_000L

internal data class MyBoxReading(val quota: MyBoxQuota, val checkedAtMillis: Long)

internal data class MyBoxStorage(
    val connected: Boolean,
    val automatic: MyBoxReading?,
    val manual: MyBoxReading?,
    val officialHistory: Map<LocalDate, MyBoxReading>,
    val planKind: MyBoxPlanKind? = null
)

internal class MyBoxStore(
    private val store: DataStore<Preferences>,
    private val credentials: MyBoxTokenCipher,
    private val now: () -> Long = System::currentTimeMillis,
    private val fetchQuota: suspend (String) -> MyBoxQuota = ::fetchMyBoxQuota
) {
    constructor(context: Context) : this(context.applicationContext.myBoxDataStore, MyBoxTokenCipher())

    private val tokenKey = stringPreferencesKey("encrypted_token")
    private val apiHistoryKey = stringSetPreferencesKey("api_daily_history")
    private val planKindKey = stringPreferencesKey("plan_kind")
    private val apiReading = MyBoxReadingKeys("api")
    private val manualReading = MyBoxReadingKeys("manual")

    val storage = store.data.map { preferences ->
        MyBoxStorage(
            preferences[tokenKey] != null,
            apiReading.read(preferences),
            manualReading.read(preferences),
            readOfficialHistory(preferences, ZoneId.systemDefault()),
            MyBoxPlanKind.entries.firstOrNull { it.name == preferences[planKindKey] }
        )
    }

    suspend fun connect(input: String) {
        val token = requireNotNull(cleanMyBoxToken(input)) { "MYBOX에서 발급한 개인 액세스 토큰을 붙여넣어 주세요." }
        val quota = fetchQuota(token)
        val encoded = withContext(Dispatchers.IO) { credentials.encrypt(token) }
        store.edit { preferences ->
            preferences[tokenKey] = encoded
            preferences.remove(planKindKey)
            // The quota endpoint does not identify the account for a newly entered token.
            writeOfficialReading(preferences, quota, emptyMap(), ZoneId.systemDefault())
        }
    }

    suspend fun refresh(onlyIfStale: Boolean = false) {
        val preferences = store.data.first()
        val encoded = preferences[tokenKey] ?: return
        val previous = apiReading.read(preferences)
        if (onlyIfStale && previous != null &&
            now() - previous.checkedAtMillis in 0 until AUTO_REFRESH_AFTER_MILLIS
        ) return
        val token = withContext(Dispatchers.IO) { credentials.decrypt(encoded) }
        val quota = fetchQuota(token)
        store.edit { current ->
            if (current[tokenKey] == encoded) {
                val zone = ZoneId.systemDefault()
                writeOfficialReading(current, quota, readOfficialHistory(current, zone), zone)
            }
        }
    }

    suspend fun disconnect() {
        store.edit {
            it.remove(tokenKey)
            it.remove(apiHistoryKey)
            it.remove(planKindKey)
            apiReading.clear(it)
        }
    }

    suspend fun selectPlanKind(kind: MyBoxPlanKind) {
        store.edit { preferences ->
            if (preferences[tokenKey] != null) preferences[planKindKey] = kind.name
        }
    }

    suspend fun saveManual(quota: MyBoxQuota) {
        store.edit { manualReading.write(it, MyBoxReading(quota, now())) }
    }

    suspend fun clearManual() {
        store.edit { manualReading.clear(it) }
    }

    private fun readOfficialHistory(preferences: Preferences, zone: ZoneId): Map<LocalDate, MyBoxReading> {
        val history = preferences[apiHistoryKey]
        if (history == null) {
            // Migrate the one official reading available before history was introduced.
            val latest = apiReading.read(preferences) ?: return emptyMap()
            return recordMyBoxDay(emptyMap(), latest, zone)
        }
        return history.associate { entry ->
            val (date, checkedAt, used, quota) = entry.split('|', limit = 4)
            LocalDate.parse(date) to MyBoxReading(MyBoxQuota(used.toLong(), quota.toLong()), checkedAt.toLong())
        }
    }

    private fun writeOfficialReading(
        preferences: MutablePreferences,
        quota: MyBoxQuota,
        history: Map<LocalDate, MyBoxReading>,
        zone: ZoneId
    ) {
        val reading = MyBoxReading(quota, now())
        apiReading.write(preferences, reading)
        preferences[apiHistoryKey] = recordMyBoxDay(history, reading, zone).entries.mapTo(mutableSetOf()) { (day, saved) ->
            "$day|${saved.checkedAtMillis}|${saved.quota.usedBytes}|${saved.quota.quotaBytes}"
        }
    }
}

private class MyBoxReadingKeys(source: String) {
    private val used = longPreferencesKey("${source}_used")
    private val quota = longPreferencesKey("${source}_quota")
    private val checkedAt = longPreferencesKey("${source}_checked_at")

    fun read(preferences: Preferences): MyBoxReading? {
        val amount = preferences[used] ?: return null
        val limit = preferences[quota] ?: return null
        val time = preferences[checkedAt] ?: return null
        return MyBoxReading(MyBoxQuota(amount, limit), time)
    }

    fun write(preferences: MutablePreferences, reading: MyBoxReading) {
        preferences[used] = reading.quota.usedBytes
        preferences[quota] = reading.quota.quotaBytes
        preferences[checkedAt] = reading.checkedAtMillis
    }

    fun clear(preferences: MutablePreferences) {
        preferences.remove(used)
        preferences.remove(quota)
        preferences.remove(checkedAt)
    }
}

internal class MyBoxTokenCipher(private val alias: String = "suboptimizer_mybox_token") {
    private val encoder = Base64.getEncoder()
    private val decoder = Base64.getDecoder()

    fun encrypt(token: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        return "${encoder.encodeToString(cipher.iv)}.${encoder.encodeToString(encrypted)}"
    }

    fun decrypt(value: String): String {
        val separator = value.indexOf('.')
        if (separator <= 0) throw GeneralSecurityException("MYBOX token unavailable")
        try {
            val iv = decoder.decode(value.substring(0, separator))
            val encrypted = decoder.decode(value.substring(separator + 1))
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, iv))
            return cipher.doFinal(encrypted).toString(Charsets.UTF_8)
        } catch (_: IllegalArgumentException) {
            throw GeneralSecurityException("MYBOX token unavailable")
        }
    }

    private fun key(create: Boolean): SecretKey = synchronized(MyBoxTokenCipher::class.java) {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return@synchronized it }
        if (!create) throw java.security.KeyStoreException("MYBOX key unavailable")
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        generator.generateKey()
    }
}
