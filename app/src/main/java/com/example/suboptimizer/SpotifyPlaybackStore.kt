package com.example.suboptimizer

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.spotifyPlaybackDataStore by preferencesDataStore(name = "spotify_playback")

internal data class SpotifyPlaybackSettings(val enabled: Boolean, val revision: Long)

internal data class SpotifyPlaybackSnapshot(
    val settings: SpotifyPlaybackSettings,
    val dailyMillis: Map<LocalDate, Long>
)

internal class SpotifyPlaybackStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.spotifyPlaybackDataStore)

    private val enabledKey = booleanPreferencesKey("enabled")
    private val revisionKey = longPreferencesKey("revision")
    private val dailyKey = stringSetPreferencesKey("daily_millis")

    val snapshot: Flow<SpotifyPlaybackSnapshot> = dataStore.data.map { preferences ->
        SpotifyPlaybackSnapshot(
            SpotifyPlaybackSettings(preferences[enabledKey] == true, preferences[revisionKey] ?: 0L),
            decode(preferences)
        )
    }

    suspend fun setEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            if ((preferences[enabledKey] == true) == enabled) return@edit
            preferences[enabledKey] = enabled
            preferences[revisionKey] = (preferences[revisionKey] ?: 0L) + 1L
        }
    }

    suspend fun clearHistory() {
        dataStore.edit { preferences ->
            preferences.remove(dailyKey)
            preferences[revisionKey] = (preferences[revisionKey] ?: 0L) + 1L
        }
    }

    suspend fun record(revision: Long, daily: Map<LocalDate, Long>, today: LocalDate) {
        if (daily.isEmpty()) return
        val cutoff = today.minusDays(6)
        dataStore.edit { preferences ->
            if (preferences[enabledKey] != true || preferences[revisionKey] != revision) return@edit
            val totals = decode(preferences).filterKeys { !it.isBefore(cutoff) }.toMutableMap()
            for ((date, millis) in daily) {
                totals[date] = (totals[date] ?: 0L) + millis
            }
            preferences[dailyKey] = totals.mapTo(mutableSetOf()) { (date, millis) -> "$date|$millis" }
        }
    }

    private fun decode(preferences: Preferences): Map<LocalDate, Long> =
        preferences[dailyKey].orEmpty().associate { value ->
            val (date, millis) = value.split('|', limit = 2)
            LocalDate.parse(date) to millis.toLong()
        }
}
