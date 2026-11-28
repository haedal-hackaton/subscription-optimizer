package com.example.suboptimizer

import java.time.LocalDate

internal enum class UsagePeriod(val days: Int) {
    WEEK(7), MONTH(30);

    fun startDate(today: LocalDate): LocalDate = today.minusDays(days - 1L)
}

internal data class UsagePeriodSummary(val dailyMillis: Map<LocalDate, Long?>) {
    val observedDays: Int = dailyMillis.values.count { it != null }
    val totalMillis: Long? = dailyMillis.values.filterNotNull().takeIf { it.isNotEmpty() }?.sum()
}

internal fun observedUsagePeriod(
    snapshot: UsageSnapshot,
    packageName: String,
    history: List<ObservedUsageDay>,
    period: UsagePeriod
): UsagePeriodSummary {
    val today = snapshot.window.dates.last()
    val start = period.startDate(today)
    val observed = mutableMapOf<LocalDate, Long>()
    for (day in history) {
        if (day.zoneId == snapshot.window.zone.id && day.date >= start && day.date < today) {
            observed.merge(day.date, day.foregroundMillis, ::maxOf)
        }
    }
    val current = snapshot.dailyByPackage[packageName].orEmpty()
    snapshot.window.dates.forEachIndexed { index, date ->
        val millis = current.getOrNull(index)
        // A repeated or partial Android result for the same date is not another session.
        if (date >= start && millis != null && millis > 0L) observed.merge(date, millis, ::maxOf)
    }
    val dates = List(period.days) { start.plusDays(it.toLong()) }
    return UsagePeriodSummary(dates.associateWith(observed::get))
}
