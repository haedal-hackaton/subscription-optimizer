package com.example.suboptimizer

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CoupangOrderTest {
    private val today = LocalDate.of(2026, 11, 22)
    private val first = today.minusDays(84).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test
    fun acceptsRecognizedPaymentAndFullCancellationWithTheSameFingerprint() {
        val payment = parseCoupangOrderNotice("주문 결제 완료", "주문번호: 12345678901 · 9,900원")
        val cancellation = parseCoupangOrderNotice("주문 취소 완료", "주문번호 12345678901")
        assertNotNull(payment)
        assertNotNull(cancellation)
        assertEquals(CoupangOrderStatus.PAID, payment?.status)
        assertEquals(CoupangOrderStatus.CANCELLED, cancellation?.status)
        assertEquals(payment?.orderKey, cancellation?.orderKey)
        assertNotEquals("12345678901", payment?.orderKey)
    }

    @Test
    fun rejectsMembershipAdsAmbiguousOrdersAndPartialCancellation() {
        val cases = listOf(
            "와우 멤버십 결제 완료" to "주문번호 12345678901",
            "결제 완료" to "와우 이용료 · 주문번호 12345678901",
            "배송 완료" to "주문번호 12345678901",
            "결제 완료 시 쿠폰 지급" to "주문번호 12345678901",
            "결제 완료: 쿠폰 혜택" to "주문번호 12345678901",
            "주문 결제 완료" to "금액 10,000원",
            "주문 결제 완료" to "주문번호 12345678901 주문번호 12345678902",
            "주문 결제 완료" to "주문번호 12345678901-2",
            "주문 부분 취소 완료" to "주문번호 12345678901",
            "주문 취소 완료" to "부분환불 · 주문번호 12345678901",
            "주문 취소 완료" to "일부 상품 취소 · 주문번호 12345678901"
        )
        for ((title, body) in cases) assertNull(parseCoupangOrderNotice(title, body))
    }

    @Test
    fun retainsFirstPaymentAndDoesNotReviveACancelledOrder() {
        val paid = CoupangOrderNotice("same", CoupangOrderStatus.PAID)
        val cancel = paid.copy(status = CoupangOrderStatus.CANCELLED)
        val payment = updateCoupangOrder(null, paid, first)
        assertEquals(first, updateCoupangOrder(payment, paid, first + 10).observedAtMillis)
        val cancelled = updateCoupangOrder(payment, cancel, first + 20)
        assertEquals(cancelled, updateCoupangOrder(cancelled, paid, first + 30))
        assertEquals(CoupangOrderStatus.CANCELLED, updateCoupangOrder(
            updateCoupangOrder(null, cancel, first + 20), paid, first
        ).status)
    }

    @Test
    fun comparesThreeCompletePeriodsAndOmitsTodayAndCancellations() {
        val orders = purchases(0, 6) + purchases(28, 4) + purchases(56, 2) +
            purchases(84, 9) +
            CoupangObservedOrder("cancelled", first + 10, CoupangOrderStatus.CANCELLED)
        val result = coupangOrderDecline(first, orders, today, ZoneOffset.UTC)
        assertEquals(listOf(6, 4, 2), result?.counts)
    }

    @Test
    fun withholdsRecommendationAfterGapWithEmptyPeriodsOrWithoutContinuedDecline() {
        val decline = purchases(0, 6) + purchases(28, 4) + purchases(56, 2)
        assertNull(coupangOrderDecline(null, decline, today, ZoneOffset.UTC))
        assertNull(coupangOrderDecline(first + 1, decline, today, ZoneOffset.UTC))
        assertNull(coupangOrderDecline(first, decline.filterNot { it.orderKey.startsWith("56:") }, today, ZoneOffset.UTC))
        assertNull(coupangOrderDecline(
            first, purchases(0, 6) + purchases(28, 3) + purchases(56, 3), today, ZoneOffset.UTC
        ))
    }

    private fun purchases(day: Long, count: Int) = List(count) {
        val time = today.minusDays(84).plusDays(day).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        CoupangObservedOrder("$day:$it", time + it, CoupangOrderStatus.PAID)
    }
}
