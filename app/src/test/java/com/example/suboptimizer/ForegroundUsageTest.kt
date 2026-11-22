package com.example.suboptimizer

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class ForegroundUsageTest {
    private val seoul = ZoneId.of("Asia/Seoul")

    @Test
    fun showsSevenLocalDatesAndSplitsSessionAtMidnight() {
        val window = UsageWindow(Instant.parse("2026-11-21T15:30:00Z"), seoul)
        val usage = ForegroundUsageAccumulator(window)
        usage.resume("app", "Player", millis("2026-11-21T14:45:00Z"))
        usage.pause("app", "Player", millis("2026-11-21T15:15:00Z"))

        assertEquals((16..22).map { LocalDate.of(2026, 11, it) }, window.dates)
        assertEquals(listOf(0L, 0L, 0L, 0L, 0L, 900_000L, 900_000L), usage.finish()["app"])
    }

    @Test
    fun clipsEarlierSessionToFirstDateAndOpenSessionToQueryTime() {
        val window = UsageWindow(Instant.parse("2026-11-21T15:10:00Z"), seoul)
        val usage = ForegroundUsageAccumulator(window)
        usage.resume("app", "Player", millis("2026-11-15T14:45:00Z"))
        usage.pause("app", "Player", millis("2026-11-15T15:05:00Z"))
        usage.resume("app", "Player", millis("2026-11-21T14:55:00Z"))

        assertEquals(listOf(300_000L, 0L, 0L, 0L, 0L, 300_000L, 600_000L), usage.finish()["app"])
    }

    @Test
    fun usesActualLengthOfSpringAndAutumnClockChangeDays() {
        val zone = ZoneId.of("America/New_York")
        val cases = listOf(
            LocalDate.of(2026, 3, 8) to 23L,
            LocalDate.of(2026, 11, 1) to 25L
        )
        for ((date, hours) in cases) {
            val end = date.plusDays(1).atStartOfDay(zone).toInstant()
            val window = UsageWindow(end, zone)
            val usage = ForegroundUsageAccumulator(window)
            usage.resume("app", "Player", date.atStartOfDay(zone).toInstant().toEpochMilli())

            val days = usage.finish().getValue("app")
            assertEquals(hours * 3_600_000L, days[5])
            assertEquals(0L, days.last())
        }
    }

    @Test
    fun combinesOverlappingActivitiesAndStopsAtScreenOff() {
        val window = UsageWindow(Instant.parse("2026-11-21T16:00:00Z"), seoul)
        val usage = ForegroundUsageAccumulator(window)
        usage.resume("app", "Home", millis("2026-11-21T15:00:00Z"))
        usage.resume("app", "Player", millis("2026-11-21T15:05:00Z"))
        usage.pause("app", "Home", millis("2026-11-21T15:10:00Z"))
        usage.closeAll(millis("2026-11-21T15:15:00Z"))
        usage.pause("app", "Player", millis("2026-11-21T15:20:00Z"))

        assertEquals(900_000L, usage.finish().getValue("app").last())
    }

    @Test
    fun totalsMultipleSessionsIndependentlyForEachPackage() {
        val window = UsageWindow(Instant.parse("2026-11-21T16:00:00Z"), seoul)
        val usage = ForegroundUsageAccumulator(window)
        usage.resume("one", "Player", millis("2026-11-21T14:45:00Z"))
        usage.resume("two", "Player", millis("2026-11-21T14:50:00Z"))
        usage.pause("one", "Player", millis("2026-11-21T15:05:00Z"))
        usage.pause("two", "Player", millis("2026-11-21T15:10:00Z"))
        usage.resume("one", "Player", millis("2026-11-21T15:15:00Z"))
        usage.pause("one", "Player", millis("2026-11-21T15:20:00Z"))

        val totals = usage.finish()
        assertEquals(listOf(900_000L, 600_000L), totals.getValue("one").takeLast(2))
        assertEquals(listOf(600_000L, 600_000L), totals.getValue("two").takeLast(2))
    }

    @Test
    fun unmatchedEndAndSessionsOutsideWindowDoNotInventRecords() {
        val window = UsageWindow(Instant.parse("2026-11-21T15:10:00Z"), seoul)
        val usage = ForegroundUsageAccumulator(window)
        usage.resume("old", "Player", millis("2026-11-15T14:45:00Z"))
        usage.pause("old", "Player", millis("2026-11-15T15:00:00Z"))
        usage.pause("unknown", "Player", millis("2026-11-21T15:02:00Z"))
        usage.resume("future", "Player", millis("2026-11-21T15:10:00Z"))

        assertEquals(emptyMap<String, List<Long>>(), usage.finish())
    }

    @Test
    fun rebootDoesNotFillUnknownTimeUntilNextStartup() {
        val window = UsageWindow(Instant.parse("2026-11-21T16:00:00Z"), seoul)
        val usage = ForegroundUsageAccumulator(window)
        usage.resume("app", "Player", millis("2026-11-21T14:45:00Z"))
        usage.reset()
        usage.pause("app", "Player", millis("2026-11-21T15:02:00Z"))
        usage.resume("app", "Player", millis("2026-11-21T15:05:00Z"))
        usage.pause("app", "Player", millis("2026-11-21T15:15:00Z"))

        assertEquals(listOf(0L, 0L, 0L, 0L, 0L, 0L, 600_000L), usage.finish()["app"])
    }

    // [추가] 7일과 30일 조회 기간 테스트
    @Test
    fun supportsSevenAndThirtyDayWindowsIndependently() {

        val queriedAt = Instant.parse("2026-11-21T15:30:00Z")

        // 기존 기본값: 7일
        val sevenDays = UsageWindow(queriedAt, seoul)

        // 신규 기능: 30일
        val thirtyDays = UsageWindow(
            queriedAt,
            seoul,
            days = 30
        )

        // 날짜 개수 확인
        assertEquals(7, sevenDays.dates.size)
        assertEquals(30, thirtyDays.dates.size)

        // 7일 조회 범위 확인
        assertEquals(
            LocalDate.of(2026, 11, 16),
            sevenDays.dates.first()
        )

        // 30일 조회 범위 확인
        assertEquals(
            LocalDate.of(2026, 10, 24),
            thirtyDays.dates.first()
        )

        assertEquals(
            LocalDate.of(2026, 11, 22),
            thirtyDays.dates.last()
        )
    }

    private fun millis(value: String) = Instant.parse(value).toEpochMilli()
}
