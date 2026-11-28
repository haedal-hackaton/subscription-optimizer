package com.example.suboptimizer

import java.io.IOException
import java.net.URI
import java.text.Normalizer
import java.time.DateTimeException
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup

internal enum class OfficialBundleSource(
    val url: String,
    val ktItemCode: String? = null,
    val referenceUrl: String? = null
) {
    YUDOK("https://www.lguplus.com/pogg/product/double-streaming-3rd/"),
    KT_CHOICE(
        "https://m.product.kt.com/mDic/productDetail.do?ItemCode=1702", "1702",
        "https://m.product.kt.com/static/prodetail/1702/mobile/m_htmlUploadType_20261123101456.html"
    ),
    SKT("https://m.tworld.co.kr/product/callplan?prod_id=NA00009808"),
    KT_MILLIE(
        "https://product.kt.com/wDic/productDetail.do?ItemCode=1585", "1585",
        "https://product.kt.com/static/prodetail/1585/mobile/m_htmlUploadType_20250905135044.html"
    );

    val fallbackOffers: List<BundleOffer>
        get() = bundledBundleOffers.filter { it.sourceUrl == url }.map { offer ->
            offer.copy(netflixTierPricesWon = emptyMap(), ktPrices = null)
        }
}

internal fun bundleSourcesFor(carrier: MobileCarrier): Set<OfficialBundleSource> = when (carrier) {
    MobileCarrier.SKT -> setOf(OfficialBundleSource.SKT, OfficialBundleSource.YUDOK)
    MobileCarrier.KT -> setOf(OfficialBundleSource.KT_CHOICE, OfficialBundleSource.YUDOK, OfficialBundleSource.KT_MILLIE)
    else -> setOf(OfficialBundleSource.YUDOK)
}

internal data class OfficialBundleCatalog(
    val offers: List<BundleOffer>,
    val unavailableSources: Set<OfficialBundleSource>
)

internal suspend fun refreshOfficialBundleCatalog(
    sources: Set<OfficialBundleSource>,
    today: LocalDate = LocalDate.now(ZoneId.of("Asia/Seoul")),
    fetchPage: suspend (OfficialBundleSource) -> String = ::fetchOfficialBundlePage
): OfficialBundleCatalog = coroutineScope {
    val results = sources.map { source ->
        async(Dispatchers.Default) {
            val checked = try {
                parseOfficialBundleSource(source, fetchPage(source), today)
            } catch (_: IOException) {
                null
            }
            source to checked
        }
    }.awaitAll()
    OfficialBundleCatalog(
        offers = results.flatMap { (source, checked) -> checked ?: source.fallbackOffers },
        unavailableSources = results.filter { (_, checked) -> checked == null }.mapTo(mutableSetOf()) { it.first }
    )
}

private suspend fun fetchOfficialBundlePage(source: OfficialBundleSource): String = withContext(Dispatchers.IO) {
    val root = URI(source.url)
    val allowedHosts = if (source.ktItemCode == null) setOf(root.host) else setOf("product.kt.com", "m.product.kt.com")
    val catalogPage = try {
        fetchOfficialHtml(root, allowedHosts)
    } catch (error: IOException) {
        if (source.referenceUrl == null) throw error
        ""
    }
    val itemCode = source.ktItemCode ?: return@withContext catalogPage
    // KT updates the linked document path when it publishes another version.
    val documentPath = Regex("/static/prodetail/$itemCode/mobile/m_htmlUploadType_[0-9]{14}\\.html")
        .findAll(catalogPage).map { it.value }.maxOrNull()
    if (documentPath != null) return@withContext fetchOfficialHtml(root.resolve(documentPath), allowedHosts)
    if (catalogPage.isNotEmpty() &&
        parseOfficialBundleSource(source, catalogPage, LocalDate.now(ZoneId.of("Asia/Seoul"))) != null
    ) return@withContext catalogPage

    fetchOfficialHtml(URI(requireNotNull(source.referenceUrl)), allowedHosts)
}

private fun fetchOfficialHtml(initial: URI, allowedHosts: Set<String>): String {
    var uri = initial
    repeat(4) {
        if (uri.scheme != "https" || uri.host !in allowedHosts || uri.userInfo != null || uri.port !in listOf(-1, 443)) {
            throw IOException("Unexpected official offer URL")
        }
        val response = Jsoup.connect(uri.toString())
            .timeout(6_000)
            .maxBodySize(1_500_000)
            .followRedirects(false)
            .ignoreHttpErrors(true)
            .execute()
        when (response.statusCode()) {
            200 -> return response.body()
            301, 302, 303, 307, 308 -> {
                val location = response.header("Location") ?: throw IOException("Missing redirect")
                uri = try {
                    uri.resolve(location)
                } catch (error: IllegalArgumentException) {
                    throw IOException("Invalid redirect", error)
                }
            }
            else -> throw IOException("Offer page returned " + response.statusCode())
        }
    }
    throw IOException("Too many official offer redirects")
}

private const val WON = """(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)"""
private val spaces = Regex("""[\s\p{Z}]+""")
private val yudokPrices = Regex(
    """더블\s*스트리밍\s*연간권을\s*구독하시면.{0,120}?월\s*($WON)\s*원에\s*넷플릭스\s*광고형\s*스탠다드.{0,120}?넷플릭스\s*스탠다드는\s*월\s*($WON)\s*원\s*,?\s*넷플릭스\s*프리미엄은\s*월\s*($WON)\s*원을\s*추가"""
)
private val ktBasePrice = Regex("""월\s*($WON)\s*원\s*부가세\s*포함""")
private val ktYoutubePrice = Regex(
    """Premium\s+Lite를\s*기본\s*제공하며\s*,?\s*추가\s*요금\s*($WON)\s*원으로\s*Premium으로\s*업그레이드""",
    RegexOption.IGNORE_CASE
)
private val ktNetflixPrices =
    Regex("""스탠다드\s*/\s*프리미엄으로\s*업그레이드\s*시\s*($WON)\s*원\s*/\s*($WON)\s*원\s*차액""")
private val millieMonthlyPrice =
    Regex("""밀리의\s*서재\s+정상가\s*($WON)\s*원\s+할인가\s*($WON)\s*원\s+(?:밀리의\s*서재\s*)?전자책\s*월\s*정기구독""")
private val sktOptionGroup = Regex(
    """Netflix\s*\+\s*추가\s*상품[’'”"]?\s*가입\s*시\s*혜택\s*적용.{0,250}?추가\s*OTT\s*1개를.{0,100}?이용\s*가능\s+(.{1,180}?)\s+중\s*택\s*1\s*가능"""
)
private val sktOfferDeadline = Regex(
    """([0-9]{4})년\s*([0-9]{1,2})월\s*([0-9]{1,2})일(?:\s*\([^)]+\))?\s*까지\s*가입하실\s*수\s*있습니다"""
)
private val sktKnownOptions = mapOf(
    CatalogService.YOUTUBE_PREMIUM to Regex("""유튜브\s*프리미엄(?!\s*라이트)"""),
    CatalogService.TVING to Regex("""티빙"""),
    CatalogService.MILLIE to Regex("""밀리의\s*서재""")
)

internal fun parseOfficialBundleSource(
    source: OfficialBundleSource,
    html: String,
    today: LocalDate
): List<BundleOffer>? {
    val document = Jsoup.parse(html)
    val text = Normalizer.normalize(document.body().text(), Normalizer.Form.NFKC).replace(spaces, " ")
    val result = when (source) {
        OfficialBundleSource.YUDOK -> readYudokOffer(text)?.let(::listOf)
        OfficialBundleSource.KT_CHOICE -> readKtChoiceOffer(text)?.let(::listOf)
        OfficialBundleSource.KT_MILLIE -> readKtMillieOffer(text)?.let(::listOf)
        OfficialBundleSource.SKT -> readSktOffers(text, today)
    }
    return result?.map { it.copy(officialCheckedOn = today) }
}

private fun Regex.uniquePriceValues(text: String): List<Long>? =
    findAll(text).map { match -> match.groupValues.drop(1).map { it.replace(",", "").toLongOrNull() } }
        .distinct().singleOrNull()?.map { it?.takeIf { value -> value in 0..400_000L } ?: return null }

private fun readYudokOffer(text: String): BundleOffer? {
    if (!text.contains(Regex("""12\s*개월\s*약정""")) || "할인반환금" !in text) return null
    val (base, standard, premium) = yudokPrices.uniquePriceValues(text) ?: return null
    if (base == 0L || premium < standard) return null
    return bundledBundleOffers.single { it.id == "uplus_double_streaming" }.copy(
        netflixTierPricesWon = mapOf(
            NetflixBundleTier.WITH_ADS to base,
            NetflixBundleTier.STANDARD to base + standard,
            NetflixBundleTier.PREMIUM to base + premium
        )
    )
}

private fun readKtChoiceOffer(text: String): BundleOffer? {
    if (!text.contains(Regex("""초이스\s*더블\s*유튜브\s*프리미엄\s*\+\s*넷플릭스""")) ||
        !text.contains(Regex("""넷플릭스\s*광고형\s*스탠다드"""))
    ) return null
    val base = ktBasePrice.uniquePriceValues(text)?.singleOrNull()?.takeIf { it >= 20_000L } ?: return null
    val youtube = ktYoutubePrice.uniquePriceValues(text)?.singleOrNull() ?: return null
    val (standard, premium) = ktNetflixPrices.uniquePriceValues(text) ?: return null
    if (premium < standard) return null
    return bundledBundleOffers.single { it.isKtChoiceDouble }.copy(
        ktPrices = KtBundlePrices(
            base, youtube, mapOf(
                NetflixBundleTier.WITH_ADS to 0L,
                NetflixBundleTier.STANDARD to standard,
                NetflixBundleTier.PREMIUM to premium
            )
        )
    )
}

private fun readKtMillieOffer(text: String): BundleOffer? {
    if (!text.contains(Regex("""KT\s*고객에게만\s*할인\s*혜택"""))) return null
    val (_, discount) = millieMonthlyPrice.uniquePriceValues(text) ?: return null
    if (discount == 0L) return null
    return BundleOffer(
        id = "kt_millie_monthly",
        provider = MobileCarrier.KT,
        title = "KT 밀리의서재 월 정기구독",
        services = setOf(CatalogService.MILLIE),
        conditions = "대상 KT 5G·LTE 개인 고객 혜택이에요. 밀리의서재가 포함된 요금제와 중복 가입할 수 없어요. " +
            "기존 구독의 결제 방식과 잔여 기간을 확인해 주세요.",
        sourceUrl = OfficialBundleSource.KT_MILLIE.url,
        standaloneMonthlyWon = discount
    )
}

private fun readSktOffers(text: String, today: LocalDate): List<BundleOffer>? {
    if (!text.contains(Regex("""베스트\s*Pro\s*\(\s*넷플릭스\s*\)""")) ||
        !text.contains(Regex("""넷플릭스\s*할인\s*혜택\s*안내표"""))
    ) return null
    val deadlineFields = sktOfferDeadline.findAll(text).map { it.groupValues.drop(1) }.distinct().singleOrNull()
        ?: return null
    val deadline = try {
        LocalDate.of(deadlineFields[0].toInt(), deadlineFields[1].toInt(), deadlineFields[2].toInt())
    } catch (_: DateTimeException) {
        return null
    }
    val options = sktOptionGroup.findAll(text).map { it.groupValues[1] }.distinct().singleOrNull() ?: return null
    if (today.isAfter(deadline)) return emptyList()
    return sktKnownOptions.filterValues { it.containsMatchIn(options) }.keys.map { service ->
        val existing = bundledBundleOffers.firstOrNull { it.provider == MobileCarrier.SKT && service in it.services }
        BundleOffer(
            id = existing?.id ?: "skt_netflix_" + service.id,
            provider = MobileCarrier.SKT,
            title = existing?.title ?: "T 우주 넷플릭스 + " + service.displayName,
            services = setOf(CatalogService.NETFLIX, service),
            conditions = "T 우주 Netflix + 추가 상품에서 " + service.displayName +
                "을 선택하는 조합이에요. 대상 요금제와 선택한 등급의 실제 청구액을 확인해 주세요. " +
                "공식 요금제 가입 안내는 " + deadline + "까지예요.",
            sourceUrl = OfficialBundleSource.SKT.url
        )
    }
}
