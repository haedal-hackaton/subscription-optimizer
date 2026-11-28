package com.example.suboptimizer

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WowBenefitCaptureTest {
    private val today = LocalDate.of(2026, 11, 24)

    @Test
    fun readsTheOfficialTotalWithoutUsingTheBillingDateOrItemizedAmounts() {
        val capture = """
            와우 멤버십
            2026년 11월 26일에 월 7,890원이 결제됩니다.
            와우 혜택 이만큼 썼어요!
            지난 3개월간 받은 혜택을 확인하세요
            와우 멤버십으로 절약한 금액
            25,500원
            무료배송 12,000원
            쿠폰 할인 5,500원
        """.trimIndent()

        assertEquals(WowBenefitCapture(25_500, null), parseWowBenefitCapture(capture, today))
    }

    @Test
    fun fillsAnExplicitRangeAndRecognizesZeroAsAnAmount() {
        val capture = """
            와우 멤버십으로 절약한 금액 ０ 원
            혜택 기간 2026. 10. 1. ~ 2026년 10월 31일
        """.trimIndent()

        val expected = WowBenefitCapture(0, LocalDate.of(2026, 10, 1)..LocalDate.of(2026, 10, 31))
        assertEquals(expected, parseWowBenefitCapture(capture, today))
    }

    @Test
    fun supportsAWrappedHeadingAndAnUnlabelledRangeBesideTheTotal() {
        val capture = """
            와우 멤버십으로
            절약한 금액
            총 3, 000 원
            2026-10-24 – 2026-11-23
            이벤트 2026-12-01~2026-12-03
        """.trimIndent()

        val expected = WowBenefitCapture(3_000, LocalDate.of(2026, 10, 24)..LocalDate.of(2026, 11, 23))
        assertEquals(expected, parseWowBenefitCapture(capture, today))
    }

    @Test
    fun refusesUnrelatedAndAmbiguousAmounts() {
        assertNull(parseWowBenefitCapture("와우 회원 할인 2,500원\n총 결제 금액 12,000원", today))
        assertNull(parseWowBenefitCapture("총 절약 금액 2,500원", today))
        assertNull(parseWowBenefitCapture("와우 멤버십으로 절약한 금액 12,00원", today))
        assertNull(parseWowBenefitCapture("와우 멤버십으로 절약한 금액 - 1,200원", today))
        assertNull(parseWowBenefitCapture("와우 혜택 합계 2,500원\n와우 혜택 합계 3,500원", today))
    }

    @Test
    fun leavesUnclearOrInvalidDatesBlank() {
        val total = "와우 혜택 합계 9,000원\n"
        for (period in listOf(
            "혜택 기간 2026-02-30 ~ 2026-03-29",
            "혜택 기간 2026-10-31 ~ 2026-10-01",
            "혜택 기간 2026-12-01 ~ 2026-12-31",
            "혜택 기간 10월 1일 ~ 10월 31일",
            "혜택 기간 2026-10-01 ~ 2026-10-31\n혜택 기간 2026-11-01 ~ 2026-11-20"
        )) {
            assertEquals(period, WowBenefitCapture(9_000, null), parseWowBenefitCapture(total + period, today))
        }
    }
}
