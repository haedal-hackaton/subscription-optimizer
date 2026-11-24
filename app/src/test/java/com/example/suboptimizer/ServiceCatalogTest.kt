package com.example.suboptimizer

import java.time.LocalDate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServiceCatalogTest {
    @Test
    fun youtubePremiumObservesMusicPlaybackSeparatelyFromItsForegroundApp() {
        val subscription = Subscription(
            "YouTube Premium", 14900, BillingCycle.MONTHLY, LocalDate.of(2026, 12, 1),
            appPackageName = "com.google.android.youtube", catalogServiceId = "youtube_premium"
        )
        val service = subscription.playbackObservationService()
        assertTrue(service in CatalogService.playbackServices)
        assertEquals("com.google.android.apps.youtube.music", service?.playbackApp?.packageName)
        assertEquals("com.google.android.youtube", subscription.weeklyUsageService()?.app?.packageName)
        assertEquals(service, subscription.copy(appPackageName = null).playbackObservationService())
    }

    @Test
    fun onlyEnablesMediaObservationForTheCorrectLinkedApp() {
        val millie = Subscription(
            "밀리의서재", 9900, BillingCycle.MONTHLY, LocalDate.of(2026, 12, 1),
            appPackageName = "kr.co.millie.millieshelf", catalogServiceId = CatalogService.MILLIE.id
        )
        assertEquals(CatalogService.MILLIE, millie.playbackObservationService())
        assertNull(millie.copy(appPackageName = null).playbackObservationService())
        assertNull(millie.copy(appPackageName = "com.spotify.music").playbackObservationService())
        assertNull(millie.copy(catalogServiceId = CatalogService.NETFLIX.id,
            appPackageName = "com.netflix.mediaclient").playbackObservationService())
    }

    @Test
    fun pickerOffersMillieAndMyBoxButPreservesLegacyMicrosoftId() {
        val choices = servicePickerRows.flatten().map { it.id }
        assertTrue("millie" in choices)
        assertTrue("naver_mybox" in choices)
        assertTrue("microsoft_365" !in choices)
        assertEquals("Microsoft 365", CatalogService.fromId("microsoft_365")?.displayName)
        assertEquals("millie", CatalogService.forPackage("kr.co.millie.millieshelf")?.id)
    }

    @Test
    fun containsExactlyTheOfficialServicesWithUniqueStableIds() {
        assertEquals(
            listOf("YouTube Premium", "Netflix", "TVING", "Spotify",
                "쿠팡 와우", "네이버플러스", "ChatGPT", "밀리의서재", "네이버 MYBOX+"),
            CatalogService.entries.filter { it.availableForRegistration }.map { it.displayName }
        )
        assertEquals(CatalogService.entries.size, CatalogService.entries.map { it.id }.toSet().size)
        for (service in CatalogService.entries) {
            assertEquals(service, CatalogService.fromId(service.id))
        }
        assertNull(CatalogService.fromId(null))
        assertNull(CatalogService.fromId("google_one"))
        assertNull(CatalogService.fromId("icloud_plus"))
    }

    @Test
    fun netflixGuideDescribesWeeklyForegroundUsage() {
        assertTrue(CatalogService.NETFLIX.usageGuide.contains("주별 전면 사용 추이"))
    }

    @Test
    fun mapsOnlySupportedForegroundAppsAndListsUnsupportedMetrics() {
        assertEquals(
            setOf("com.google.android.youtube", "com.netflix.mediaclient", "net.cj.cjhv.gs.tving",
                "com.spotify.music", "com.openai.chatgpt", "kr.co.millie.millieshelf"),
            CatalogService.entries.mapNotNull { it.app?.packageName }.toSet()
        )
        assertEquals(CatalogService.SPOTIFY, CatalogService.forPackage("com.spotify.music"))
        assertNull(CatalogService.forPackage("com.google.android.apps.subscriptions.red"))
        assertTrue(CatalogService.SPOTIFY.usageGuide.contains("재생 감지"))
        assertTrue(CatalogService.SPOTIFY.usageGuide.contains("공식 계정 연동"))
        assertTrue(CatalogService.COUPANG_WOW.usageGuide.contains("주문·적립"))
        assertTrue(CatalogService.NAVER_PLUS.usageGuide.contains("적립 알림"))
        assertTrue(CatalogService.NAVER_PLUS.usageGuide.contains("확정 멤버십 추가 적립 합계"))
        assertTrue(CatalogService.MICROSOFT_365.usageGuide.contains("저장공간·라이선스"))
    }
}
