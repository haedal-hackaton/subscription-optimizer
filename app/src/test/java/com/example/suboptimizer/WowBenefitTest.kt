package com.example.suboptimizer

import java.math.BigInteger
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class WowBenefitTest {
    private val today = LocalDate.of(2026, 11, 22)

    @Test
    fun monthlyPeriodIncludesStartAndExcludesNextPayment() {
        val due = LocalDate.of(2027, 3, 31)
        val period = wowBenefitPeriod(wowSubscription(BillingCycle.MONTHLY, due))
        assertEquals(LocalDate.of(2027, 2, 28), period.start)
        assertEquals(due, period.endExclusive)
        val entries = listOf(
            WowBenefit(period.start.minusDays(1), 10),
            WowBenefit(period.start, 2000),
            WowBenefit(due.minusDays(1), 500),
            WowBenefit(due, 3000)
        )

        assertEquals(BigInteger.valueOf(2500), period.totalWon(entries))
    }

    @Test
    fun annualPeriodUsesRegisteredYearBoundaryWithoutRollingForward() {
        val due = LocalDate.of(2024, 2, 29)
        val period = wowBenefitPeriod(wowSubscription(BillingCycle.YEARLY, due))
        assertEquals(LocalDate.of(2023, 2, 28), period.start)
        assertEquals(due, period.endExclusive)
        assertNull(period.totalWon(listOf(WowBenefit(today, 1000))))
    }

    @Test
    fun distinguishesMissingAndZeroAndSumsLargeAmountsExactly() {
        val period = wowBenefitPeriod(wowSubscription(BillingCycle.MONTHLY, today.plusDays(1)))
        assertNull(period.totalWon(emptyList()))
        assertEquals(BigInteger.ZERO, period.totalWon(listOf(WowBenefit(today, 0))))
        assertEquals(
            BigInteger("18446744073709551614"),
            period.totalWon(List(2) { WowBenefit(today, Long.MAX_VALUE) })
        )
    }

    @Test
    fun validatesDatesAndWholeWonAndKeepsEditedRecordId() {
        val benefit = WowBenefit(today, 1000)
        assertEquals(benefit.copy(amountWon = 0), parseWowBenefit(" 2026-11-22 ", "0", today, benefit.id))
        for (date in listOf("", "2026-02-30", "2026-11-23")) {
            assertThrows(IllegalArgumentException::class.java) { parseWowBenefit(date, "1000", today) }
        }
        for (amount in listOf("", "-1", "1.2", "1원", "9223372036854775808")) {
            assertThrows(IllegalArgumentException::class.java) { parseWowBenefit(today.toString(), amount, today) }
        }
    }

    private fun wowSubscription(cycle: BillingCycle, date: LocalDate) =
        Subscription("쿠팡 와우", 7890, cycle, date, catalogServiceId = CatalogService.COUPANG_WOW.id)
}
