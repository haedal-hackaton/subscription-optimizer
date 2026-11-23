package com.example.suboptimizer

import java.math.BigDecimal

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
    val netflixTierPricesWon: Map<NetflixBundleTier, Long> = emptyMap()
)

internal data class BundleRecommendation(
    val offer: BundleOffer,
    val observedDays: Map<CatalogService, Int>,
    val separateMonthlyWon: BigDecimal?
) {
    fun monthlyComparison(netflixTier: NetflixBundleTier?, youtubeIndividual: Boolean): BundleMonthlyComparison? {
        if (netflixTier == null || !youtubeIndividual || separateMonthlyWon == null) return null
        val bundlePrice = offer.netflixTierPricesWon[netflixTier] ?: return null
        return BundleMonthlyComparison(bundlePrice, separateMonthlyWon - BigDecimal.valueOf(bundlePrice))
    }
}

internal data class BundleMonthlyComparison(val bundleMonthlyWon: Long, val differenceWon: BigDecimal)

internal const val BUNDLE_CATALOG_CHECKED_ON = "2026-11-23"

private val netflixAndYouTube = setOf(CatalogService.NETFLIX, CatalogService.YOUTUBE_PREMIUM)
private val sktNetflixPlanUrl = "https://m.tworld.co.kr/product/callplan?prod_id=NA00009808"

private val bundleOffers = listOf(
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
        id = "kt_choice_double_youtube_netflix",
        provider = MobileCarrier.KT,
        title = "초이스 더블 유튜브 프리미엄 + 넷플릭스",
        services = netflixAndYouTube,
        conditions = "KT의 해당 휴대폰 요금제 혜택이에요. 넷플릭스 광고형 스탠다드가 기본 제공되고 " +
            "상위 등급은 추가 요금이 있어요. 적용 조건과 실제 통신비를 확인해 주세요.",
        sourceUrl = "https://m.product.kt.com/static/prodetail/1702/mobile/m_htmlUploadType_20260803111045.html"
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
    usageSnapshot: UsageSnapshot?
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

    return bundleOffers.asSequence()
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
