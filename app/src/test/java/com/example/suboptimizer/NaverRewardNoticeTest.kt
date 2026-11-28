package com.example.suboptimizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NaverRewardNoticeTest {
    private val naver = "com.nhn.android.search"
    private val pay = "com.naverfin.payapp"
    private val label = "네이버플러스 멤버십 추가 적립"

    // Synthetic fixtures exercise the accepted fields before on-device push formats are verified.
    @Test
    fun usesSameReferenceForDuplicateDeliveryAcrossSupportedApps() {
        val reference = "적립 내역 번호: SAMPLE_12345"
        val first = parseNaverRewardNotice(naver, label, "1,250P가 지급되었습니다.", reference)
        val second = parseNaverRewardNotice(pay, "[Npay] $label 1,250포인트 적립 완료", reference, "")
        assertEquals(1250L, first?.points)
        assertNotNull(first?.referenceKey)
        assertEquals(first, second)
    }

    @Test
    fun noUniqueReferenceProducesOnlyAnUnreferencedObservation() {
        val confirmed = "$label: 240 포인트 지급 완료"
        assertEquals(NaverRewardNotice(240, null), parseNaverRewardNotice(pay, confirmed, "", ""))
        assertEquals(
            NaverRewardNotice(240, null),
            parseNaverRewardNotice(pay, confirmed, "적립 번호: SAMPLE1", "적립 번호: SAMPLE2")
        )
    }

    @Test
    fun ignoresOtherAppsGeneralPointsAmbiguousAmountsAndNonFinalCredits() {
        val confirmed = "$label 240P 적립 완료"
        assertNull(parseNaverRewardNotice("com.example.other", confirmed, "", ""))
        for (body in listOf(
            "Npay 포인트 240P 적립 완료", "$label 240P 적립 예정", "$label 240P 적립",
            "$label 240P 적립 취소", "$label 240P 지급 완료\n$label 350P 지급 완료",
            "$label 24,00P 지급 완료", "$label 0P 지급 완료", "결제 승인 금액 3,900원"
        )) {
            assertNull(body, parseNaverRewardNotice(pay, "", body, ""))
        }
        assertNull(parseNaverRewardNotice(pay, confirmed, "구매 취소", ""))
    }
}
