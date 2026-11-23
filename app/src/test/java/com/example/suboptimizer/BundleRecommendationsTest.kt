package com.example.suboptimizer

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BundleRecommendationsTest {
    private val netflix = CatalogService.NETFLIX
    private val youtube = CatalogService.YOUTUBE_PREMIUM
    private val tving = CatalogService.TVING
    private val separateSubscriptions = listOf(subscription(netflix, 13_500L), subscription(youtube, 14_900L))

    @Test
    fun requiresTheWholeBundleAndLimitsCarrierOffersToTheRegisteredCarrier() {
        assertTrue(bundleRecommendations(separateSubscriptions.take(1), MobileCarrier.SKT, null).isEmpty())

        val expectedProviders = mapOf(
            MobileCarrier.SKT to listOf(MobileCarrier.SKT, MobileCarrier.LGU),
            MobileCarrier.KT to listOf(MobileCarrier.KT, MobileCarrier.LGU),
            MobileCarrier.LGU to listOf(MobileCarrier.LGU),
            MobileCarrier.MVNO to listOf(MobileCarrier.LGU),
            MobileCarrier.UNSPECIFIED to listOf(MobileCarrier.LGU)
        )
        for ((carrier, providers) in expectedProviders) {
            val matches = bundleRecommendations(separateSubscriptions, carrier, null)
            assertEquals(providers, matches.map { it.offer.provider })
            assertTrue(matches.all { it.offer.services == setOf(netflix, youtube) && it.observedDays.isEmpty() })
        }
    }

    @Test
    fun usesObservedUsageDaysToRankCompleteCombinationsWithoutCountingUnlinkedApps() {
        val records = separateSubscriptions + subscription(tving, 9_500L)
        val window = UsageWindow(Instant.parse("2026-11-23T10:00:00Z"), ZoneOffset.UTC)
        val snapshot = UsageSnapshot(
            window,
            mapOf(
                requireNotNull(netflix.app).packageName to List(7) { 120_000L },
                requireNotNull(youtube.app).packageName to List(7) { if (it == 6) 3_600_000L else 0L },
                requireNotNull(tving.app).packageName to List(7) { if (it < 4) 60_000L else 0L }
            ),
            emptyList()
        )

        val ranked = bundleRecommendations(records, MobileCarrier.SKT, snapshot)
        assertEquals(setOf(netflix, tving), ranked.first().offer.services)
        assertEquals(mapOf(netflix to 7, tving to 4), ranked.first().observedDays)

        val tvingNotLinked = records.dropLast(1) + records.last().copy(appPackageName = null)
        val rankedAgain = bundleRecommendations(tvingNotLinked, MobileCarrier.SKT, snapshot)
        assertEquals(setOf(netflix, youtube), rankedAgain.first().offer.services)
        assertEquals(mapOf(netflix to 7), rankedAgain.single { tving in it.offer.services }.observedDays)
    }

    @Test
    fun comparesTheMatchingNetflixTierOnlyAfterSeparateIndividualBillingIsConfirmed() {
        val matches = bundleRecommendations(separateSubscriptions, MobileCarrier.KT, null)
        val yudok = matches.single { it.offer.availableAcrossCarriers }
        val kt = matches.single { it.offer.provider == MobileCarrier.KT }

        assertEquals(BigDecimal.valueOf(28_400L), yudok.separateMonthlyWon)
        assertNull(yudok.monthlyComparison(null, youtubeIndividual = true))
        assertNull(yudok.monthlyComparison(NetflixBundleTier.STANDARD, youtubeIndividual = false))
        assertNull(kt.monthlyComparison(NetflixBundleTier.STANDARD, youtubeIndividual = true))
        assertEquals(
            BundleMonthlyComparison(24_400L, BigDecimal.valueOf(4_000L)),
            yudok.monthlyComparison(NetflixBundleTier.STANDARD, youtubeIndividual = true)
        )
        assertEquals(
            BundleMonthlyComparison(26_900L, BigDecimal.valueOf(1_500L)),
            yudok.monthlyComparison(NetflixBundleTier.PREMIUM, youtubeIndividual = true)
        )
    }

    @Test
    fun includesKtsPremiumUpgradeAndFamilyDiscountChangeInTheSameComparison() {
        val offer = bundleRecommendations(separateSubscriptions, MobileCarrier.KT, null).first()
        val settings = MobilePlan(
            carrier = MobileCarrier.KT,
            familyDiscount = FamilyDiscountSelection(
                FamilyBundle.KT_TOTAL, option = FamilyDiscountOption.KT_BASIC, ktTotal = KtFamilyTotal.FROM_141_900
            ),
            ktComparisonPlan = KtComparisonPlan.BASIC_110
        )
        val result = offer.monthlyComparison(NetflixBundleTier.STANDARD, youtubeIndividual = true, settings)
        assertEquals(10_950L, result?.bundleMonthlyWon)
        assertEquals(BigDecimal.valueOf(-28_050L), result?.differenceWon)
        assertEquals(KtPlanCostChange(51_000, 5_500), result?.ktPlanCostChange)
        assertNull(offer.monthlyComparison(NetflixBundleTier.STANDARD, youtubeIndividual = false, settings))
    }

    @Test
    fun keepingTheExistingMobilePlanDoesNotCountItsFamilyDiscountAsNewSavings() {
        val settings = MobilePlan(
            carrier = MobileCarrier.KT,
            familyDiscount = FamilyDiscountSelection(
                FamilyBundle.KT_TOTAL, option = FamilyDiscountOption.KT_BASIC, ktTotal = KtFamilyTotal.FROM_141_900
            ),
            ktComparisonPlan = KtComparisonPlan.CHOICE_DOUBLE
        )
        val matches = bundleRecommendations(separateSubscriptions, MobileCarrier.KT, null)
        val kt = matches.first().monthlyComparison(NetflixBundleTier.STANDARD, youtubeIndividual = true, settings)
        val yudok = matches.last().monthlyComparison(NetflixBundleTier.STANDARD, youtubeIndividual = true, settings)
        assertEquals(BigDecimal.valueOf(17_450L), kt?.differenceWon)
        assertEquals(BigDecimal.valueOf(4_000L), yudok?.differenceWon)
    }

    @Test
    fun usesAnnualizedRegisteredCostsAndWithholdsComparisonForAmbiguousDuplicateRecords() {
        val legacyAnnual = subscription(netflix, 60_000L).copy(
            serviceName = "넷플릭스", catalogServiceId = null, billingCycle = BillingCycle.YEARLY
        )
        val records = listOf(legacyAnnual, subscription(youtube, 12_000L))
        val offer = bundleRecommendations(records, MobileCarrier.LGU, null).single()
        assertEquals(
            BundleMonthlyComparison(18_900L, BigDecimal.valueOf(-1_900L)),
            offer.monthlyComparison(NetflixBundleTier.WITH_ADS, youtubeIndividual = true)
        )

        val duplicate = legacyAnnual.copy(id = "other-netflix")
        val ambiguous = bundleRecommendations(records + duplicate, MobileCarrier.LGU, null).single()
        assertNull(ambiguous.separateMonthlyWon)
        assertNull(ambiguous.monthlyComparison(NetflixBundleTier.WITH_ADS, youtubeIndividual = true))
    }

    private fun subscription(service: CatalogService, amount: Long) = Subscription(
        service.displayName, amount, BillingCycle.MONTHLY, LocalDate.of(2026, 12, 1),
        appPackageName = service.app?.packageName, catalogServiceId = service.id
    )
}
