package com.example.suboptimizer

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SpotifyPlaybackStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val today = LocalDate.of(2026, 11, 23)

    @Test
    fun storesOnlyOptedInIntervalsAndRejectsOldWritesAfterTurningOffOrClearing() = runBlocking {
        val job = Job()
        try {
            val store = open(job)
            val initial = store.snapshot.first()
            assertFalse(initial.settings.enabled)
            store.record(initial.settings.revision, mapOf(today to 5_000L), today)
            assertTrue(store.snapshot.first().dailyMillis.isEmpty())

            store.setEnabled(true)
            val active = store.snapshot.first().settings.revision
            store.record(active, mapOf(today to 20_000L), today)
            store.record(active, mapOf(today to 10_000L), today)
            store.setEnabled(false)
            store.record(active, mapOf(today to 60_000L), today)
            assertEquals(mapOf(today to 30_000L), store.snapshot.first().dailyMillis)

            store.setEnabled(true)
            val beforeClear = store.snapshot.first().settings.revision
            store.clearHistory()
            store.record(beforeClear, mapOf(today to 60_000L), today)
            val afterClear = store.snapshot.first()
            assertTrue(afterClear.settings.enabled)
            assertTrue(afterClear.dailyMillis.isEmpty())
            store.record(afterClear.settings.revision, mapOf(today to 10_000L), today)
            assertEquals(mapOf(today to 10_000L), store.snapshot.first().dailyMillis)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun restoresSavedTotalsAndExpiresDaysOutsideTheSevenDayWindow() = runBlocking {
        val firstJob = Job()
        val reopenedJob = Job()
        try {
            val store = open(firstJob)
            val oldest = today.minusDays(7)
            store.setEnabled(true)
            val revision = store.snapshot.first().settings.revision
            store.record(revision, mapOf(oldest to 15_000L), oldest)
            store.record(revision, mapOf(today.minusDays(6) to 20_000L, today to 25_000L), today)
            firstJob.cancelAndJoin()

            val loaded = open(reopenedJob).snapshot.first()
            assertTrue(loaded.settings.enabled)
            assertEquals(mapOf(today.minusDays(6) to 20_000L, today to 25_000L), loaded.dailyMillis)
        } finally {
            firstJob.cancelAndJoin()
            reopenedJob.cancelAndJoin()
        }
    }

    private fun open(job: Job) = SpotifyPlaybackStore(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            folder.root.resolve("spotify_playback.preferences_pb")
        }
    )
}
