package com.example.suboptimizer

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeeklyUsageTrendTest {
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
                ObservedUsageDay(today.minusDays(5), window.zone.id, 60_000L),
                ObservedUsageDay(today.minusDays(2), window.zone.id, 90_000L)
            ),
            completedUsage(snapshot, YOUTUBE_PACKAGE_NAME)
        )
    }

    @Test
    fun comparesOnlyMatchedWeekdaysAndReportsMeasuredWeeklyTotals() {
        val archive = (0..2).flatMap { week -> entries(week, 0..3, (9L - week * 2L) * 60_000L) } +
            entries(0, 6..6, 60_000L) +
            entries(2, 4..4, 300_000L)
        val summary = weeklyUsageSummary(archive, today, ZoneOffset.UTC)

        assertEquals(listOf(5, 4, 5), summary.weeks.map { it.observedDays })
        assertEquals(listOf(2_220_000L, 1_680_000L, 1_500_000L), summary.weeks.map { it.observedMillis })
        assertEquals(4, summary.decline?.matchedDays)
        assertEquals(listOf(2_160_000L, 1_680_000L, 1_200_000L), summary.decline?.weeklyMillis)
    }

    @Test
    fun ignoresIncompleteDayOtherZonesAndSparseOrFlatTrends() {
        val sparse = (0..2).flatMap { week -> entries(week, 0..2, (9L - week) * 60_000L) }
        val otherZone = ObservedUsageDay(oldest.plusDays(3), "Asia/Seoul", 600_000L)
        val todayEntry = ObservedUsageDay(today, ZoneOffset.UTC.id, 600_000L)

        val summary = weeklyUsageSummary(sparse + otherZone + todayEntry, today, ZoneOffset.UTC)
        assertEquals(listOf(3, 3, 3), summary.weeks.map { it.observedDays })
        assertNull(summary.decline)

        val flat = (0..2).flatMap { week -> entries(week, 0..3, 600_000L) }
        assertNull(weeklyUsageSummary(flat, today, ZoneOffset.UTC).decline)
        assertTrue(weeklyUsageSummary(emptyList(), today, ZoneOffset.UTC).weeks.all { it.observedMillis == null })
    }

    @Test
    fun withholdsReviewWhenExtraObservedTimeReversesTheDecline() {
        val archive = (0..2).flatMap { week -> entries(week, 0..3, (9L - week * 2L) * 60_000L) } +
            entries(2, 4..4, 3_600_000L)
        assertNull(weeklyUsageSummary(archive, today, ZoneOffset.UTC).decline)
    }

    @Test
    fun omitsDeclinesSmallerThanAVisibleMinutePerWeek() {
        val slight = (0..2).flatMap { week -> entries(week, 0..3, 60_000L - week) }
        assertNull(weeklyUsageSummary(slight, today, ZoneOffset.UTC).decline)
    }

    @Test
    fun requiresAnExplicitSupportedCatalogEntryAndMatchingAppLink() {
        val linked = Subscription(
            "YouTube Premium", 10_000L, BillingCycle.MONTHLY, today,
            appPackageName = YOUTUBE_PACKAGE_NAME, catalogServiceId = CatalogService.YOUTUBE_PREMIUM.id
        )
        val netflix = linked.copy(
            serviceName = "Netflix",
            catalogServiceId = CatalogService.NETFLIX.id,
            appPackageName = "com.netflix.mediaclient"
        )
        assertEquals(CatalogService.YOUTUBE_PREMIUM, linked.weeklyUsageService())
        assertEquals(CatalogService.NETFLIX, netflix.weeklyUsageService())
        assertNull(netflix.copy(catalogServiceId = null).weeklyUsageService())
        assertNull(netflix.copy(appPackageName = null).weeklyUsageService())
        assertNull(netflix.copy(appPackageName = YOUTUBE_PACKAGE_NAME).weeklyUsageService())
        assertNull(linked.copy(catalogServiceId = CatalogService.NETFLIX.id).weeklyUsageService())
        assertNull(linked.copy(catalogServiceId = CatalogService.MICROSOFT_365.id).weeklyUsageService())
    }

    @Test
    fun linksChatGptUsageOnlyWhenTheOfficialAppIsSelected() {
        val chatGpt = Subscription(
            "ChatGPT", 29_000L, BillingCycle.MONTHLY, today,
            appPackageName = "com.openai.chatgpt", catalogServiceId = CatalogService.CHATGPT.id
        )

        assertEquals(CatalogService.CHATGPT, chatGpt.weeklyUsageService())
        assertNull(chatGpt.copy(appPackageName = "com.android.chrome").weeklyUsageService())
        assertNull(chatGpt.copy(catalogServiceId = null).weeklyUsageService())
    }

    @Test
    fun linksSpotifyWeeklyUsageOnlyToTheOfficialApp() {
        val spotify = Subscription(
            "Spotify", 10_000L, BillingCycle.MONTHLY, today,
            appPackageName = "com.spotify.music", catalogServiceId = CatalogService.SPOTIFY.id
        )

        assertEquals(CatalogService.SPOTIFY, spotify.weeklyUsageService())
        assertNull(spotify.copy(appPackageName = YOUTUBE_PACKAGE_NAME).weeklyUsageService())
        assertNull(spotify.copy(catalogServiceId = null).weeklyUsageService())
    }

    @Test
    fun spotifyKeepsMeasuredWeeklyTotalsWithoutAnInsightEvenWhenTimeDrops() {
        val archive = (0..2).flatMap { week -> entries(week, 0..3, (9L - week * 2L) * 60_000L) }
        val spotify = weeklyUsageSummary(
            archive, today, ZoneOffset.UTC, detectDecline = CatalogService.SPOTIFY.supportsUsageReview
        )
        val youtube = weeklyUsageSummary(
            archive, today, ZoneOffset.UTC, detectDecline = CatalogService.YOUTUBE_PREMIUM.supportsUsageReview
        )

        assertEquals(listOf(2_160_000L, 1_680_000L, 1_200_000L), spotify.weeks.map { it.observedMillis })
        assertNull(spotify.decline)
        assertEquals(4, youtube.decline?.matchedDays)
    }

    private fun entries(week: Int, offsets: IntRange, millis: Long): List<ObservedUsageDay> =
        offsets.map { day ->
            ObservedUsageDay(oldest.plusDays(week * 7L + day), ZoneOffset.UTC.id, millis)
        }
}
