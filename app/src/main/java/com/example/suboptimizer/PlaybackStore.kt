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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

// Keep the existing backing file and Spotify keys for previously stored histories.
private val Context.playbackDataStore by preferencesDataStore(name = "spotify_playback")

internal data class PlaybackSettings(val enabled: Boolean, val revision: Long)

internal data class PlaybackSnapshot(
    val settings: PlaybackSettings,
    val dailyMillis: Map<LocalDate, Long>
)

internal class PlaybackStore(private val dataStore: DataStore<Preferences>, val service: CatalogService) {
    constructor(context: Context, service: CatalogService) : this(context.applicationContext.playbackDataStore, service)

    val playbackApp = requireNotNull(service.playbackApp)

    private val keyPrefix = if (service == CatalogService.SPOTIFY) "" else "${service.id}_"
    private val enabledKey = booleanPreferencesKey("${keyPrefix}enabled")
    private val revisionKey = longPreferencesKey("${keyPrefix}revision")
    private val dailyKey = stringSetPreferencesKey("${keyPrefix}daily_millis")
    val historyPeriod = when (service) {
        CatalogService.SPOTIFY, CatalogService.YOUTUBE_PREMIUM, CatalogService.MILLIE -> UsagePeriod.MONTH
        else -> UsagePeriod.WEEK
    }

    val snapshot: Flow<PlaybackSnapshot> = dataStore.data.map { preferences ->
        PlaybackSnapshot(
            PlaybackSettings(preferences[enabledKey] == true, preferences[revisionKey] ?: 0L),
            decode(preferences)
        )
    }.distinctUntilChanged()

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
        val cutoff = when (service) {
            CatalogService.SPOTIFY, CatalogService.MILLIE -> today.minusDays(USAGE_INSIGHT_ARCHIVE_DAYS)
            else -> historyPeriod.startDate(today)
        }
        dataStore.edit { preferences ->
            if (preferences[enabledKey] != true || preferences[revisionKey] != revision) return@edit
            val totals = decode(preferences).filterKeys { it >= cutoff }.toMutableMap()
            for ((date, millis) in daily) {
                if (date in cutoff..today && millis > 0L) {
                    totals[date] = (totals[date] ?: 0L) + millis
                }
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
