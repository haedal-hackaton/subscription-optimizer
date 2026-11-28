package com.example.suboptimizer

import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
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
    fun spendingShareComparesMonthlyAndAnnualPlansOnTheSameBasis() {
        val monthly = subscription(3_000, BillingCycle.MONTHLY)
        val annual = subscription(12_000, BillingCycle.YEARLY)

        assertEquals(
            listOf(monthly to 0.75, annual to 0.25),
            subscriptionSpendingShares(listOf(annual, monthly))
        )
        assertEquals(emptyList<Pair<Subscription, Double>>(), subscriptionSpendingShares(emptyList()))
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

    @Test
    fun calendarKeepsPastRegisteredDatesAndSumsChargesOnTheSameDay() {
        val january = YearMonth.of(2027, 1)
        val alreadyPassed = january.atDay(1)
        val records = listOf(
            subscription(1_500L, BillingCycle.MONTHLY, alreadyPassed),
            subscription(24_000L, BillingCycle.YEARLY, alreadyPassed),
            subscription(9_000L, BillingCycle.MONTHLY, january.atEndOfMonth()),
            subscription(7_000L, BillingCycle.MONTHLY, january.minusMonths(1).atEndOfMonth())
        )

        val days = registeredPaymentDays(records, january)
        assertEquals(listOf(alreadyPassed, january.atEndOfMonth()), days.keys.toList())
        assertEquals(BigDecimal("25500"), days.getValue(alreadyPassed).totalWon)
        assertEquals(BigDecimal("34500"), days.values.sumOf { it.totalWon })
        assertEquals(records.take(2), days.getValue(alreadyPassed).subscriptions)
        assertEquals(emptyMap<LocalDate, ScheduledPaymentDay>(), registeredPaymentDays(records, january.plusMonths(1)))
    }

    @Test
    fun groupsRegisteredUpcomingChargesByCalendarMonthWithoutMonthlyProration() {
        val monthly = subscription(1_500L, BillingCycle.MONTHLY)
        val annual = subscription(24_000L, BillingCycle.YEARLY, today.plusDays(3))
        val february = subscription(9_000L, BillingCycle.MONTHLY, LocalDate.of(2027, 2, 1))
        val overdue = subscription(5_000L, BillingCycle.MONTHLY, today.minusDays(1))
        val months = scheduledSubscriptionMonths(upcomingSubscriptions(listOf(february, annual, overdue, monthly), today))

        assertEquals(listOf(YearMonth.of(2027, 1), YearMonth.of(2027, 2)), months.map { it.month })
        assertEquals(listOf(BigDecimal("25500"), BigDecimal("9000")), months.map { it.totalWon })
        assertEquals(listOf(monthly, annual), months.first().subscriptions)
    }

    private fun subscription(
        amount: Long,
        cycle: BillingCycle,
        date: LocalDate = today
    ) = Subscription("Example", amount, cycle, date)
}
