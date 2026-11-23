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
import androidx.datastore.preferences.preferencesDataStore
import java.security.KeyStore
import java.security.GeneralSecurityException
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
    val manual: MyBoxReading?
)

internal class MyBoxStore(
    private val store: DataStore<Preferences>,
    private val credentials: MyBoxTokenCipher,
    private val fetchQuota: suspend (String) -> MyBoxQuota = ::fetchMyBoxQuota
) {
    constructor(context: Context) : this(context.applicationContext.myBoxDataStore, MyBoxTokenCipher())

    private val tokenKey = stringPreferencesKey("encrypted_token")
    private val apiReading = MyBoxReadingKeys("api")
    private val manualReading = MyBoxReadingKeys("manual")

    val storage = store.data.map { preferences ->
        MyBoxStorage(preferences[tokenKey] != null, apiReading.read(preferences), manualReading.read(preferences))
    }

    suspend fun connect(input: String) {
        val token = requireNotNull(cleanMyBoxToken(input)) { "MYBOX에서 발급한 개인 액세스 토큰을 붙여넣어 주세요." }
        val quota = fetchQuota(token)
        val encoded = withContext(Dispatchers.IO) { credentials.encrypt(token) }
        store.edit { preferences ->
            preferences[tokenKey] = encoded
            apiReading.write(preferences, MyBoxReading(quota, System.currentTimeMillis()))
        }
    }

    suspend fun refresh(onlyIfStale: Boolean = false) {
        val preferences = store.data.first()
        val encoded = preferences[tokenKey] ?: return
        val previous = apiReading.read(preferences)
        if (onlyIfStale && previous != null &&
            System.currentTimeMillis() - previous.checkedAtMillis in 0 until AUTO_REFRESH_AFTER_MILLIS
        ) return
        val token = withContext(Dispatchers.IO) { credentials.decrypt(encoded) }
        val quota = fetchQuota(token)
        store.edit {
            if (it[tokenKey] == encoded) apiReading.write(it, MyBoxReading(quota, System.currentTimeMillis()))
        }
    }

    suspend fun disconnect() {
        store.edit {
            it.remove(tokenKey)
            apiReading.clear(it)
        }
    }

    suspend fun saveManual(quota: MyBoxQuota) {
        store.edit { manualReading.write(it, MyBoxReading(quota, System.currentTimeMillis())) }
    }

    suspend fun clearManual() {
        store.edit { manualReading.clear(it) }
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
