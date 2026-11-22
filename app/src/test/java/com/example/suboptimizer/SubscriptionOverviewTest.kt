package com.example.suboptimizer

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class SubscriptionOverviewTest {
    private val today = LocalDate.of(2027, 1, 2)

    @Test
    fun combinesBillingCyclesAndRoundsOnlyAfterSumming() {
        val costs = subscriptionCosts(listOf(
            subscription(1000, BillingCycle.MONTHLY),
            subscription(5, BillingCycle.YEARLY),
            subscription(5, BillingCycle.YEARLY)
        ))
        assertEquals(BigDecimal("12010"), costs.annualWon)
        assertEquals(BigDecimal("1001"), costs.monthlyAverageWon)
    }

    @Test
    fun sumsLargeAmountsWithoutLongOverflow() {
        val costs = subscriptionCosts(listOf(subscription(Long.MAX_VALUE, BillingCycle.MONTHLY)))
        assertEquals(BigDecimal("110680464442257309684"), costs.annualWon)
        assertEquals(BigDecimal.valueOf(Long.MAX_VALUE), costs.monthlyAverageWon)
    }

    @Test
    fun includesTodaySortsAndDoesNotProjectOverdueDates() {
        val next = subscription(1000, BillingCycle.MONTHLY, today.plusDays(2))
        val dueToday = subscription(12000, BillingCycle.YEARLY, today)
        val overdue = subscription(1000, BillingCycle.MONTHLY, today.minusDays(1))
        assertEquals(
            listOf(dueToday, next),
            upcomingSubscriptions(listOf(next, overdue, dueToday), today)
        )
        assertEquals(emptyList<Subscription>(), upcomingSubscriptions(emptyList(), today))
    }

    private fun subscription(
        amount: Long,
        cycle: BillingCycle,
        date: LocalDate = today
    ) = Subscription("Example", amount, cycle, date)
}
