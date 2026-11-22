package com.example.suboptimizer

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// [수정] 조회 기간을 선택할 수 있도록 변경
// 기본값은 기존 기능과 동일하게 7일
internal class UsageWindow(
    val queriedAt: Instant,
    val zone: ZoneId,
    val days: Int = 7
) {
    // [추가] 잘못된 조회 기간 방지
    init {
        require(days > 0) {
            "조회 기간은 1일 이상이어야 합니다."
        }
    }

    private val today = queriedAt.atZone(zone).toLocalDate()

    // [수정] 선택한 기간만큼 시작 날짜 계산
    private val firstDate = today.minusDays((days - 1).toLong())

    // [수정] 선택한 기간의 날짜 목록 생성
    val dates: List<LocalDate> =
        List(days) { firstDate.plusDays(it.toLong()) }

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
