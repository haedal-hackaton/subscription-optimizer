package com.example.suboptimizer.ai

import com.example.suboptimizer.BillingCycle
import com.example.suboptimizer.MobilePlan
import com.example.suboptimizer.Subscription
import com.example.suboptimizer.UsageSnapshot

// [추가] 사용자 전체의 소비 특징 데이터
internal data class UserConsumptionFeatures(

    val monthlySubscriptionCost: Double,
    val monthlyTelecomCost: Double,
    val subscriptionCount: Double,

    val ottUsageRatio: Double,
    val musicUsageRatio: Double,
    val otherUsageRatio: Double,

    val averageDailyUsage: Double,
    val activeDayRatio: Double

) {

    // [추가] Python K-means 학습 순서와 동일한 벡터
    fun toModelVector(): List<Double> {
        return listOf(
            monthlySubscriptionCost,
            monthlyTelecomCost,
            subscriptionCount,
            ottUsageRatio,
            musicUsageRatio,
            otherUsageRatio,
            averageDailyUsage,
            activeDayRatio
        )
    }
}

// [추가] 구독 서비스를 분류하기 위한 카테고리
private enum class ServiceCategory {
    OTT,
    MUSIC,
    OTHER
}

// [추가] 사용자 전체 소비 데이터 추출
internal object UserConsumptionFeatureExtractor {

    fun extract(
        subscriptions: List<Subscription>,
        mobilePlan: MobilePlan,
        snapshot: UsageSnapshot
    ): UserConsumptionFeatures {

        val dayCount = snapshot.window.dates.size

        require(dayCount > 0) {
            "사용 기록 조회 기간이 올바르지 않습니다."
        }

        // [추가] 월 환산 구독료
        val monthlyCost = subscriptions.sumOf { subscription ->

            when (subscription.billingCycle) {

                BillingCycle.MONTHLY ->
                    subscription.amountWon.toDouble()

                BillingCycle.YEARLY ->
                    subscription.amountWon.toDouble() / 12.0
            }
        }

        // [추가] 연결된 앱 패키지 수집
        val linkedPackages = subscriptions
            .mapNotNull { it.appPackageName?.takeIf(String::isNotBlank) }
            .distinct()

        // [추가] 날짜별 연결 앱 사용 시간
        val packageDailyUsage = linkedPackages.associateWith { packageName ->

            List(dayCount) { index ->
                (
                        snapshot.dailyByPackage[packageName]
                            ?.getOrNull(index) ?: 0L
                        ).coerceAtLeast(0L)
            }
        }

        // [추가] 전체 구독 앱의 일별 사용량
        val dailyTotals = List(dayCount) { index ->

            packageDailyUsage.values.sumOf { usage ->
                usage[index]
            }
        }

        // [추가] 일평균 사용 시간 (분)
        val averageDailyUsage =
            dailyTotals.sum().toDouble() /
                    dayCount / 60_000.0

        // [추가] 사용일 비율
        val activeDays = dailyTotals.count { it > 0L }

        val activeDayRatio =
            activeDays.toDouble() / dayCount


        // [추가] 구독 서비스별 카테고리 연결
        val packageCategories = subscriptions.mapNotNull { subscription ->

            val packageName = subscription.appPackageName
                ?.takeIf(String::isNotBlank)
                ?: return@mapNotNull null

            val category = getCategory(subscription.serviceName)

            packageName to category
        }.toMap()

        // [추가] 카테고리별 사용 시간 계산
        val categoryUsage = mutableMapOf<ServiceCategory, Long>()

        packageCategories.forEach { (packageName, category) ->

            val usage = packageDailyUsage[packageName]
                ?.sum() ?: 0L

            categoryUsage[category] =
                (categoryUsage[category] ?: 0L) + usage
        }

        val classifiedTotal = categoryUsage.values.sum()

        // [추가] OTT 사용 비중
        val ottRatio = calculateRatio(
            categoryUsage[ServiceCategory.OTT] ?: 0L,
            classifiedTotal
        )

        // [추가] 음악 사용 비중
        val musicRatio = calculateRatio(
            categoryUsage[ServiceCategory.MUSIC] ?: 0L,
            classifiedTotal
        )

        // [추가] 클라우드 사용 비중
        val otherUsageRatio = calculateRatio(
            categoryUsage[ServiceCategory.OTHER] ?: 0L,
            classifiedTotal
        )

        return UserConsumptionFeatures(

            monthlySubscriptionCost = monthlyCost,

            monthlyTelecomCost =
                mobilePlan.monthlyBillWon?.toDouble() ?: 0.0,

            subscriptionCount =
                subscriptions.size.toDouble(),

            ottUsageRatio = ottRatio,
            musicUsageRatio = musicRatio,
            otherUsageRatio = otherUsageRatio,

            averageDailyUsage = averageDailyUsage,
            activeDayRatio = activeDayRatio
        )
    }

    // [추가] 카테고리 사용 비율 계산
    private fun calculateRatio(
        categoryUsage: Long,
        totalUsage: Long
    ): Double {

        return if (totalUsage > 0L) {
            categoryUsage.toDouble() / totalUsage
        } else {
            0.0
        }
    }

    // [추가] 서비스명으로 카테고리 판별
    private fun getCategory(
        serviceName: String
    ): ServiceCategory {

        val name = serviceName.lowercase()

        return when {

            listOf(
                "스포티파이", "멜론", "지니", "플로",
                "spotify", "melon", "genie", "flo",
                "youtube music", "유튜브 뮤직"

            ).any { name.contains(it) } ->
                ServiceCategory.MUSIC

            listOf(
                "넷플릭스", "티빙", "웨이브", "왓챠",
                "디즈니", "쿠팡플레이",
                "netflix", "tving", "wavve",
                "watcha", "disney", "coupang play",
                "유튜브", "youtube"
            ).any { name.contains(it) } ->
                ServiceCategory.OTT

            // [추가] 나머지 서비스는 기타 구독으로 분류
            else -> ServiceCategory.OTHER
        }
    }
}