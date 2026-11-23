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

internal fun spotifyPlaybackDecline(snapshot: PlaybackSnapshot, today: LocalDate): WeeklyUsageDecline? {
    if (!snapshot.settings.enabled) return null
    return weeklyUsageSummary(snapshot.dailyMillis.filterValues { it > 0L }, today).decline
}
