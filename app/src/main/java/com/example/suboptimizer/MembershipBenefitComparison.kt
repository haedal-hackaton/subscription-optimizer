package com.example.suboptimizer

import java.math.BigDecimal
import java.time.DateTimeException
import java.time.LocalDate

internal enum class MembershipFeeBasis {
    MONTHLY,
    ANNUAL_MONTHLY_AVERAGE,
    ANNUAL
}

internal data class MembershipBenefitComparison(
    val feeWon: BigDecimal,
    val benefitMinusFeeWon: BigDecimal,
    val basis: MembershipFeeBasis,
    val inProgress: Boolean
)

internal fun compareMembershipBenefit(
    subscription: Subscription,
    total: MembershipBenefitTotal,
    today: LocalDate
): MembershipBenefitComparison? {
    val service = membershipBenefitService(subscription) ?: return null
    if (today < total.start) return null

    val annualBilling = subscription.billingCycle == BillingCycle.YEARLY
    val basis = when {
        annualBilling && total.matchesCalendarPeriod(12) -> MembershipFeeBasis.ANNUAL
        total.matchesCalendarPeriod(1, inclusiveAnniversary = service == CatalogService.NAVER_PLUS) ->
            if (annualBilling) MembershipFeeBasis.ANNUAL_MONTHLY_AVERAGE else MembershipFeeBasis.MONTHLY
        else -> return null
    }
    val fee = if (basis == MembershipFeeBasis.ANNUAL_MONTHLY_AVERAGE) {
        subscriptionCosts(listOf(subscription)).monthlyAverageWon
    } else {
        BigDecimal.valueOf(subscription.amountWon)
    }
    return MembershipBenefitComparison(
        feeWon = fee,
        benefitMinusFeeWon = BigDecimal.valueOf(total.amount) - fee,
        basis = basis,
        inProgress = today <= total.end
    )
}

private fun MembershipBenefitTotal.matchesCalendarPeriod(
    months: Long,
    inclusiveAnniversary: Boolean = false
): Boolean = try {
    val afterEnd = end.plusDays(1)
    val anniversary = start.plusMonths(months)
    // Month-end dates may be clamped when moving forward or backward.
    // Naver includes the anniversary day in the first membership period.
    anniversary == afterEnd || afterEnd.minusMonths(months) == start || (inclusiveAnniversary && anniversary == end)
} catch (_: DateTimeException) {
    false
}
