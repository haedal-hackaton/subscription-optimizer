package com.example.suboptimizer

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.time.Duration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.naverRewardDataStore by preferencesDataStore(name = "naver_rewards")

internal data class NaverRewardEvent(val atMillis: Long, val points: Long, val referenceKey: String? = null)

internal data class NaverRewardSnapshot(
    val enabledSince: Long?,
    val credited: List<NaverRewardEvent>,
    val latestWithoutReference: NaverRewardEvent?
)

internal class NaverRewardStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.naverRewardDataStore)

    private val startKey = longPreferencesKey("enabled_since")
    private val creditedKey = stringSetPreferencesKey("credited")
    private val lastWithoutReferenceKey = stringPreferencesKey("last_without_reference")

    val snapshot: Flow<NaverRewardSnapshot> = dataStore.data.map { preferences ->
        NaverRewardSnapshot(
            preferences[startKey],
            decodeCredited(preferences),
            preferences[lastWithoutReferenceKey]?.let { value ->
                val (at, points) = value.split('|', limit = 2)
                NaverRewardEvent(at.toLong(), points.toLong())
            }
        )
    }

    suspend fun setEnabled(enabled: Boolean, now: Long = System.currentTimeMillis()) {
        dataStore.edit { preferences ->
            if (enabled) {
                if (preferences[startKey] == null) preferences[startKey] = now
            } else {
                preferences.remove(startKey)
            }
        }
    }

    suspend fun clearHistory(now: Long = System.currentTimeMillis()) {
        dataStore.edit { preferences ->
            preferences.remove(creditedKey)
            preferences.remove(lastWithoutReferenceKey)
            if (preferences[startKey] != null) preferences[startKey] = now
        }
    }

    suspend fun record(notice: NaverRewardNotice, postedAt: Long) {
        dataStore.edit { preferences ->
            val enabledSince = preferences[startKey] ?: return@edit
            if (postedAt < enabledSince) return@edit
            val reference = notice.referenceKey
            if (reference == null) {
                val lastAt = preferences[lastWithoutReferenceKey]?.substringBefore('|')?.toLongOrNull()
                if (lastAt == null || postedAt >= lastAt) {
                    preferences[lastWithoutReferenceKey] = "$postedAt|${notice.points}"
                }
                return@edit
            }
            val cutoff = postedAt - Duration.ofDays(120).toMillis()
            val credited = decodeCredited(preferences).filter { it.atMillis >= cutoff }
            if (credited.any { it.referenceKey == reference }) return@edit
            preferences[creditedKey] = (credited + NaverRewardEvent(postedAt, notice.points, reference))
                .mapTo(mutableSetOf()) { "${it.referenceKey}|${it.atMillis}|${it.points}" }
        }
    }

    private fun decodeCredited(preferences: Preferences) = preferences[creditedKey].orEmpty().map { value ->
        val (key, at, points) = value.split('|', limit = 3)
        NaverRewardEvent(at.toLong(), points.toLong(), key)
    }
}
