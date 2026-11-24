package com.example.suboptimizer

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MyBoxPlanRecommendationsTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private val today = LocalDate.of(2026, 11, 24)

    @Test
    fun leavesTwentyPercentOfTheCandidateFree() {
        val usage = MyBoxCapacityObservation(180 * GB, 64 * GB, observedDays = 1)
        val boundary = recommendMyBoxPlan(usage, MyBoxPlanKind.WEB, 3_300, BillingCycle.MONTHLY)
        assertEquals("80GB", boundary?.capacityLabel)
        assertEquals(1_650L, boundary?.savingsWon)
        assertNull(recommendMyBoxPlan(usage.copy(peakUsedBytes = 64 * GB + 1), MyBoxPlanKind.WEB, 3_300, BillingCycle.MONTHLY))
    }

    @Test
    fun picksTheSmallestFittingTierAndComparesChargesInTheSameCycle() {
        val usage = MyBoxCapacityObservation(330 * GB, 70 * GB, observedDays = 6)
        val annual = recommendMyBoxPlan(usage, MyBoxPlanKind.WEB, 55_000, BillingCycle.YEARLY)
        assertEquals("180GB", annual?.capacityLabel)
        assertEquals(33_000L, annual?.priceWon)
        assertEquals(22_000L, annual?.savingsWon)
        assertNull(recommendMyBoxPlan(usage, MyBoxPlanKind.WEB, 3_300, BillingCycle.MONTHLY))
    }

    @Test
    fun webFreeTierIsAvailableButMustReduceReportedCapacity() {
        val usage = MyBoxCapacityObservation(80 * GB, 24 * GB, observedDays = 2)
        val free = recommendMyBoxPlan(usage, MyBoxPlanKind.WEB, 1_650, BillingCycle.MONTHLY)
        assertEquals("30GB", free?.capacityLabel)
        assertEquals(0L, free?.priceWon)
        assertNull(recommendMyBoxPlan(usage.copy(currentCapacityBytes = 30 * GB), MyBoxPlanKind.WEB, 1_650, BillingCycle.MONTHLY))
    }

    @Test
    fun membershipUsesIncludedCapacityAndMonthlyUpgradePricesOnly() {
        val usage = MyBoxCapacityObservation(180 * GB, 20 * GB, observedDays = 1)
        val included = recommendMyBoxPlan(usage, MyBoxPlanKind.MEMBERSHIP, 3_300, BillingCycle.MONTHLY)
        assertEquals("80GB", included?.capacityLabel)
        assertEquals(0L, included?.priceWon)
        assertNull(recommendMyBoxPlan(usage, MyBoxPlanKind.MEMBERSHIP, 33_000, BillingCycle.YEARLY))
        val large = MyBoxCapacityObservation(10_270 * GB, 2_000 * GB, observedDays = 1)
        assertEquals("5TB", recommendMyBoxPlan(large, MyBoxPlanKind.WEB, 58_300, BillingCycle.MONTHLY)?.capacityLabel)
        assertNull(recommendMyBoxPlan(large, MyBoxPlanKind.MEMBERSHIP, 58_300, BillingCycle.MONTHLY))
    }

    @Test
    fun usesPeakOfThirtyDatesOfOfficialSamplesWithoutCountingManualOrFutureRecords() {
        val latest = reading(today, 42)
        val storage = MyBoxStorage(true, latest, reading(today, 320), mapOf(
            today.minusDays(30) to reading(today.minusDays(30), 320),
            today.minusDays(29) to reading(today.minusDays(29), 90),
            today to latest,
            today.plusDays(1) to reading(today.plusDays(1), 320)
        ))
        assertEquals(MyBoxCapacityObservation(330 * GB, 90 * GB, 2), myBoxCapacityObservation(storage, today, zone))
    }

    @Test
    fun requiresAnOfficialReadingOnOneOfTheLastSevenDeviceDates() {
        val oldestAllowed = today.minusDays(6)
        val storage = MyBoxStorage(true, reading(oldestAllowed, 32), reading(today, 10), emptyMap())
        assertEquals(1, myBoxCapacityObservation(storage, today, zone)?.observedDays)
        assertNull(myBoxCapacityObservation(storage.copy(automatic = reading(oldestAllowed.minusDays(1), 32)), today, zone))
        assertNull(myBoxCapacityObservation(storage.copy(automatic = reading(today.plusDays(1), 32)), today, zone))
        assertNull(myBoxCapacityObservation(storage.copy(automatic = null), today, zone))
        assertNull(myBoxCapacityObservation(storage.copy(connected = false), today, zone))
    }

    private fun reading(date: LocalDate, usedGb: Long) = MyBoxReading(
        MyBoxQuota(usedGb * GB, 330 * GB),
        date.atStartOfDay(zone).toInstant().toEpochMilli()
    )

    private companion object {
        const val GB = 1_073_741_824L
    }
}
