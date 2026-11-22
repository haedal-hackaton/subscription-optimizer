package com.example.suboptimizer

import java.time.LocalDate
import java.time.ZoneId

internal const val YOUTUBE_PACKAGE_NAME = "com.google.android.youtube"

internal data class YouTubeUsageDay(val date: LocalDate, val zoneId: String, val foregroundMillis: Long) {
    init {
        require(foregroundMillis > 0)
    }
}

internal data class YouTubeUsageWeek(
    val start: LocalDate,
    val endInclusive: LocalDate,
    val observedDays: Int,
    val observedMillis: Long?
)

internal data class YouTubeUsageDecline(val matchedDays: Int, val weeklyMillis: List<Long>)

internal data class YouTubeUsageSummary(val weeks: List<YouTubeUsageWeek>, val decline: YouTubeUsageDecline?)

internal fun Subscription.hasLinkedYouTubeUsage(): Boolean =
    catalogServiceId == CatalogService.YOUTUBE_PREMIUM.id && appPackageName == YOUTUBE_PACKAGE_NAME

internal fun completedYouTubeUsage(snapshot: UsageSnapshot): List<YouTubeUsageDay> {
    val daily = snapshot.dailyByPackage[YOUTUBE_PACKAGE_NAME] ?: return emptyList()
    return snapshot.window.dates.dropLast(1).mapIndexedNotNull { index, date ->
        daily.getOrNull(index)?.takeIf { it > 0 }?.let { YouTubeUsageDay(date, snapshot.window.zone.id, it) }
    }
}

internal fun youtubeUsageSummary(
    archive: List<YouTubeUsageDay>,
    today: LocalDate,
    zone: ZoneId
): YouTubeUsageSummary {
    val records = archive.filter { it.zoneId == zone.id }.associateBy { it.date }
    val oldest = today.minusDays(21)
    val daysByWeek = List(3) { week ->
        List(7) { offset -> records[oldest.plusDays(week * 7L + offset)]?.foregroundMillis }
    }
    val weeks = daysByWeek.mapIndexed { index, days ->
        val start = oldest.plusDays(index * 7L)
        val observed = days.filterNotNull()
        YouTubeUsageWeek(
            start, start.plusDays(6), observed.size, observed.takeIf { it.isNotEmpty() }?.sum()
        )
    }

    // Compare the same weekdays, keeping missing observations out of the comparison.
    val commonOffsets = (0..6).filter { offset -> daysByWeek.all { it[offset] != null } }
    val matchedTotals = daysByWeek.map { days -> commonOffsets.sumOf { requireNotNull(days[it]) } }
    val observedTotals = weeks.mapNotNull { it.observedMillis }
    val observedTotalsDecline = observedTotals.size == 3 &&
        observedTotals.zipWithNext().all { (earlier, later) -> earlier > later }
    val matchedTotalsDecline = matchedTotals.zipWithNext().all { (earlier, later) -> earlier - later >= 60_000L }
    val decline = if (commonOffsets.size >= 4 && observedTotalsDecline && matchedTotalsDecline) {
        YouTubeUsageDecline(commonOffsets.size, matchedTotals)
    } else {
        null
    }
    return YouTubeUsageSummary(weeks, decline)
}
