package com.example.suboptimizer

import java.time.LocalDate
import java.time.ZoneId

internal data class ObservedUsageDay(val date: LocalDate, val zoneId: String, val foregroundMillis: Long) {
    init {
        require(foregroundMillis > 0)
    }
}

internal data class ObservedUsageWeek(
    val start: LocalDate,
    val endInclusive: LocalDate,
    val observedDays: Int,
    val observedMillis: Long?
)

internal data class WeeklyUsageDecline(val matchedDays: Int, val weeklyMillis: List<Long>)

internal data class WeeklyUsageSummary(val weeks: List<ObservedUsageWeek>, val decline: WeeklyUsageDecline?)

internal fun Subscription.weeklyUsageService(): CatalogService? =
    CatalogService.fromId(catalogServiceId)?.takeIf { it.hasWeeklyUsage && it.app?.packageName == appPackageName }

internal fun completedUsage(snapshot: UsageSnapshot, packageName: String): List<ObservedUsageDay> {
    val daily = snapshot.dailyByPackage[packageName] ?: return emptyList()
    return snapshot.window.dates.dropLast(1).mapIndexedNotNull { index, date ->
        daily.getOrNull(index)?.takeIf { it > 0 }?.let { ObservedUsageDay(date, snapshot.window.zone.id, it) }
    }
}

internal fun weeklyUsageSummary(
    archive: List<ObservedUsageDay>,
    today: LocalDate,
    zone: ZoneId,
    detectDecline: Boolean = true
): WeeklyUsageSummary = weeklyUsageSummary(
    archive.filter { it.zoneId == zone.id }.associate { it.date to it.foregroundMillis },
    today,
    detectDecline
)

internal fun weeklyUsageSummary(
    records: Map<LocalDate, Long>,
    today: LocalDate,
    detectDecline: Boolean = true
): WeeklyUsageSummary {
    val oldest = today.minusDays(21)
    val daysByWeek = List(3) { week ->
        List(7) { offset -> records[oldest.plusDays(week * 7L + offset)] }
    }
    val weeks = daysByWeek.mapIndexed { index, days ->
        val start = oldest.plusDays(index * 7L)
        val observed = days.filterNotNull()
        ObservedUsageWeek(
            start, start.plusDays(6), observed.size, observed.takeIf { it.isNotEmpty() }?.sum()
        )
    }
    if (!detectDecline) return WeeklyUsageSummary(weeks, decline = null)

    // Compare the same weekdays, keeping missing observations out of the comparison.
    val commonOffsets = (0..6).filter { offset -> daysByWeek.all { it[offset] != null } }
    val matchedTotals = daysByWeek.map { days -> commonOffsets.sumOf { requireNotNull(days[it]) } }
    val observedTotals = weeks.mapNotNull { it.observedMillis }
    val observedTotalsDecline = observedTotals.size == 3 &&
        observedTotals.zipWithNext().all { (earlier, later) -> earlier > later }
    val matchedTotalsDecline = matchedTotals.zipWithNext().all { (earlier, later) -> earlier - later >= 60_000L }
    val decline = if (commonOffsets.size >= 4 && observedTotalsDecline && matchedTotalsDecline) {
        WeeklyUsageDecline(commonOffsets.size, matchedTotals)
    } else {
        null
    }
    return WeeklyUsageSummary(weeks, decline)
}
