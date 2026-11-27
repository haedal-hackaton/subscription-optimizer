package com.example.suboptimizer

import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal data class NaverBenefitInsight(
    val earlier: MembershipBenefitTotal,
    val latest: MembershipBenefitTotal
)

internal fun naverBenefitInsight(
    subscription: Subscription,
    totals: List<MembershipBenefitTotal>,
    today: LocalDate
): NaverBenefitInsight? {
    if (membershipBenefitService(subscription) != CatalogService.NAVER_PLUS) return null
    val ended = totals.filter { it.end < today }.sortedByDescending { it.end }.take(2)
    if (ended.size < 2) return null
    val (latest, earlier) = ended
    if (earlier.end.plusDays(1) != latest.start) return null
    val earlierComparison = compareMembershipBenefit(subscription, earlier, today) ?: return null
    val latestComparison = compareMembershipBenefit(subscription, latest, today) ?: return null
    if (earlierComparison.basis != latestComparison.basis) return null
    if (earlier.amount.toBigDecimal() * 2.toBigDecimal() >= earlierComparison.feeWon ||
        latest.amount.toBigDecimal() * 2.toBigDecimal() >= latestComparison.feeWon
    ) return null
    return NaverBenefitInsight(earlier, latest)
}

internal data class MyBoxHomeInsight(
    val observation: MyBoxCapacityObservation,
    val comparison: MyBoxPlanComparison
)

internal fun myBoxHomeInsight(
    storage: MyBoxStorage,
    subscription: Subscription,
    kind: MyBoxPlanKind,
    today: LocalDate,
    zone: ZoneId
): MyBoxHomeInsight? {
    if (subscription.catalogServiceId != CatalogService.NAVER_MYBOX.id) return null
    val observation = myBoxCapacityObservation(storage, today, zone) ?: return null
    val history = recentMyBoxHistory(storage.officialHistory, today)
    if (history.values.any { it.quota.quotaBytes != observation.currentCapacityBytes }) return null
    val weekBuckets = history.keys.mapTo(mutableSetOf()) { date ->
        (ChronoUnit.DAYS.between(date, today) / 7).coerceAtMost(3)
    }
    if (weekBuckets.size < 4 || observation.peakUsedBytes > observation.currentCapacityBytes / 2) return null

    val comparison = recommendMyBoxPlan(observation, kind, subscription.amountWon, subscription.billingCycle) ?: return null
    return MyBoxHomeInsight(observation, comparison)
}
