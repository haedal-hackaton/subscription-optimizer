package com.example.suboptimizer

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackHistoryTest {
    private val today = LocalDate.of(2026, 11, 23)

    @Test
    fun recentPlaybackWindowsKeepMissingDaysDistinctAndIncludeToday() {
        val playback = mapOf(
            today.minusDays(30) to 6_000L,
            today.minusDays(29) to 10_000L,
            today.minusDays(7) to 20_000L,
            today.minusDays(1) to 30_000L,
            today to 40_000L,
            today.plusDays(1) to 50_000L
        )
        val week = observedPlaybackPeriod(playback, today, UsagePeriod.WEEK)
        val month = observedPlaybackPeriod(playback, today, UsagePeriod.MONTH)

        assertEquals(7, week.dailyMillis.size)
        assertEquals(2, week.observedDays)
        assertEquals(70_000L, week.totalMillis)
        assertEquals(30, month.dailyMillis.size)
        assertEquals(4, month.observedDays)
        assertEquals(100_000L, month.totalMillis)
        assertNull(month.dailyMillis[today.minusDays(28)])
        assertNull(observedPlaybackPeriod(emptyMap(), today, UsagePeriod.MONTH).totalMillis)
    }

    @Test
    fun declineRequiresComparableWeekdaysAcrossThreeCompleteWeeks() {
        val daily = mapOf(today to 10_000_000L) + recentWeeks(4)
        assertEquals(
            WeeklyUsageDecline(4, listOf(1_440_000L, 960_000L, 480_000L)),
            spotifyPlaybackDecline(PlaybackSnapshot(PlaybackSettings(true, 1), daily), today)
        )
        assertNull(spotifyPlaybackDecline(PlaybackSnapshot(PlaybackSettings(true, 1), recentWeeks(3)), today))
        assertNull(spotifyPlaybackDecline(PlaybackSnapshot(PlaybackSettings(false, 1), daily), today))
        assertNull(spotifyPlaybackDecline(PlaybackSnapshot(PlaybackSettings(true, 1), daily.mapValues { 120_000L }), today))
    }

    private fun recentWeeks(matchingDays: Int): Map<LocalDate, Long> = buildMap {
        for (week in 0..2) {
            for (day in 0 until matchingDays) {
                put(today.minusDays(21).plusDays(week * 7L + day), (3 - week) * 120_000L)
            }
        }
    }
}
