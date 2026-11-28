package com.example.suboptimizer

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsagePeriodTest {
    private val window = UsageWindow(Instant.parse("2026-11-22T16:00:00Z"), ZoneId.of("Asia/Seoul"))
    private val today = LocalDate.of(2026, 11, 23)
    private val app = "com.netflix.mediaclient"

    @Test
    fun mergesSavedAndLiveRecordsByLocalDateWithoutDoubleCountingOrUsingStoredToday() {
        val snapshot = UsageSnapshot(window, mapOf(app to listOf(0L, 0L, 0L, 0L, 0L, 120_000L, 60_000L)), emptyList())
        val history = listOf(
            saved(30, 720_000L),
            saved(29, 60_000L),
            saved(20, 120_000L),
            saved(5, 900_000L, zoneId = "UTC"),
            saved(1, 180_000L),
            saved(0, 600_000L)
        )

        val monthly = observedUsagePeriod(snapshot, app, history, UsagePeriod.MONTH)
        assertEquals(30, monthly.dailyMillis.size)
        assertEquals(today.minusDays(29), monthly.dailyMillis.keys.first())
        assertEquals(today, monthly.dailyMillis.keys.last())
        assertEquals(4, monthly.observedDays)
        assertEquals(420_000L, monthly.totalMillis)
        assertEquals(60_000L, monthly.dailyMillis[today])
        assertNull(monthly.dailyMillis[today.minusDays(5)])

        val weekly = observedUsagePeriod(snapshot, app, history, UsagePeriod.WEEK)
        assertEquals(2, weekly.observedDays)
        assertEquals(240_000L, weekly.totalMillis)
    }

    @Test
    fun usesTheLargerLiveMeasurementAndLeavesMissingOrZeroDaysUnconfirmed() {
        val snapshot = UsageSnapshot(window, mapOf(app to listOf(0L, 0L, 0L, 0L, 0L, 300_000L, 0L)), emptyList())
        val monthly = observedUsagePeriod(snapshot, app, listOf(saved(1, 240_000L)), UsagePeriod.MONTH)
        assertEquals(1, monthly.observedDays)
        assertEquals(300_000L, monthly.totalMillis)
        assertNull(monthly.dailyMillis[today])

        val noHistory = observedUsagePeriod(snapshot.copy(dailyByPackage = emptyMap()), app, emptyList(), UsagePeriod.MONTH)
        assertEquals(0, noHistory.observedDays)
        assertNull(noHistory.totalMillis)
    }

    private fun saved(daysAgo: Long, millis: Long, zoneId: String = window.zone.id) =
        ObservedUsageDay(today.minusDays(daysAgo), zoneId, millis)
}
