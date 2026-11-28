package com.example.suboptimizer

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UsageHistoryStoreTest {
    private val youtube = YOUTUBE_PACKAGE_NAME
    private val netflix = "com.netflix.mediaclient"

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun preservesMeasuredHistoryAcrossReopeningAndDoesNotOverwriteWithMissingValues() = runBlocking {
        val firstJob = Job()
        val reopenedJob = Job()
        try {
            val first = UsageHistoryStore(open(firstJob))
            first.record(snapshot("2026-11-22", "Asia/Seoul", 120_000L), setOf(youtube))
            first.record(snapshot("2026-11-22", "UTC", 180_000L), setOf(youtube))
            firstJob.cancelAndJoin()

            val reopened = UsageHistoryStore(open(reopenedJob))
            reopened.record(snapshot("2026-11-22", "Asia/Seoul", 0L), setOf(youtube))
            val unchanged = reopened.record(snapshot("2026-11-22", "Asia/Seoul", 60_000L), setOf(youtube))
            val day = LocalDate.of(2026, 11, 21)
            assertEquals(
                setOf(ObservedUsageDay(day, "Asia/Seoul", 120_000L), ObservedUsageDay(day, "UTC", 180_000L)),
                unchanged.getValue(youtube).toSet()
            )

            val updated = reopened.record(snapshot("2026-11-22", "Asia/Seoul", 240_000L), setOf(youtube))
            assertEquals(
                240_000L,
                updated.getValue(youtube).single { it.zoneId == "Asia/Seoul" }.foregroundMillis
            )
            val expired = reopened.record(snapshot("2027-02-01", "Asia/Seoul", 0L), setOf(youtube))
            assertTrue(expired.getValue(youtube).isEmpty())
        } finally {
            firstJob.cancelAndJoin()
            reopenedJob.cancelAndJoin()
        }
    }

    @Test
    fun retainsTheEarliestDayOfTheSixtyDayInsightWindow() = runBlocking {
        val job = Job()
        try {
            val store = UsageHistoryStore(open(job))
            store.record(snapshot("2027-01-01", "UTC", 60_000L), setOf(youtube))
            store.record(snapshot("2027-01-02", "UTC", 120_000L), setOf(youtube))
            val history = store.record(snapshot("2027-03-02", "UTC", 0L), setOf(youtube))
            assertEquals(listOf(ObservedUsageDay(LocalDate.of(2027, 1, 1), "UTC", 120_000L)), history.getValue(youtube))
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun keepsNetflixSeparateFromLegacyYouTubeHistoryAcrossReopening() = runBlocking {
        val firstJob = Job()
        val reopenedJob = Job()
        try {
            val preferences = open(firstJob)
            preferences.edit { it[stringSetPreferencesKey("observed_days")] = setOf("2026-11-21|UTC|120000") }
            val store = UsageHistoryStore(preferences)
            val bothApps = snapshot("2026-11-22", "UTC", 90_000L, 300_000L)
            val youtubeOnly = store.record(bothApps, setOf(youtube))
            assertEquals(listOf(120_000L), youtubeOnly.getValue(youtube).map { it.foregroundMillis })
            val noEvents = snapshot("2026-11-22", "UTC", 0L)
            assertTrue(store.record(noEvents, setOf(netflix)).getValue(netflix).isEmpty())
            store.record(bothApps, setOf(youtube, netflix))
            firstJob.cancelAndJoin()

            val history = UsageHistoryStore(open(reopenedJob)).record(noEvents, setOf(youtube, netflix))
            val yesterday = LocalDate.of(2026, 11, 21)
            assertEquals(listOf(ObservedUsageDay(yesterday, "UTC", 120_000L)), history.getValue(youtube))
            assertEquals(listOf(ObservedUsageDay(yesterday, "UTC", 300_000L)), history.getValue(netflix))
        } finally {
            firstJob.cancelAndJoin()
            reopenedJob.cancelAndJoin()
        }
    }

    @Test
    fun recordsCompletedUsageForALegacyPackageWithoutSavingOtherAppsOrToday() = runBlocking {
        val job = Job()
        try {
            val store = UsageHistoryStore(open(job))
            val window = UsageWindow(Instant.parse("2026-11-22T05:00:00Z"), ZoneId.of("Asia/Seoul"))
            val packageName = "com.example.legacy"
            val snapshot = UsageSnapshot(window, mapOf(
                packageName to listOf(0L, 0L, 0L, 0L, 0L, 240_000L, 60_000L),
                YOUTUBE_PACKAGE_NAME to List(7) { 360_000L }
            ), emptyList())

            val history = store.record(snapshot, setOf(packageName))
            assertEquals(
                mapOf(packageName to listOf(ObservedUsageDay(window.dates[5], window.zone.id, 240_000L))),
                history
            )
            val noNewEvents = snapshot.copy(dailyByPackage = emptyMap())
            assertEquals(history, store.record(noNewEvents, setOf(packageName)))
        } finally {
            job.cancelAndJoin()
        }
    }

    private fun snapshot(date: String, zoneId: String, yesterday: Long, netflixYesterday: Long = 0L): UsageSnapshot {
        val window = UsageWindow(Instant.parse("${date}T05:00:00Z"), ZoneId.of(zoneId))
        val values = mapOf(
            youtube to List(7) { if (it == 5) yesterday else 0L },
            netflix to List(7) { if (it == 5) netflixYesterday else 0L }
        )
        return UsageSnapshot(window, values, emptyList())
    }

    private fun open(job: Job) =
        PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            folder.root.resolve("youtube_usage.preferences_pb")
        }
}
