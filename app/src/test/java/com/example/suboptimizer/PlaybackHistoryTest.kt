package com.example.suboptimizer

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
    fun playbackComparisonRequiresEnabledDetectionAndSixtyDayHistory() {
        val daily = (1L..60L).associate { daysAgo ->
            today.minusDays(daysAgo) to (if (daysAgo > 30) 600_000L else 120_000L)
        }
        val enabled = PlaybackSnapshot(PlaybackSettings(true, 1), daily)
        assertNotNull(playbackMonthlyComparison(enabled, today))
        assertNull(playbackMonthlyComparison(enabled.copy(settings = PlaybackSettings(false, 1)), today))
        assertNull(playbackMonthlyComparison(enabled.copy(dailyMillis = daily.filterKeys { it >= today.minusDays(30) }), today))
    }
}
