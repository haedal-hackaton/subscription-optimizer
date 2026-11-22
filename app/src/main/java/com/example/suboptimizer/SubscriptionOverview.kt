package com.example.suboptimizer

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

internal sealed interface SavedSubscriptions {
    data object Loading : SavedSubscriptions
    data class Loaded(val records: List<Subscription>) : SavedSubscriptions
    data class Failed(val message: String) : SavedSubscriptions
}

internal data class SubscriptionCosts(val annualWon: BigDecimal, val monthlyAverageWon: BigDecimal)

internal fun subscriptionCosts(subscriptions: List<Subscription>): SubscriptionCosts {
    val monthsInYear = BigDecimal.valueOf(12L)
    val annual = subscriptions.fold(BigDecimal.ZERO) { total, subscription ->
        val amount = BigDecimal.valueOf(subscription.amountWon)
        total + if (subscription.billingCycle == BillingCycle.MONTHLY) amount * monthsInYear else amount
    }
    return SubscriptionCosts(annual, annual.divide(monthsInYear, 0, RoundingMode.HALF_UP))
}

internal fun upcomingSubscriptions(subscriptions: List<Subscription>, today: LocalDate): List<Subscription> =
    subscriptions.filter { !it.nextPaymentDate.isBefore(today) }.sortedBy { it.nextPaymentDate }
