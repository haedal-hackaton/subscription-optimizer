package com.example.suboptimizer

import java.time.LocalDate

internal const val USAGE_INSIGHT_ARCHIVE_DAYS = 60L
internal const val DEFAULT_USAGE_INSIGHT_PERCENT = 30
private const val MIN_MONTHLY_DROP_MILLIS = 30 * 60_000L
private const val MIN_COMPARABLE_MONTH_DAYS = 16
private const val MIN_COMPARABLE_WEEK_DAYS = 4

internal data class MonthlyUsageComparison(
    val earlierMillis: Long,
    val recentMillis: Long,
    val matchedDays: Int,
    val earlyWeeksMillis: Long,
    val lateWeeksMillis: Long
) {
    fun qualifies(thresholdPercent: Int): Boolean =
        earlierMillis - recentMillis >= MIN_MONTHLY_DROP_MILLIS &&
            recentMillis * 100 <= earlierMillis * (100 - thresholdPercent) &&
            lateWeeksMillis * 100 <= earlyWeeksMillis * 90

    val increasing: Boolean get() = recentMillis > earlierMillis || lateWeeksMillis > earlyWeeksMillis
}

internal fun monthlyUsageDecline(
    records: Map<LocalDate, Long>,
    today: LocalDate,
    thresholdPercent: Int = DEFAULT_USAGE_INSIGHT_PERCENT
): MonthlyUsageComparison? = compareMonthlyUsage(records, today)?.takeIf { it.qualifies(thresholdPercent) }

internal fun compareMonthlyUsage(records: Map<LocalDate, Long>, today: LocalDate): MonthlyUsageComparison? {
    fun observedDays(start: LocalDate) = (0L until 30).mapNotNull { offset ->
        val date = start.plusDays(offset)
        records[date]?.takeIf { it > 0L }?.let { date.dayOfWeek to it }
    }.groupBy({ it.first }, { it.second })

    val earlier = observedDays(today.minusDays(USAGE_INSIGHT_ARCHIVE_DAYS))
    val recent = observedDays(today.minusDays(30))
    var earlierTotal = 0L
    var recentTotal = 0L
    var matchedDays = 0
    for ((weekday, earlierDays) in earlier) {
        val recentDays = recent[weekday].orEmpty()
        val count = minOf(earlierDays.size, recentDays.size)
        earlierTotal += earlierDays.takeLast(count).sum()
        recentTotal += recentDays.takeLast(count).sum()
        matchedDays += count
    }
    if (matchedDays < MIN_COMPARABLE_MONTH_DAYS) return null

    val weekStart = today.minusDays(28)
    val weeks = List(4) { week -> List(7) { offset -> records[weekStart.plusDays(week * 7L + offset)] } }
    val commonOffsets = (0..6).filter { offset -> weeks.all { (it[offset] ?: 0L) > 0L } }
    if (commonOffsets.size < MIN_COMPARABLE_WEEK_DAYS) return null
    val weekTotals = weeks.map { days -> commonOffsets.sumOf { requireNotNull(days[it]) } }
    return MonthlyUsageComparison(earlierTotal, recentTotal, matchedDays, weekTotals.take(2).sum(), weekTotals.drop(2).sum())
}

internal data class UsageInsightLearning(
    val thresholdPercent: Int = DEFAULT_USAGE_INSIGHT_PERCENT,
    val lastShownOn: LocalDate? = null,
    val awaitingChange: Boolean = false
) {
    fun at(today: LocalDate): UsageInsightLearning {
        val shownOn = lastShownOn ?: return this
        if (!awaitingChange || today < shownOn.plusDays(30)) return this
        return copy(thresholdPercent = minOf(40, thresholdPercent + 5), awaitingChange = false)
    }

    fun canRecord(today: LocalDate): Boolean =
        at(today).thresholdPercent < 40 && lastShownOn?.let { today >= it.plusDays(30) } != false

    fun recordShown(today: LocalDate): UsageInsightLearning {
        val current = at(today)
        return if (current.canRecord(today)) current.copy(lastShownOn = today, awaitingChange = true) else current
    }

    fun onRegistrationChanged(today: LocalDate): UsageInsightLearning = at(today).copy(awaitingChange = false)
}
