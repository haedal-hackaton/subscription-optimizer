package com.example.suboptimizer

import java.math.BigDecimal
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialBundleCatalogTest {
    private val today = LocalDate.of(2026, 11, 25)

    @Test
    fun yudokUsesRecurringPriceAndTierUpgradesFromTheSameOfficialDescription() {
        val result = parseOfficialBundleSource(OfficialBundleSource.YUDOK, """
            <h1>넷플릭스 + 유튜브 프리미엄</h1><p>VIP 할인 적용 시 월 14,900원</p>
            <p>12개월 약정 및 할인반환금 정책에 동의</p>
            <p>더블 스트리밍 연간권을 구독하시면, 월 <b>19,900원</b>에
               넷플릭스 광고형 스탠다드까지 함께 이용하실 수 있습니다.
               그리고 넷플릭스 스탠다드는 월 5,500원, 넷플릭스 프리미엄은 월 8,000원을 추가하시면 선택 가능합니다.</p>
        """, today)!!.single()
        assertEquals(19_900L, result.netflixTierPricesWon[NetflixBundleTier.WITH_ADS])
        assertEquals(25_400L, result.netflixTierPricesWon[NetflixBundleTier.STANDARD])
        assertEquals(27_900L, result.netflixTierPricesWon[NetflixBundleTier.PREMIUM])
        assertEquals(today, result.officialCheckedOn)
    }

    @Test
    fun ktUsesTheRefreshedBaseAndTheMatchingOttUpgradeValues() {
        val offer = parseOfficialBundleSource(OfficialBundleSource.KT_CHOICE, """
            <h1>초이스 더블 유튜브 프리미엄+넷플릭스</h1>
            <div>월 125,000 원</div><small>부가세포함</small>
            <p>Premium Lite를 기본 제공하며, 추가 요금 4,900원으로 Premium으로 업그레이드 가능합니다.</p>
            <p>넷플릭스 광고형 스탠다드를 기본 제공하며(최대 7,000원 할인),
               스탠다드/프리미엄으로 업그레이드 시 6,500원/10,000원 차액이 발생합니다.</p>
        """, today)!!.single()
        val plan = MobilePlan(
            carrier = MobileCarrier.KT, ktComparisonPlan = KtComparisonPlan.BASIC_110,
            familyDiscount = FamilyDiscountSelection(FamilyBundle.NONE)
        )
        val record = BundleRecommendation(offer, emptyMap(), BigDecimal("28400"))
        val comparison = record.monthlyComparison(NetflixBundleTier.STANDARD, true, plan)!!
        assertEquals(11_400L, comparison.bundleMonthlyWon)
        assertEquals(KtPlanCostChange(56_000, 0), comparison.ktPlanCostChange)
    }

    @Test
    fun sktReadsNewSupportedCombinationsAndDropsAnExpiredOffer() {
        val official = """
            <h1>베스트 Pro(넷플릭스)</h1>
            <p>2027년 6월 30일(수)까지 가입하실 수 있습니다.</p>
            <table><caption>넷플릭스 할인 혜택 안내표</caption>
             <tr><th>최대 할인 금액</th><th>추가 혜택</th></tr>
             <tr><td>베스트 Max (넷플릭스)</td>
             <td>T 우주 ‘Netflix + 추가 상품’ 가입 시 혜택 적용</td><td>추가 OTT 1개를 월 1,000원부터 이용 가능</td>
             <td>유튜브 프리미엄<br>티빙<br>밀리의서재<br>웨이브<br>중 택 1 가능</td></tr>
             <tr><td>베스트 Pro (넷플릭스)</td></tr>
            </table>
        """
        val result = parseOfficialBundleSource(OfficialBundleSource.SKT, official, today)!!
        val millie = result.single { CatalogService.MILLIE in it.services }
        assertEquals(setOf(CatalogService.MILLIE, CatalogService.NETFLIX), millie.services)
        assertTrue(result.all { it.netflixTierPricesWon.isEmpty() && it.officialCheckedOn == today })
        assertEquals(emptyList<BundleOffer>(), parseOfficialBundleSource(OfficialBundleSource.SKT, official, LocalDate.of(2027, 7, 1)))
    }

    @Test
    fun aNewOfferUsesExistingRegisteredSubscriptionsAndUnverifiedPriceIsWithheld() = runBlocking {
        val catalog = refreshOfficialBundleCatalog(setOf(OfficialBundleSource.KT_MILLIE, OfficialBundleSource.YUDOK), today) { source ->
            when (source) {
                OfficialBundleSource.KT_MILLIE -> """
                    <h1>밀리의서재</h1><p>KT고객에게만 할인 혜택이 제공</p>
                    <table><tr><td>밀리의서재</td><td>정상가 11,900원 할인가 9,900원</td><td>전자책 월 정기구독</td></tr></table>
                """
                else -> "<p>첫 달 특가 월 14,900원</p>"
            }
        }
        val subscription = Subscription(
            "밀리의서재", 11_900, BillingCycle.MONTHLY, today, catalogServiceId = CatalogService.MILLIE.id
        )
        val match = bundleRecommendations(listOf(subscription), MobileCarrier.KT, null, catalog.offers).single()
        assertEquals(9_900L, match.offer.standaloneMonthlyWon)
        assertTrue(bundleRecommendations(listOf(subscription), MobileCarrier.SKT, null, catalog.offers).isEmpty())
        assertEquals(setOf(OfficialBundleSource.YUDOK), catalog.unavailableSources)
        val fallback = catalog.offers.single { it.provider == MobileCarrier.LGU }
        assertNull(fallback.officialCheckedOn)
        assertFalse(fallback.netflixTierPricesWon.isNotEmpty())
    }

    @Test
    fun networkFailureKeepsManualOfferLinksWithoutUsingOldPrices() = runBlocking {
        val sources = bundleSourcesFor(MobileCarrier.KT)
        val catalog = refreshOfficialBundleCatalog(sources, today) { throw IOException("Connection failed") }

        assertEquals(sources, catalog.unavailableSources)
        assertEquals(setOf(MobileCarrier.KT, MobileCarrier.LGU), catalog.offers.map { it.provider }.toSet())
        assertTrue(catalog.offers.all { it.ktPrices == null && it.netflixTierPricesWon.isEmpty() })
    }
}
