package com.example.suboptimizer

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal fun recordMyBoxDay(
    history: Map<LocalDate, MyBoxReading>,
    reading: MyBoxReading,
    zone: ZoneId
): Map<LocalDate, MyBoxReading> {
    val day = Instant.ofEpochMilli(reading.checkedAtMillis).atZone(zone).toLocalDate()
    val previous = history[day]
    if (previous != null && previous.checkedAtMillis > reading.checkedAtMillis) return history

    val cutoff = UsagePeriod.MONTH.startDate(day)
    return history.filterKeys { it >= cutoff } + (day to reading)
}

internal fun recentMyBoxHistory(
    history: Map<LocalDate, MyBoxReading>,
    today: LocalDate
): Map<LocalDate, MyBoxReading> =
    history.filterKeys { it in UsagePeriod.MONTH.startDate(today)..today }.toSortedMap()

internal fun myBoxChangeBytes(history: Map<LocalDate, MyBoxReading>): Long? {
    if (history.size < 2) return null
    val earliest = history.minBy { it.key }.value.quota.usedBytes
    val latest = history.maxBy { it.key }.value.quota.usedBytes
    return latest - earliest
}
