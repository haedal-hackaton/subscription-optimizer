package com.example.suboptimizer

import java.time.LocalDate

internal fun observedPlaybackPeriod(
    stored: Map<LocalDate, Long>,
    today: LocalDate,
    period: UsagePeriod
): UsagePeriodSummary {
    val start = period.startDate(today)
    val dates = List(period.days) { start.plusDays(it.toLong()) }
    return UsagePeriodSummary(dates.associateWith { date -> stored[date]?.takeIf { it > 0L } })
}

internal fun playbackMonthlyComparison(snapshot: PlaybackSnapshot?, today: LocalDate): MonthlyUsageComparison? =
    snapshot?.takeIf { it.settings.enabled }?.let { compareMonthlyUsage(it.dailyMillis, today) }
