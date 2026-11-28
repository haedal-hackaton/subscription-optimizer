package com.example.suboptimizer

import java.math.BigDecimal
import java.time.LocalDate

internal enum class NetflixBundleTier(val label: String) {
    WITH_ADS("광고형 스탠다드"),
    STANDARD("스탠다드"),
    PREMIUM("프리미엄")
}

internal data class BundleOffer(
    val id: String,
    val provider: MobileCarrier,
    val title: String,
    val services: Set<CatalogService>,
    val conditions: String,
    val sourceUrl: String,
    val availableAcrossCarriers: Boolean = false,
    val netflixTierPricesWon: Map<NetflixBundleTier, Long> = emptyMap(),
    val ktPrices: KtBundlePrices? = null,
    val standaloneMonthlyWon: Long? = null,
    val officialCheckedOn: LocalDate? = null
) {
    val isKtChoiceDouble: Boolean get() = id == KT_CHOICE_DOUBLE_OFFER_ID
}

internal data class KtBundlePrices(
    val baseMonthlyWon: Long,
    val youtubeUpgradeWon: Long,
    val netflixUpgradesWon: Map<NetflixBundleTier, Long>
)

internal data class BundleRecommendation(
    val offer: BundleOffer,
    val observedDays: Map<CatalogService, Int>,
    val separateMonthlyWon: BigDecimal?
) {
    fun ktPlanCostChange(plan: MobilePlan?): KtPlanCostChange? {
        if (!offer.isKtChoiceDouble || plan?.carrier != MobileCarrier.KT) return null
        val prices = offer.ktPrices ?: return null
        return ktChoiceDoubleCostChange(plan.ktComparisonPlan, plan.familyDiscount, prices.baseMonthlyWon)
    }

    fun monthlyComparison(
        netflixTier: NetflixBundleTier?,
        youtubeIndividual: Boolean,
        plan: MobilePlan? = null
    ): BundleMonthlyComparison? {
        if (netflixTier == null || !youtubeIndividual || separateMonthlyWon == null) return null
        if (offer.isKtChoiceDouble) {
            val prices = offer.ktPrices ?: return null
            val costChange = ktPlanCostChange(plan) ?: return null
            val netflixUpgrade = prices.netflixUpgradesWon[netflixTier] ?: return null
            val ottAddOns = prices.youtubeUpgradeWon + netflixUpgrade
            val newCost = ottAddOns + costChange.baseIncreaseWon - costChange.familyDiscountIncreaseWon
            return BundleMonthlyComparison(ottAddOns, separateMonthlyWon - BigDecimal.valueOf(newCost), costChange)
        }
        val bundlePrice = offer.netflixTierPricesWon[netflixTier] ?: return null
        return BundleMonthlyComparison(bundlePrice, separateMonthlyWon - BigDecimal.valueOf(bundlePrice))
    }
}

internal data class BundleMonthlyComparison(
    val bundleMonthlyWon: Long,
    val differenceWon: BigDecimal,
    val ktPlanCostChange: KtPlanCostChange? = null
)

internal const val BUNDLE_CATALOG_CHECKED_ON = "2026-11-23"
private const val KT_CHOICE_DOUBLE_OFFER_ID = "kt_choice_double_youtube_netflix"

private val netflixAndYouTube = setOf(CatalogService.NETFLIX, CatalogService.YOUTUBE_PREMIUM)
private val sktNetflixPlanUrl = "https://m.tworld.co.kr/product/callplan?prod_id=NA00009808"

internal val bundledBundleOffers = listOf(
    BundleOffer(
        id = "uplus_double_streaming",
        provider = MobileCarrier.LGU,
        title = "유독 더블 스트리밍 연간권",
        services = netflixAndYouTube,
        conditions = "통신사와 관계없이 가입할 수 있어요. 12개월 약정 상품으로 일찍 해지하면 할인반환금이 생겨요. " +
            "기존 유튜브 프리미엄 이용 중에는 전환 가능 시점을 확인해 주세요.",
        sourceUrl = "https://www.lguplus.com/pogg/product/double-streaming-3rd/",
        availableAcrossCarriers = true,
        netflixTierPricesWon = mapOf(
            NetflixBundleTier.WITH_ADS to 18_900L,
            NetflixBundleTier.STANDARD to 24_400L,
            NetflixBundleTier.PREMIUM to 26_900L
        )
    ),
    BundleOffer(
        id = KT_CHOICE_DOUBLE_OFFER_ID,
        provider = MobileCarrier.KT,
        title = "초이스 더블 유튜브 프리미엄 + 넷플릭스",
        services = netflixAndYouTube,
        conditions = "유튜브 Premium Lite와 넷플릭스 광고형 스탠다드가 기본이에요. " +
            "유튜브 Premium과 넷플릭스 상위 등급은 추가 요금이 있어요.",
        sourceUrl = "https://m.product.kt.com/mDic/productDetail.do?ItemCode=1702",
        ktPrices = KtBundlePrices(
            120_000L, 4_450L, mapOf(
                NetflixBundleTier.WITH_ADS to 0L,
                NetflixBundleTier.STANDARD to 6_500L,
                NetflixBundleTier.PREMIUM to 10_000L
            )
        )
    ),
    BundleOffer(
        id = "skt_netflix_youtube",
        provider = MobileCarrier.SKT,
        title = "T 우주 넷플릭스 + 유튜브 프리미엄",
        services = netflixAndYouTube,
        conditions = "대상 SKT 요금제에서 T 우주의 Netflix + 추가 상품을 가입하고, 추가 OTT로 YouTube Premium을 " +
            "선택하는 조합이에요. 대상 요금제와 선택한 등급의 실제 청구액을 확인해 주세요.",
        sourceUrl = sktNetflixPlanUrl
    ),
    BundleOffer(
        id = "skt_netflix_tving",
        provider = MobileCarrier.SKT,
        title = "T 우주 넷플릭스 + 티빙",
        services = setOf(CatalogService.NETFLIX, CatalogService.TVING),
        conditions = "대상 SKT 요금제에서 T 우주의 Netflix + 추가 상품을 가입하고, 추가 OTT로 티빙을 " +
            "선택하는 조합이에요. 대상 요금제와 선택한 등급의 실제 청구액을 확인해 주세요.",
        sourceUrl = sktNetflixPlanUrl
    )
)

internal fun bundleRecommendations(
    subscriptions: List<Subscription>,
    carrier: MobileCarrier,
    usageSnapshot: UsageSnapshot?,
    offers: List<BundleOffer> = bundledBundleOffers
): List<BundleRecommendation> {
    val registered = subscriptions.mapNotNull { subscription ->
        val service = if (subscription.catalogServiceId != null) {
            CatalogService.fromId(subscription.catalogServiceId)
        } else {
            // Older registrations may have been saved before the service picker existed.
            when (subscription.serviceName.trim().lowercase()) {
                "netflix", "넷플릭스" -> CatalogService.NETFLIX
                "youtube premium", "유튜브 프리미엄" -> CatalogService.YOUTUBE_PREMIUM
                "tving", "티빙" -> CatalogService.TVING
                "밀리의서재", "밀리의 서재" -> CatalogService.MILLIE
                else -> null
            }
        }
        service?.let { it to subscription }
    }.groupBy({ it.first }, { it.second })

    val observed = registered.mapNotNull { (service, records) ->
        val packageName = service.app?.packageName ?: return@mapNotNull null
        if (records.none { it.appPackageName == packageName }) return@mapNotNull null
        val dayCount = usageSnapshot?.dailyByPackage?.get(packageName)?.count { it > 0L } ?: 0
        dayCount.takeIf { it > 0 }?.let { service to it }
    }.toMap()

    return offers.asSequence()
        .filter { (it.availableAcrossCarriers || it.provider == carrier) && registered.keys.containsAll(it.services) }
        .map { offer ->
            val uniqueRecords = offer.services.mapNotNull { registered.getValue(it).singleOrNull() }
            val separateMonthlyWon = uniqueRecords.takeIf { it.size == offer.services.size }
                ?.let { subscriptionCosts(it).monthlyAverageWon }
            BundleRecommendation(offer, observed.filterKeys { it in offer.services }, separateMonthlyWon)
        }
        .sortedWith(
            compareByDescending<BundleRecommendation> { it.observedDays.size }
                .thenByDescending { it.observedDays.values.sum() }
                .thenByDescending { it.offer.provider == carrier }
                .thenByDescending { it.offer.netflixTierPricesWon.isNotEmpty() }
        )
        .toList()
}
