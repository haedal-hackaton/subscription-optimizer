package com.example.suboptimizer.recommendation

// 통신사 혜택 추천 결과
internal data class TelecomRecommendation(

    val benefit: TelecomBenefit,

    // 사용자 구독 서비스 중 매칭된 서비스
    val matchedServices: List<String>,

    // 현재 통신사와 일치하는지
    val isCurrentCarrier: Boolean,

    // 현재 요금제명이 혜택 대상 목록과 일치하는지
    val matchesEligiblePlanName: Boolean,

    // 소비 유형에 따른 추천 설명
    val personalizedMessage: String,

    // 적용 조건 안내
    val eligibilityMessage: String
)

// 서비스 카테고리
private enum class ServiceCategory {
    OTT,
    MUSIC,
    OTHER
}

// 통신사 맞춤 혜택 추천 엔진
internal object TelecomRecommendationEngine {

    fun recommend(
        subscribedServices: List<String>,
        consumptionType: String?,
        currentCarrier: String?,
        currentPlanName: String?
    ): List<TelecomRecommendation> {

        // [1] 사용자 구독 서비스 정규화
        val userServices = subscribedServices.map { service ->
            canonicalService(service) to service
        }

        // [2] 등록된 혜택과 사용자 구독 서비스 비교
        return TelecomBenefitCatalog.benefits.mapNotNull { benefit ->

            val matchedServices =
                benefit.supportedServices.mapNotNull { supported ->

                    val supportedKey = canonicalService(supported)

                    userServices.firstOrNull {
                        it.first == supportedKey
                    }?.second

                }.distinct()

            // 매칭 서비스가 없으면 제외
            if (matchedServices.isEmpty()) {
                return@mapNotNull null
            }

            // [3] 현재 통신사 일치 여부
            val sameCarrier =
                normalizeCarrier(benefit.carrier) ==
                        normalizeCarrier(currentCarrier)

            // [4] 요금제명 일치 여부
            val planMatches =
                sameCarrier &&
                        !currentPlanName.isNullOrBlank() &&
                        benefit.eligiblePlans.any { plan ->
                            normalizePlan(plan) ==
                                    normalizePlan(currentPlanName)
                        }

            // [5] 소비 유형별 추천 설명
            val message = when (consumptionType) {

                "OTT 중심 소비형" ->
                    "영상 콘텐츠 이용 비중이 높습니다. OTT 제휴 혜택을 우선적으로 확인해 보세요."

                "음악 중심 소비형" ->
                    "음악 스트리밍 이용 비중이 높습니다. 음악 구독 및 결합 혜택을 확인해 보세요."

                "고정 지출 부담형" ->
                    "구독 지출에 비해 이용량이 적습니다. 기존 서비스의 할인 조건과 불필요한 구독을 점검해 보세요."

                "균형 소비형" ->
                    "여러 종류의 구독 서비스를 이용하고 있습니다. 다양한 서비스의 결합 혜택을 확인해 보세요."

                else ->
                    "등록된 구독 서비스와 연결되는 혜택입니다."
            }

            // [6] 가입 조건 안내
            val eligibilityMessage = when {

                !sameCarrier ->
                    "해당 통신사로 변경할 경우 대상 요금제와 가입 조건을 확인하세요."

                planMatches ->
                    "등록한 요금제명이 혜택 대상 목록과 일치합니다. 실제 가입 조건을 확인하세요."

                else ->
                    "현재 요금제가 혜택 대상인지 확인이 필요합니다."
            }

            TelecomRecommendation(
                benefit = benefit,
                matchedServices = matchedServices,
                isCurrentCarrier = sameCarrier,
                matchesEligiblePlanName = planMatches,
                personalizedMessage = message,
                eligibilityMessage = eligibilityMessage
            )
        }.sortedWith(

            // [7] 소비 유형에 따른 개인화 우선순위
            compareByDescending<TelecomRecommendation> {
                personalizationScore(it, consumptionType)

            }.thenByDescending {
                it.matchesEligiblePlanName

            }.thenByDescending {
                it.isCurrentCarrier

            }.thenByDescending {
                it.matchedServices.size
            }
        )
    }

    // 소비 유형별 추천 점수 계산
    private fun personalizationScore(
        recommendation: TelecomRecommendation,
        consumptionType: String?
    ): Long {

        val categories = recommendation.matchedServices.map {
            getServiceCategory(it)
        }

        val ottCount = categories.count {
            it == ServiceCategory.OTT
        }

        val musicCount = categories.count {
            it == ServiceCategory.MUSIC
        }

        val categoryDiversity =
            categories.distinct().size

        return when (consumptionType) {

            // OTT 서비스 매칭을 최우선
            "OTT 중심 소비형" ->
                ottCount * 1000L +
                        recommendation.matchedServices.size * 10L

            // 음악 서비스 매칭을 최우선
            "음악 중심 소비형" ->
                musicCount * 1000L +
                        recommendation.matchedServices.size * 10L

            // 카탈로그에 확인된 할인액이 있을 때 우선
            "고정 지출 부담형" ->
                (recommendation.benefit.monthlyDiscountWon ?: 0L)
                    .coerceAtLeast(0L) * 100L

            // 서로 다른 카테고리를 지원하는 혜택 우선
            "균형 소비형" ->
                categoryDiversity * 1000L +
                        recommendation.matchedServices.size * 10L

            // 기본적으로 매칭된 서비스가 많은 혜택 우선
            else ->
                recommendation.matchedServices.size * 100L
        }
    }

    // 서비스별 카테고리 판단
    private fun getServiceCategory(
        serviceName: String
    ): ServiceCategory {

        return when (canonicalService(serviceName)) {

            "netflix",
            "tving",
            "wavve",
            "watcha",
            "disneyplus",
            "youtube",
            "youtubepremium" ->
                ServiceCategory.OTT

            "spotify",
            "melon",
            "genie",
            "youtubemusic" ->
                ServiceCategory.MUSIC

            else ->
                ServiceCategory.OTHER
        }
    }

    // 서비스 이름 통일
    private fun canonicalService(
        serviceName: String
    ): String {

        val name = serviceName.lowercase()
            .replace(" ", "")
            .replace("-", "")
            .replace("_", "")

        return when (name) {

            "넷플릭스", "netflix" ->
                "netflix"

            "티빙", "tving" ->
                "tving"

            "웨이브", "wavve" ->
                "wavve"

            "왓챠", "watcha" ->
                "watcha"

            "디즈니+", "디즈니플러스",
            "disney+", "disneyplus" ->
                "disneyplus"

            "유튜브", "youtube" ->
                "youtube"

            "유튜브프리미엄",
            "youtubepremium" ->
                "youtubepremium"

            "유튜브뮤직",
            "youtubemusic" ->
                "youtubemusic"

            "스포티파이", "spotify" ->
                "spotify"

            "멜론", "melon" ->
                "melon"

            "지니", "지니뮤직", "genie" ->
                "genie"

            else -> name
        }
    }

    // 통신사 이름 비교
    private fun normalizeCarrier(
        carrier: String?
    ): String {

        return carrier
            ?.lowercase()
            ?.replace(" ", "")
            ?: ""
    }

    // 요금제 이름 비교
    private fun normalizePlan(
        plan: String
    ): String {

        return plan
            .lowercase()
            .replace(" ", "")
            .replace("-", "")
            .replace("_", "")
    }
}