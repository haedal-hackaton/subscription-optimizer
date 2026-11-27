package com.example.suboptimizer

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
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

class PlaybackStoreTest {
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
    fun millieOptInAndClearLeaveLegacySpotifyPreferencesIntact() = runBlocking {
        val job = Job()
        try {
            val data = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
                folder.root.resolve("spotify_playback.preferences_pb")
            }
            data.edit {
                it[booleanPreferencesKey("enabled")] = true
                it[longPreferencesKey("revision")] = 8L
                it[stringSetPreferencesKey("daily_millis")] = setOf("$today|12000")
            }
            val spotify = PlaybackStore(data, CatalogService.SPOTIFY)
            val millie = PlaybackStore(data, CatalogService.MILLIE)
            assertTrue(spotify.snapshot.first().settings.enabled)
            assertFalse(millie.snapshot.first().settings.enabled)
            assertTrue(millie.snapshot.first().dailyMillis.isEmpty())

            millie.setEnabled(true)
            val revision = millie.snapshot.first().settings.revision
            millie.record(revision, mapOf(today to 32_000L), today)
            assertEquals(mapOf(today to 32_000L), millie.snapshot.first().dailyMillis)
            millie.clearHistory()
            millie.setEnabled(false)
            millie.record(revision, mapOf(today to 1_000L), today)

            assertTrue(millie.snapshot.first().dailyMillis.isEmpty())
            val legacy = spotify.snapshot.first()
            assertTrue(legacy.settings.enabled)
            assertEquals(8L, legacy.settings.revision)
            assertEquals(mapOf(today to 12_000L), legacy.dailyMillis)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun restoresSpotifyTotalsAndExpiresDaysBeyondSixtyCompletedDays() = runBlocking {
        val firstJob = Job()
        val reopenedJob = Job()
        try {
            val store = open(firstJob)
            val outsideWindow = today.minusDays(61)
            val oldest = today.minusDays(60)
            store.setEnabled(true)
            val revision = store.snapshot.first().settings.revision
            store.record(revision, mapOf(outsideWindow to 10_000L), outsideWindow)
            store.record(revision, mapOf(oldest to 15_000L), oldest)
            store.record(revision, mapOf(today.minusDays(29) to 20_000L, today to 25_000L), today)
            firstJob.cancelAndJoin()

            val loaded = open(reopenedJob).snapshot.first()
            assertTrue(loaded.settings.enabled)
            assertEquals(mapOf(oldest to 15_000L, today.minusDays(29) to 20_000L, today to 25_000L), loaded.dailyMillis)
        } finally {
            firstJob.cancelAndJoin()
            reopenedJob.cancelAndJoin()
        }
    }

    @Test
    fun millieRetainsEnoughHistoryForInsightsAndKeepsThirtyDayDisplay() = runBlocking {
        val firstJob = Job()
        val reopenedJob = Job()
        try {
            val millie = open(firstJob, CatalogService.MILLIE)
            val outsideWindow = today.minusDays(61)
            val firstDay = today.minusDays(60)
            val firstDisplayDay = today.minusDays(29)
            val recentDay = today.minusDays(6)
            millie.setEnabled(true)
            val revision = millie.snapshot.first().settings.revision
            millie.record(revision, mapOf(outsideWindow to 15_000L), outsideWindow)
            millie.record(revision, mapOf(firstDay to 10_000L), firstDay)
            millie.record(revision, mapOf(firstDisplayDay to 5_000L, recentDay to 20_000L, today to 25_000L), today)
            firstJob.cancelAndJoin()

            val restored = open(reopenedJob, CatalogService.MILLIE).snapshot.first()
            assertTrue(restored.settings.enabled)
            assertEquals(mapOf(firstDay to 10_000L, firstDisplayDay to 5_000L, recentDay to 20_000L, today to 25_000L), restored.dailyMillis)
            assertEquals(45_000L, observedPlaybackPeriod(restored.dailyMillis, today, UsagePeriod.WEEK).totalMillis)
            assertEquals(50_000L, observedPlaybackPeriod(restored.dailyMillis, today, UsagePeriod.MONTH).totalMillis)
        } finally {
            firstJob.cancelAndJoin()
            reopenedJob.cancelAndJoin()
        }
    }

    @Test
    fun youtubeMusicStoresThirtyDaysIndependentlyOfSpotify() = runBlocking {
        val job = Job()
        try {
            val data = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
                folder.root.resolve("spotify_playback.preferences_pb")
            }
            val spotify = PlaybackStore(data, CatalogService.SPOTIFY)
            val music = PlaybackStore(data, CatalogService.YOUTUBE_PREMIUM)
            spotify.setEnabled(true)
            val spotifyRevision = spotify.snapshot.first().settings.revision
            spotify.record(spotifyRevision, mapOf(today to 45_000L), today)
            assertFalse(music.snapshot.first().settings.enabled)
            assertTrue(music.snapshot.first().dailyMillis.isEmpty())

            music.setEnabled(true)
            val musicRevision = music.snapshot.first().settings.revision
            val previous = today.minusDays(30)
            val cutoff = today.minusDays(29)
            music.record(musicRevision, mapOf(previous to 8_000L), previous)
            music.record(musicRevision, mapOf(cutoff to 12_000L, today to 21_000L), today)
            assertEquals(mapOf(cutoff to 12_000L, today to 21_000L), music.snapshot.first().dailyMillis)

            music.clearHistory()
            assertTrue(music.snapshot.first().dailyMillis.isEmpty())
            assertEquals(mapOf(today to 45_000L), spotify.snapshot.first().dailyMillis)
        } finally {
            job.cancelAndJoin()
        }
    }

    private fun open(job: Job, service: CatalogService = CatalogService.SPOTIFY) = PlaybackStore(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            folder.root.resolve("spotify_playback.preferences_pb")
        },
        service
    )
}
