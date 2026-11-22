package com.example.suboptimizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import com.example.suboptimizer.ai.ConsumptionFeatureExtractor

class ConsumptionFeatureExtractorTest {

    // [추가] 월간 구독의 소비 특징값 계산 테스트
    @Test
    fun extractsMonthlySubscriptionFeatures() {

        val subscription = Subscription(
            serviceName = "넷플릭스",
            amountWon = 12000L,
            billingCycle = BillingCycle.MONTHLY,
            nextPaymentDate = LocalDate.of(2026, 12, 1),
            appPackageName = "com.example.netflix"
        )

        val window = UsageWindow(
            Instant.parse("2026-11-21T15:30:00Z"),
            ZoneId.of("Asia/Seoul")
        )

        // 일별 사용 시간: 분 단위로 환산하면
        // 0, 60, 30, 0, 90, 60, 0분
        val usage = listOf(
            0L,
            60L * 60_000,
            30L * 60_000,
            0L,
            90L * 60_000,
            60L * 60_000,
            0L
        )

        val snapshot = UsageSnapshot(
            window = window,
            dailyByPackage = mapOf(
                "com.example.netflix" to usage
            ),
            todayApps = emptyList()
        )

        val result = ConsumptionFeatureExtractor.extract(
            subscription,
            snapshot
        )

        // 결과 검증
        assertEquals("넷플릭스", result?.serviceName)
        assertEquals(12000.0, result?.monthlyCostWon ?: 0.0, 0.001)

        assertEquals(
            240.0 / 7.0,
            result?.averageDailyUsageMinutes ?: 0.0,
            0.001
        )

        assertEquals(
            4.0 / 7.0,
            result?.activeDayRatio ?: 0.0,
            0.001
        )

        assertEquals(
            (240.0 / 7.0) * 30.0 / 12.0,
            result?.minutesPer1000Won ?: 0.0,
            0.001
        )
    }

    // [추가] 연간 결제 금액을 월 환산하는 테스트
    @Test
    fun convertsYearlySubscriptionToMonthlyCost() {

        val subscription = Subscription(
            serviceName = "연간 구독",
            amountWon = 120000L,
            billingCycle = BillingCycle.YEARLY,
            nextPaymentDate = LocalDate.of(2027, 11, 1),
            appPackageName = "com.example.yearly"
        )

        val window = UsageWindow(
            Instant.parse("2026-11-21T15:30:00Z"),
            ZoneId.of("Asia/Seoul")
        )

        val snapshot = UsageSnapshot(
            window = window,
            dailyByPackage = mapOf(
                "com.example.yearly" to List(7) { 60_000L }
            ),
            todayApps = emptyList()
        )

        val result = ConsumptionFeatureExtractor.extract(
            subscription,
            snapshot
        )

        assertEquals(
            10000.0,
            result?.monthlyCostWon ?: 0.0,
            0.001
        )
    }

    // [추가] 앱 연결 정보가 없으면 분석 대상에서 제외
    @Test
    fun returnsNullWhenPackageNameIsMissing() {

        val subscription = Subscription(
            serviceName = "연결되지 않은 구독",
            amountWon = 10000L,
            billingCycle = BillingCycle.MONTHLY,
            nextPaymentDate = LocalDate.of(2026, 12, 1),
            appPackageName = null
        )

        val window = UsageWindow(
            Instant.parse("2026-11-21T15:30:00Z"),
            ZoneId.of("Asia/Seoul")
        )

        val snapshot = UsageSnapshot(
            window = window,
            dailyByPackage = emptyMap(),
            todayApps = emptyList()
        )

        val result = ConsumptionFeatureExtractor.extract(
            subscription,
            snapshot
        )

        assertNull(result)
    }
}