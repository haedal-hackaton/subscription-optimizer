package com.example.suboptimizer

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal enum class MyBoxPlanKind(val label: String, val officialUrl: String) {
    WEB("MYBOX+ 단독 이용권", "https://mybox.naver.com/about/product?tab=mybox"),
    MEMBERSHIP("네이버플러스 MYBOX 추가요금", "https://help.naver.com/service/23168/contents/19910?lang=ko")
}

private data class MyBoxPlan(
    val capacityLabel: String,
    val capacityGb: Int,
    val webMonthlyWon: Long,
    val webYearlyWon: Long,
    val membershipMonthlyWon: Long? = null
) {
    val capacityBytes = capacityGb * BYTES_PER_GB

    fun priceWon(kind: MyBoxPlanKind, cycle: BillingCycle): Long? = when (kind) {
        MyBoxPlanKind.WEB -> when (cycle) {
            BillingCycle.MONTHLY -> webMonthlyWon
            BillingCycle.YEARLY -> webYearlyWon
        }
        MyBoxPlanKind.MEMBERSHIP -> membershipMonthlyWon.takeIf { cycle == BillingCycle.MONTHLY }
    }
}

// MYBOX includes the 30 GB base storage in addition to the advertised TB capacity.
private val plans = listOf(
    MyBoxPlan("30GB", 30, 0, 0),
    MyBoxPlan("80GB", 80, 1_650, 16_500, 0),
    MyBoxPlan("180GB", 180, 3_300, 33_000, 3_300),
    MyBoxPlan("330GB", 330, 5_500, 55_000, 5_500),
    MyBoxPlan("2TB", 30 + 2 * 1024, 11_000, 110_000, 11_000),
    MyBoxPlan("5TB", 30 + 5 * 1024, 28_600, 286_000),
    MyBoxPlan("10TB", 30 + 10 * 1024, 58_300, 583_000, 58_300),
    MyBoxPlan("20TB", 30 + 20 * 1024, 116_600, 1_166_000)
)

internal data class MyBoxCapacityObservation(
    val currentCapacityBytes: Long,
    val peakUsedBytes: Long,
    val observedDays: Int
)

internal data class MyBoxPlanComparison(
    val capacityLabel: String,
    val priceWon: Long,
    val savingsWon: Long
)

internal fun myBoxCapacityObservation(
    storage: MyBoxStorage,
    today: LocalDate,
    zone: ZoneId
): MyBoxCapacityObservation? {
    if (!storage.connected) return null
    val latest = storage.automatic ?: return null
    val latestDate = Instant.ofEpochMilli(latest.checkedAtMillis).atZone(zone).toLocalDate()
    if (latestDate !in UsagePeriod.WEEK.startDate(today)..today) return null

    val recent = recentMyBoxHistory(storage.officialHistory, today)
    val peak = recent.values.maxOfOrNull { it.quota.usedBytes } ?: 0L
    return MyBoxCapacityObservation(
        currentCapacityBytes = latest.quota.quotaBytes,
        peakUsedBytes = maxOf(peak, latest.quota.usedBytes),
        observedDays = (recent.keys + latestDate).size
    )
}

internal fun recommendMyBoxPlan(
    observation: MyBoxCapacityObservation,
    kind: MyBoxPlanKind,
    currentAmountWon: Long,
    billingCycle: BillingCycle
): MyBoxPlanComparison? {
    for (plan in plans) {
        val priceWon = plan.priceWon(kind, billingCycle) ?: continue
        if (plan.capacityBytes < observation.currentCapacityBytes &&
            observation.peakUsedBytes <= plan.capacityBytes * 4 / 5 &&
            priceWon < currentAmountWon
        ) {
            return MyBoxPlanComparison(plan.capacityLabel, priceWon, currentAmountWon - priceWon)
        }
    }
    return null
}
