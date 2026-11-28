package com.example.suboptimizer

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

internal sealed interface SavedSubscriptions {
    data object Loading : SavedSubscriptions
    data class Loaded(val records: List<Subscription>) : SavedSubscriptions
    data class Failed(val message: String) : SavedSubscriptions
}

internal data class SubscriptionCosts(val annualWon: BigDecimal, val monthlyAverageWon: BigDecimal)

private val monthsInYear = BigDecimal.valueOf(12L)

private fun Subscription.annualCostWon(): BigDecimal {
    val amount = BigDecimal.valueOf(amountWon)
    return if (billingCycle == BillingCycle.MONTHLY) amount * monthsInYear else amount
}

internal fun subscriptionCosts(subscriptions: List<Subscription>): SubscriptionCosts {
    val annual = subscriptions.sumOf { it.annualCostWon() }
    return SubscriptionCosts(annual, annual.divide(monthsInYear, 0, RoundingMode.HALF_UP))
}

internal fun subscriptionSpendingShares(subscriptions: List<Subscription>): List<Pair<Subscription, Double>> {
    val costs = subscriptions.filter { it.amountWon > 0 }.map { it to it.annualCostWon() }
    if (costs.isEmpty()) return emptyList()
    val total = costs.sumOf { it.second }
    return costs.sortedByDescending { it.second }.map { (subscription, amount) ->
        subscription to amount.divide(total, MathContext.DECIMAL64).toDouble()
    }
}

internal fun upcomingSubscriptions(subscriptions: List<Subscription>, today: LocalDate): List<Subscription> =
    subscriptions.filter { !it.nextPaymentDate.isBefore(today) }.sortedBy { it.nextPaymentDate }

internal data class ScheduledSubscriptionMonth(
    val month: YearMonth,
    val subscriptions: List<Subscription>,
    val totalWon: BigDecimal
)

internal fun scheduledSubscriptionMonths(upcoming: List<Subscription>): List<ScheduledSubscriptionMonth> =
    upcoming.groupBy { YearMonth.from(it.nextPaymentDate) }.map { (month, subscriptions) ->
        ScheduledSubscriptionMonth(month, subscriptions, subscriptions.sumOf { BigDecimal.valueOf(it.amountWon) })
    }

internal data class ScheduledPaymentDay(val subscriptions: List<Subscription>, val totalWon: BigDecimal)

internal fun registeredPaymentDays(
    subscriptions: List<Subscription>,
    month: YearMonth
): Map<LocalDate, ScheduledPaymentDay> =
    subscriptions.filter { it.nextPaymentDate in month.atDay(1)..month.atEndOfMonth() }
        .groupBy { it.nextPaymentDate }
        .toSortedMap()
        .mapValues { (_, records) -> ScheduledPaymentDay(records, records.sumOf { BigDecimal.valueOf(it.amountWon) }) }
