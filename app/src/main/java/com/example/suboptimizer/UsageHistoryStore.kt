package com.example.suboptimizer

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.time.LocalDate

// Keep the existing file and YouTube key so users retain previously recorded days.
private val Context.usageHistoryDataStore by preferencesDataStore(name = "youtube_usage")

internal class UsageHistoryStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.usageHistoryDataStore)

    suspend fun record(
        snapshot: UsageSnapshot,
        services: Set<CatalogService>
    ): Map<CatalogService, List<ObservedUsageDay>> {
        if (services.isEmpty()) return emptyMap()

        val cutoff = snapshot.window.dates.last().minusDays(56)
        val updated = dataStore.edit { preferences ->
            for (service in services) {
                val packageName = requireNotNull(service.app).packageName
                val usageDaysKey = usageDaysKey(service)
                val previous = decode(preferences[usageDaysKey]).filter { !it.date.isBefore(cutoff) }
                val byDateAndZone = previous.associateByTo(mutableMapOf()) { it.date to it.zoneId }
                for (day in completedUsage(snapshot, packageName)) {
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
        return services.associateWith { decode(updated[usageDaysKey(it)]) }
    }

    private fun usageDaysKey(service: CatalogService): Preferences.Key<Set<String>> =
        stringSetPreferencesKey(if (service == CatalogService.YOUTUBE_PREMIUM) "observed_days" else "${service.id}_observed_days")

    private fun decode(values: Set<String>?): List<ObservedUsageDay> =
        values.orEmpty().map { value ->
            val (date, zone, millis) = value.split('|', limit = 3)
            ObservedUsageDay(LocalDate.parse(date), zone, millis.toLong())
        }
}
