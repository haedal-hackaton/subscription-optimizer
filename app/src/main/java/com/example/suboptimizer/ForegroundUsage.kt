package com.example.suboptimizer

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal class UsageWindow(val queriedAt: Instant, val zone: ZoneId) {
    private val today = queriedAt.atZone(zone).toLocalDate()
    private val firstDate = today.minusDays(6)
    val dates: List<LocalDate> = List(7) { firstDate.plusDays(it.toLong()) }

    // Local dates can be shorter or longer than 24 hours.
    private val dayStarts = (dates + today.plusDays(1)).map {
        it.atStartOfDay(zone).toInstant().toEpochMilli()
    }

    val startMillis = dayStarts.first()
    val todayStartMillis = dayStarts[dates.lastIndex]
    val endMillis = queriedAt.toEpochMilli()

    // Earlier events can establish a session already active at the first midnight.
    val lookbackMillis = firstDate.minusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()

    fun dayStart(index: Int): Long = dayStarts[index]

    fun dayEnd(index: Int): Long = minOf(dayStarts[index + 1], endMillis)
}

internal class ForegroundUsageAccumulator(private val window: UsageWindow) {
    private class Session(val start: Long, val activities: MutableSet<String>)

    private val open = mutableMapOf<String, Session>()
    private val totals = mutableMapOf<String, LongArray>()

    fun resume(packageName: String, activity: String, timestamp: Long) {
        open.getOrPut(packageName) { Session(timestamp, mutableSetOf()) }
            .activities.add(activity)
    }

    fun pause(packageName: String, activity: String, timestamp: Long) {
        val session = open[packageName] ?: return
        session.activities.remove(activity)
        if (session.activities.isEmpty()) {
            open.remove(packageName)
            addDuration(packageName, session.start, timestamp)
        }
    }

    fun closeAll(timestamp: Long) {
        for ((packageName, session) in open) {
            addDuration(packageName, session.start, timestamp)
        }
        reset()
    }

    fun reset() {
        open.clear()
    }

    fun finish(): Map<String, List<Long>> {
        closeAll(window.endMillis)
        return totals.mapValues { (_, days) -> days.toList() }
    }

    private fun addDuration(packageName: String, start: Long, end: Long) {
        for (index in window.dates.indices) {
            val from = maxOf(start, window.dayStart(index))
            val until = minOf(end, window.dayEnd(index))
            if (from < until) {
                val days = totals.getOrPut(packageName) { LongArray(window.dates.size) }
                days[index] += until - from
            }
        }
    }
}

internal fun formatUsageDuration(millis: Long): String {
    val seconds = millis / 1000
    return "${seconds / 3600}시간 ${seconds % 3600 / 60}분 ${seconds % 60}초"
}

internal fun UsageWindow.formatRange(startMillis: Long): String {
    val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(zone)
    return "${formatter.format(Instant.ofEpochMilli(startMillis))}\n~ ${formatter.format(queriedAt)}"
}
