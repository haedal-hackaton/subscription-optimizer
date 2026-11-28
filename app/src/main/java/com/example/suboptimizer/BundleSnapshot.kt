package com.example.suboptimizer

import android.content.Context
import com.example.suboptimizer.recommendation.TelecomRecommendationEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Adapts the existing catalog and matcher to the bundled HTML view. */
internal class BundleSnapshot(context: Context) {
    private val plans = MobilePlanStore(context)
    private val subscriptions = SubscriptionStore(context)
    private val usage = DeviceUsageReader(context)
    private var cachedCarrier: MobileCarrier? = null
    private var cachedCatalog: OfficialBundleCatalog? = null
    private var sourceUrls: Map<String, String> = emptyMap()

    fun source(id: String): String? = sourceUrls[id]

    suspend fun read(refresh: Boolean): JSONObject {
        sourceUrls = emptyMap()
        val plan = plans.plan.first()
        val registered = subscriptions.subscriptions.first()
        val name = plan.planName ?: plan.ktComparisonPlan?.label
        val result = JSONObject()
            .put("carrier", plan.carrier.takeUnless { it == MobileCarrier.UNSPECIFIED }?.label)
            .put("plan", name)
            .put("subscriptions", JSONArray(registered.map { it.serviceName }))
            .put("monthlyTotal", subscriptionCosts(registered).monthlyAverageWon.toDouble())
        if (plan.carrier == MobileCarrier.UNSPECIFIED || name.isNullOrBlank()) {
            return result.put("state", "missing")
        }
        val planMatches = TelecomRecommendationEngine.recommend(
            subscribedServices = registered.map { row ->
                row.catalogServiceId?.let { CatalogService.fromId(it)?.displayName } ?: row.serviceName
            },
            consumptionType = null,
            currentCarrier = plan.carrier.label,
            currentPlanName = name
        ).filter { it.isCurrentCarrier }
        val sources = bundleSourcesFor(plan.carrier)
        val catalog = cachedCatalog?.takeIf { !refresh && cachedCarrier == plan.carrier }
            ?: refreshOfficialBundleCatalog(sources).also {
                cachedCarrier = plan.carrier
                cachedCatalog = it
            }
        val candidates = planMatches.mapNotNull { match ->
            val benefit = match.benefit
            val liveSource = sources.find { it.url == benefit.sourceUrl }
            val liveOffers = catalog.offers.filter { it.sourceUrl == benefit.sourceUrl && it.officialCheckedOn != null }
            if (liveSource != null && liveSource !in catalog.unavailableSources && liveOffers.isEmpty()) {
                return@mapNotNull null
            }
            val services = if (liveOffers.isEmpty()) match.matchedServices else {
                val confirmed = liveOffers.flatMap { it.services }.map { it.displayName }.toSet()
                match.matchedServices.filter { it in confirmed }
            }
            if (services.isEmpty()) return@mapNotNull null
            JSONObject().put("id", benefit.benefitId).put("title", benefit.title)
                .put("services", JSONArray(services))
                .put("plans", JSONArray(benefit.eligiblePlans)).put("current", match.matchesEligiblePlanName)
                .put("description", benefit.description).put("terms", JSONArray(benefit.conditions))
                .put("checked", benefit.verifiedAt)
                .put("liveDate", liveOffers.firstOrNull()?.officialCheckedOn?.toString())
        }
        result.put("candidates", JSONArray(candidates))
        val observed = withContext(Dispatchers.IO) { usage.read() } as? UsageQueryState.Available
        val matches = bundleRecommendations(registered, plan.carrier, observed?.snapshot, catalog.offers)
            .take(3)
        sourceUrls = planMatches.associate { it.benefit.benefitId to it.benefit.sourceUrl } + matches.associate { it.offer.id to it.offer.sourceUrl }
        val rows = matches.map { match ->
            val offer = match.offer
            JSONObject().apply {
                put("id", offer.id)
                put("title", offer.title)
                put("carrier", offer.provider.label)
                put("across", offer.availableAcrossCarriers)
                put("services", JSONArray(offer.services.map { it.displayName }))
                put("conditions", offer.conditions)
                put("days", JSONObject().apply {
                    match.observedDays.forEach { (service, days) -> put(service.displayName, days) }
                })
                put("registeredMonthly", match.separateMonthlyWon?.toDouble())
                put("checked", offer.officialCheckedOn?.toString())
                put("source", offer.sourceUrl)
                put("baseline", BUNDLE_CATALOG_CHECKED_ON)
                if (offer.officialCheckedOn != null) {
                    put("monthly", offer.standaloneMonthlyWon)
                    put("tiers", JSONArray(offer.netflixTierPricesWon.map { (tier, price) ->
                        JSONObject().put("label", tier.label).put("won", price)
                    }))
                    put("comparison", JSONArray(NetflixBundleTier.entries.mapNotNull { tier ->
                        match.monthlyComparison(tier, youtubeIndividual = true, plan = plan)?.let { cost ->
                            JSONObject().put("tier", tier.label).put("difference", cost.differenceWon.toDouble())
                        }
                    }))
                    offer.ktPrices?.let { prices ->
                        put("ktBase", prices.baseMonthlyWon)
                        put("youtubeUpgrade", prices.youtubeUpgradeWon)
                        put("netflixUpgrades", JSONArray(prices.netflixUpgradesWon.map { (tier, price) ->
                            JSONObject().put("label", tier.label).put("won", price)
                        }))
                    }
                }
            }
        }
        return result.put("state", "ready")
            .put("canRefresh", sources.isNotEmpty())
            .put("partial", catalog.unavailableSources.isNotEmpty())
            .put("offers", JSONArray(rows))
    }
}
