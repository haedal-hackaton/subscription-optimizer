package com.example.suboptimizer

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MembershipBenefitComparisonTest {
    @Test
    fun wowComparesTheRecordedBenefitWithOneMonthlyFee() {
        val subscription = subscription(CatalogService.COUPANG_WOW, 7890)
        val total = total("2026-10-24", "2026-11-23", 5000)
        val comparison = requireNotNull(compareMembershipBenefit(subscription, total, LocalDate.parse("2026-11-24")))

        assertEquals(MembershipFeeBasis.MONTHLY, comparison.basis)
        assertEquals(BigDecimal("7890"), comparison.feeWon)
        assertEquals(BigDecimal("-2890"), comparison.benefitMinusFeeWon)
        assertFalse(comparison.inProgress)
    }

    @Test
    fun naverUsesMonthlyAverageForAnnualPaymentAndAcceptsFirstMembershipPeriod() {
        val subscription = subscription(CatalogService.NAVER_PLUS, 46800, BillingCycle.YEARLY)
        val total = total("2026-01-01", "2026-02-01", 4500)
        val comparison = requireNotNull(compareMembershipBenefit(subscription, total, LocalDate.parse("2026-02-01")))

        assertEquals(MembershipFeeBasis.ANNUAL_MONTHLY_AVERAGE, comparison.basis)
        assertEquals(BigDecimal("3900"), comparison.feeWon)
        assertEquals(BigDecimal("600"), comparison.benefitMinusFeeWon)
        assertTrue(comparison.inProgress)
    }

    @Test
    fun endOfMonthClampingAndAFullYearKeepTheCorrectFee() {
        val wow = subscription(CatalogService.COUPANG_WOW, 12000, BillingCycle.YEARLY)
        val today = LocalDate.parse("2028-03-01")
        val monthly = total("2028-01-31", "2028-02-28", 0)
        val annual = total("2027-03-01", "2028-02-29", 12000)
        val monthlyComparison = requireNotNull(compareMembershipBenefit(wow, monthly, today))
        val annualComparison = requireNotNull(compareMembershipBenefit(wow, annual, today))

        assertEquals(BigDecimal("-1000"), monthlyComparison.benefitMinusFeeWon)
        assertEquals(MembershipFeeBasis.ANNUAL, annualComparison.basis)
        assertEquals(BigDecimal.ZERO, annualComparison.benefitMinusFeeWon)
    }

    @Test
    fun doesNotAssignAFullFeeToShortOrUnsupportedPeriods() {
        val subscription = subscription(CatalogService.COUPANG_WOW, 7890)
        val today = LocalDate.parse("2026-11-23")
        assertNull(compareMembershipBenefit(subscription, total("2026-11-01", "2026-11-12", 2000), today))
        assertNull(compareMembershipBenefit(subscription, total("2025-11-01", "2026-10-31", 5000), today))
        assertNull(compareMembershipBenefit(subscription, total("2026-12-01", "2026-12-31", 5000), today))
        assertNull(compareMembershipBenefit(subscription.copy(catalogServiceId = CatalogService.NETFLIX.id),
            total("2026-10-01", "2026-10-31", 5000), today))
    }

    private fun subscription(service: CatalogService, fee: Long, cycle: BillingCycle = BillingCycle.MONTHLY) =
        Subscription(service.displayName, fee, cycle, LocalDate.parse("2026-11-24"), catalogServiceId = service.id)

    private fun total(start: String, end: String, amount: Long) =
        MembershipBenefitTotal(LocalDate.parse(start), LocalDate.parse(end), amount)
}
