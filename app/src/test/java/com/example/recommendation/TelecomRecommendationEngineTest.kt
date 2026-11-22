package com.example.suboptimizer.recommendation

import org.junit.Assert.*
import org.junit.Test

internal class TelecomRecommendationEngineTest {

    // [테스트 1] 넷플릭스와 티빙 혜택 매칭
    @Test
    fun matchesMultipleOTTServices() {

        val results = TelecomRecommendationEngine.recommend(
            subscribedServices = listOf("넷플릭스", "티빙"),
            consumptionType = "OTT 중심 소비형",
            currentCarrier = "SKT",
            currentPlanName = null
        )

        // SKT 베스트 Max/Pro에서 두 서비스 모두 매칭
        val sktResult = results.firstOrNull {
            it.benefit.benefitId == "SKT_BEST_PRO_NETFLIX"
        }

        assertNotNull(sktResult)

        assertEquals(
            2,
            sktResult!!.matchedServices.size
        )
    }

    // [테스트 2] 현재 통신사와 요금제 일치 여부
    @Test
    fun detectsEligiblePlanMatch() {

        val results = TelecomRecommendationEngine.recommend(
            subscribedServices = listOf("넷플릭스"),
            consumptionType = "OTT 중심 소비형",
            currentCarrier = "LG U+",
            currentPlanName = "넷플릭스 플러스플랜130"
        )

        val result = results.first {
            it.benefit.benefitId == "UPLUS_NETFLIX_PLUS"
        }

        assertTrue(result.isCurrentCarrier)
        assertTrue(result.matchesEligiblePlanName)
    }

    // [테스트 3] 음악 서비스 매칭
    @Test
    fun matchesMusicServices() {

        val results = TelecomRecommendationEngine.recommend(
            subscribedServices = listOf("유튜브 프리미엄"),
            consumptionType = "음악 중심 소비형",
            currentCarrier = null,
            currentPlanName = null
        )

        // 유튜브 프리미엄 관련 혜택이 포함되어야 함
        assertTrue(
            results.any {
                "유튜브 프리미엄" in it.matchedServices
            }
        )
    }

    // [테스트 4] 등록 구독과 관련 없는 혜택은 제외
    @Test
    fun excludesUnrelatedBenefits() {

        val results = TelecomRecommendationEngine.recommend(
            subscribedServices = listOf("테스트 전용 서비스"),
            consumptionType = null,
            currentCarrier = null,
            currentPlanName = null
        )

        assertTrue(results.isEmpty())
    }

    // [테스트 5] 현재 요금제에 맞지 않으면 일치로 표시    하지 않음
    @Test
    fun rejectsUnmatchedPlanName() {

        val results = TelecomRecommendationEngine.recommend(
            subscribedServices = listOf("넷플릭스"),
            consumptionType = "OTT 중심 소비형",
            currentCarrier = "LG U+",
            currentPlanName = "일반 요금제"
        )

        val result = results.first {
            it.benefit.benefitId == "UPLUS_NETFLIX_PLUS"
        }

        assertTrue(result.isCurrentCarrier)
        assertFalse(result.matchesEligiblePlanName)
    }

}