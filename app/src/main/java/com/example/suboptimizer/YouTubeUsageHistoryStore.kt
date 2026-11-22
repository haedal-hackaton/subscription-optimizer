package com.example.suboptimizer

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.youtubeUsageDataStore by preferencesDataStore(name = "youtube_usage")

internal class YouTubeUsageHistoryStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.youtubeUsageDataStore)

    private val usageDaysKey = stringSetPreferencesKey("observed_days")
    val history: Flow<List<YouTubeUsageDay>> = dataStore.data.map(::decode)

    suspend fun record(snapshot: UsageSnapshot) {
        val completed = completedYouTubeUsage(snapshot)
        val cutoff = snapshot.window.dates.last().minusDays(56)
        dataStore.edit { preferences ->
            val previous = decode(preferences).filter { !it.date.isBefore(cutoff) }
            val byDateAndZone = previous.associateByTo(mutableMapOf()) { it.date to it.zoneId }
            for (day in completed) {
                val key = day.date to day.zoneId
                val savedDay = byDateAndZone[key]
                // Android can return only the remaining events from a previously observed day.
                if (savedDay == null || day.foregroundMillis > savedDay.foregroundMillis) {
                    byDateAndZone[key] = day
                }
            }
            if (byDateAndZone.isEmpty()) {
                preferences.remove(usageDaysKey)
            } else {
                preferences[usageDaysKey] = byDateAndZone.values.mapTo(mutableSetOf()) {
                    "${it.date}|${it.zoneId}|${it.foregroundMillis}"
                }
            }
        }
    }

    private fun decode(preferences: Preferences): List<YouTubeUsageDay> =
        preferences[usageDaysKey].orEmpty().map { value ->
            val (date, zone, millis) = value.split('|', limit = 3)
            YouTubeUsageDay(LocalDate.parse(date), zone, millis.toLong())
        }
}
