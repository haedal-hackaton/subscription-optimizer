package com.example.suboptimizer

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeUsageTrendTest {
    private val today = LocalDate.of(2026, 11, 22)
    private val oldest = today.minusDays(21)

    @Test
    fun archivesCompletedYouTubeDatesOnlyWithPositiveObservedTime() {
        val window = UsageWindow(Instant.parse("2026-11-22T04:00:00Z"), ZoneId.of("Asia/Seoul"))
        val snapshot = UsageSnapshot(window, mapOf(
            YOUTUBE_PACKAGE_NAME to listOf(0L, 60_000L, 0L, 0L, 90_000L, 0L, 150_000L),
            "other.app" to List(7) { 500_000L }
        ), emptyList())
        assertEquals(
            listOf(
                YouTubeUsageDay(today.minusDays(5), window.zone.id, 60_000L),
                YouTubeUsageDay(today.minusDays(2), window.zone.id, 90_000L)
            ),
            completedYouTubeUsage(snapshot)
        )
    }

    @Test
    fun comparesOnlyMatchedWeekdaysAndReportsMeasuredWeeklyTotals() {
        val archive = (0..2).flatMap { week -> entries(week, 0..3, (9L - week * 2L) * 60_000L) } +
            entries(0, 6..6, 60_000L) +
            entries(2, 4..4, 300_000L)
        val summary = youtubeUsageSummary(archive, today, ZoneOffset.UTC)

        assertEquals(listOf(5, 4, 5), summary.weeks.map { it.observedDays })
        assertEquals(listOf(2_220_000L, 1_680_000L, 1_500_000L), summary.weeks.map { it.observedMillis })
        assertEquals(4, summary.decline?.matchedDays)
        assertEquals(listOf(2_160_000L, 1_680_000L, 1_200_000L), summary.decline?.weeklyMillis)
    }

    @Test
    fun ignoresIncompleteDayOtherZonesAndSparseOrFlatTrends() {
        val sparse = (0..2).flatMap { week -> entries(week, 0..2, (9L - week) * 60_000L) }
        val otherZone = YouTubeUsageDay(oldest.plusDays(3), "Asia/Seoul", 600_000L)
        val todayEntry = YouTubeUsageDay(today, ZoneOffset.UTC.id, 600_000L)

        val summary = youtubeUsageSummary(sparse + otherZone + todayEntry, today, ZoneOffset.UTC)
        assertEquals(listOf(3, 3, 3), summary.weeks.map { it.observedDays })
        assertNull(summary.decline)

        val flat = (0..2).flatMap { week -> entries(week, 0..3, 600_000L) }
        assertNull(youtubeUsageSummary(flat, today, ZoneOffset.UTC).decline)
        assertTrue(youtubeUsageSummary(emptyList(), today, ZoneOffset.UTC).weeks.all { it.observedMillis == null })
    }

    @Test
    fun withholdsReviewWhenExtraObservedTimeReversesTheDecline() {
        val archive = (0..2).flatMap { week -> entries(week, 0..3, (9L - week * 2L) * 60_000L) } +
            entries(2, 4..4, 3_600_000L)
        assertNull(youtubeUsageSummary(archive, today, ZoneOffset.UTC).decline)
    }

    @Test
    fun omitsDeclinesSmallerThanAVisibleMinutePerWeek() {
        val slight = (0..2).flatMap { week -> entries(week, 0..3, 60_000L - week) }
        assertNull(youtubeUsageSummary(slight, today, ZoneOffset.UTC).decline)
    }

    @Test
    fun requiresAnExplicitPremiumCatalogEntryAndYouTubeAppLink() {
        val linked = Subscription(
            "YouTube Premium", 10_000L, BillingCycle.MONTHLY, today,
            appPackageName = YOUTUBE_PACKAGE_NAME, catalogServiceId = CatalogService.YOUTUBE_PREMIUM.id
        )
        assertTrue(linked.hasLinkedYouTubeUsage())
        assertFalse(linked.copy(catalogServiceId = null).hasLinkedYouTubeUsage())
        assertFalse(linked.copy(appPackageName = null).hasLinkedYouTubeUsage())
        assertFalse(linked.copy(appPackageName = "com.spotify.music").hasLinkedYouTubeUsage())
    }

    private fun entries(week: Int, offsets: IntRange, millis: Long): List<YouTubeUsageDay> =
        offsets.map { day ->
            YouTubeUsageDay(oldest.plusDays(week * 7L + day), ZoneOffset.UTC.id, millis)
        }
}
