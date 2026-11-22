package com.example.suboptimizer

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class YouTubeUsageHistoryStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun preservesMeasuredHistoryAcrossReopeningAndDoesNotOverwriteWithMissingValues() = runBlocking {
        val firstJob = Job()
        val reopenedJob = Job()
        try {
            val first = open(firstJob)
            first.record(snapshot("2026-11-22", "Asia/Seoul", 120_000L))
            first.record(snapshot("2026-11-22", "UTC", 180_000L))
            firstJob.cancelAndJoin()

            val reopened = open(reopenedJob)
            reopened.record(snapshot("2026-11-22", "Asia/Seoul", 0L))
            reopened.record(snapshot("2026-11-22", "Asia/Seoul", 60_000L))
            val day = LocalDate.of(2026, 11, 21)
            assertEquals(
                setOf(YouTubeUsageDay(day, "Asia/Seoul", 120_000L), YouTubeUsageDay(day, "UTC", 180_000L)),
                reopened.history.first().toSet()
            )

            reopened.record(snapshot("2026-11-22", "Asia/Seoul", 240_000L))
            assertEquals(
                240_000L,
                reopened.history.first().single { it.zoneId == "Asia/Seoul" }.foregroundMillis
            )
            reopened.record(snapshot("2027-02-01", "Asia/Seoul", 0L))
            assertTrue(reopened.history.first().isEmpty())
        } finally {
            firstJob.cancelAndJoin()
            reopenedJob.cancelAndJoin()
        }
    }

    private fun snapshot(date: String, zoneId: String, yesterday: Long): UsageSnapshot {
        val window = UsageWindow(Instant.parse("${date}T05:00:00Z"), ZoneId.of(zoneId))
        val values = List(7) { if (it == 5) yesterday else 0L }
        return UsageSnapshot(window, mapOf(YOUTUBE_PACKAGE_NAME to values), emptyList())
    }

    private fun open(job: Job) = YouTubeUsageHistoryStore(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            folder.root.resolve("youtube_usage.preferences_pb")
        }
    )
}
