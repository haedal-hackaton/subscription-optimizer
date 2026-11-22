package com.example.suboptimizer.ai
import com.example.suboptimizer.BillingCycle
import com.example.suboptimizer.Subscription
import com.example.suboptimizer.UsageSnapshot
import kotlin.math.sqrt

// [추가] 머신러닝 학습에 사용할 소비 특징 데이터
internal data class ConsumptionFeatures(
    val subscriptionId: String,
    val serviceName: String,
    val packageName: String,

    // 월 환산 구독료
    val monthlyCostWon: Double,

    // 일평균 앱 사용 시간 (분)
    val averageDailyUsageMinutes: Double,

    // 사용한 날짜의 비율 (0.0 ~ 1.0)
    val activeDayRatio: Double,

    // 날짜별 사용 시간의 표준편차 (분)
    val dailyUsageStdDevMinutes: Double,

    // 월 구독료 1,000원당 예상 사용 시간 (분)
    val minutesPer1000Won: Double
) {

    // [추가] K-means 모델에 전달할 숫자 배열
    fun toModelVector(): List<Double> {
        return listOf(
            monthlyCostWon,
            averageDailyUsageMinutes,
            activeDayRatio,
            dailyUsageStdDevMinutes,
            minutesPer1000Won
        )
    }
}

// [추가] 구독 및 앱 사용 기록을 머신러닝 특징값으로 변환
internal object ConsumptionFeatureExtractor {

    fun extract(
        subscription: Subscription,
        snapshot: UsageSnapshot
    ): ConsumptionFeatures? {

        // [추가] 연결된 앱 패키지 확인
        val packageName =
            subscription.appPackageName ?: return null

        // [추가] 해당 서비스의 날짜별 사용 시간 확인
        val dailyMillis =
            snapshot.dailyByPackage[packageName] ?: return null

        val dayCount = snapshot.window.dates.size

        if (dayCount == 0 || dailyMillis.size != dayCount) {
            return null
        }

        // [추가] 밀리초를 분 단위로 변환
        val dailyMinutes = dailyMillis.map {
            it.coerceAtLeast(0L) / 60_000.0
        }

        // [추가] 월 환산 구독료 계산
        val monthlyCost = when (subscription.billingCycle) {
            BillingCycle.MONTHLY ->
                subscription.amountWon.toDouble()

            BillingCycle.YEARLY ->
                subscription.amountWon / 12.0
        }

        // [추가] 일평균 사용 시간
        val averageDaily = dailyMinutes.average()

        // [추가] 실제 사용한 날짜 비율
        val activeDays = dailyMinutes.count { it > 0.0 }

        val activeRatio =
            activeDays.toDouble() / dayCount

        // [추가] 일별 사용량 표준편차
        val variance = dailyMinutes.sumOf {
            val difference = it - averageDaily
            difference * difference
        } / dayCount

        val standardDeviation = sqrt(variance)

        // [추가] 30일 기준 예상 사용 시간
        val estimatedMonthlyUsage = averageDaily * 30.0

        // [추가] 구독료 1,000원당 사용 시간
        val usagePer1000Won =
            if (monthlyCost > 0.0) {
                estimatedMonthlyUsage / monthlyCost * 1000.0
            } else {
                0.0
            }

        return ConsumptionFeatures(
            subscriptionId = subscription.id,
            serviceName = subscription.serviceName,
            packageName = packageName,
            monthlyCostWon = monthlyCost,
            averageDailyUsageMinutes = averageDaily,
            activeDayRatio = activeRatio,
            dailyUsageStdDevMinutes = standardDeviation,
            minutesPer1000Won = usagePer1000Won
        )
    }
}