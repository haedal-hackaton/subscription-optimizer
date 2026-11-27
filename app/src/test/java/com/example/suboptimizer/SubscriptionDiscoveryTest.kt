package com.example.suboptimizer

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SubscriptionDiscoveryTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun acceptsAnExplicitSuccessfulRenewalWithOneServiceAndWonAmount() {
        assertEquals(
            DetectedSubscriptionPayment(CatalogService.NETFLIX, 17000),
            parseSubscriptionPayment(
                "com.kbcard.cxh.appcard", "정기 결제 승인", "넷플릭스 １７，０００원", "넷플릭스 17,000원"
            )
        )
        assertEquals(
            DetectedSubscriptionPayment(CatalogService.YOUTUBE_PREMIUM, 14900),
            parseSubscriptionPayment(
                "com.android.vending", "구독 갱신", "YouTube Premium 14,900원 결제 완료", ""
            )
        )
    }

    @Test
    fun ignoresUnsupportedSendersAndNonFinalOrAmbiguousNotices() {
        assertNull(parseSubscriptionPayment("com.android.chrome", "정기결제 승인 Netflix 17,000원", "", ""))
        listOf(
            "카드 승인 넷플릭스 17,000원",
            "넷플릭스 정기결제 예정 17,000원",
            "넷플릭스 정기결제 승인 요청 17,000원",
            "넷플릭스 정기결제 승인 거절 17,000원",
            "넷플릭스 정기결제 17,000원 승인 거부",
            "넷플릭스 정기결제 승인 취소 17,000원",
            "넷플릭스 정기결제 완료 환불 17,000원",
            "넷플릭스 정기결제 완료 잔액 17,000원",
            "쿠팡 정기결제 승인 8,010원",
            "YouTube 정기결제 승인 14,900원",
            "ChatGPT 정기결제 승인 20,000원",
            "YouTube Premium Lite 정기결제 승인 8,500원",
            "Netflix Spotify 정기결제 승인 17,000원",
            "넷플릭스 정기결제 완료 17,000원 / 24,000원",
            "넷플릭스 정기결제 승인 17,00원",
            "넷플릭스 정기결제 승인 17,00원 / 17,000원",
            "넷플릭스 정기결제 승인",
            "넷플릭스 정기결제 승인 - 17,000원",
            "넷플릭스 정기결제 승인 0원",
            "Netflix downgrade after monthly payment approved 17,000원"
        ).forEach { notice ->
            assertNull(notice, parseSubscriptionPayment("com.kbcard.cxh.appcard", notice, "", ""))
        }
    }

    @Test
    fun filtersRegisteredCatalogAndManualSubscriptionsWithoutSubstringMatches() {
        val payment = DetectedSubscriptionPayment(CatalogService.YOUTUBE_PREMIUM, 14900)
        val detected = DetectedSubscriptionCharge(payment, observedAtMillis = 1000)
        val state = SubscriptionDiscoverySnapshot(enabledSince = 1000, charges = listOf(detected))
        fun subscription(name: String, catalog: CatalogService? = null) =
            Subscription(name, 1, BillingCycle.MONTHLY, LocalDate.of(2026, 11, 25), catalogServiceId = catalog?.id)

        assertTrue(state.available(listOf(subscription("youtubepremium"), subscription("YouTube")), 1001).isEmpty())
        assertTrue(state.available(listOf(subscription("다른 표시 이름", CatalogService.YOUTUBE_PREMIUM)), 1001).isEmpty())
        assertEquals(listOf(detected), state.available(listOf(subscription("YouTube Premium Lite")), 1001))
        assertTrue(state.available(emptyList(), 1000 + TimeUnit.DAYS.toMillis(30)).isEmpty())
    }

    @Test
    fun laterDefersOnlyThatReceiptWhileIgnoreStaysDismissed() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val file = folder.newFile("snooze.preferences_pb").apply { delete() }
            val store = SubscriptionDiscoveryStore(PreferenceDataStoreFactory.create(scope = scope) { file })
            val now = TimeUnit.DAYS.toMillis(40)
            val payment = DetectedSubscriptionPayment(CatalogService.NETFLIX, 17000)
            store.setEnabled(true, now)
            store.record(payment, now)
            val charge = store.snapshot.first().charges.single()

            store.snooze(charge, now)
            val tomorrow = now + TimeUnit.DAYS.toMillis(1)
            val deferred = store.snapshot.first()
            assertTrue(deferred.available(emptyList(), tomorrow - 1).isEmpty())
            assertEquals(tomorrow, deferred.reviewable(emptyList(), tomorrow - 1).single().snoozedUntilMillis)
            assertEquals(payment, store.snapshot.first().available(emptyList(), tomorrow).single().payment)

            store.dismiss(charge)
            val dismissed = store.snapshot.first()
            assertTrue(dismissed.available(emptyList(), tomorrow).isEmpty())
            assertTrue(dismissed.reviewable(emptyList(), tomorrow).single().dismissed)
            assertTrue(dismissed.reviewable(emptyList(), charge.expiresAtMillis).isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun persistsOnlyOptedInNewObservationsAndKeepsDismissedPaymentHidden() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val file = folder.newFile("discovery.preferences_pb").apply { delete() }
            val store = SubscriptionDiscoveryStore(PreferenceDataStoreFactory.create(scope = scope) { file })
            val start = TimeUnit.DAYS.toMillis(40)
            val payment = DetectedSubscriptionPayment(CatalogService.NETFLIX, 17000)
            store.record(payment, start)
            assertTrue(store.snapshot.first().charges.isEmpty())
            store.setEnabled(true, start)
            store.record(payment, start - 1)
            assertTrue(store.snapshot.first().charges.isEmpty())
            store.record(payment, start + 1)
            val charge = store.snapshot.first().charges.single()
            store.dismiss(charge)
            store.record(payment, start + 2)
            assertTrue(store.snapshot.first().available(emptyList(), start + 2).isEmpty())

            val nextPayment = start + TimeUnit.DAYS.toMillis(29)
            store.record(payment, nextPayment)
            store.dismiss(charge)
            assertEquals(nextPayment, store.snapshot.first().available(emptyList(), nextPayment).single().observedAtMillis)
            store.setEnabled(false, nextPayment)
            assertNull(store.snapshot.first().enabledSince)
            assertTrue(store.snapshot.first().charges.isEmpty())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun clearingHistoryKeepsOptInAndIgnoresOldNotifications() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val file = folder.newFile("clear-discovery.preferences_pb").apply { delete() }
            val store = SubscriptionDiscoveryStore(PreferenceDataStoreFactory.create(scope = scope) { file })
            val payment = DetectedSubscriptionPayment(CatalogService.NETFLIX, 17000)
            store.setEnabled(true, 1000)
            store.record(payment, 1001)
            store.dismiss(store.snapshot.first().charges.single())

            store.clearHistory(2000)
            store.record(payment, 1001)
            assertEquals(2000L, store.snapshot.first().enabledSince)
            assertTrue(store.snapshot.first().charges.isEmpty())

            store.record(payment, 2001)
            assertEquals(payment, store.snapshot.first().available(emptyList(), 2001).single().payment)

            store.setEnabled(false)
            store.clearHistory(3000)
            assertNull(store.snapshot.first().enabledSince)
        } finally {
            scope.cancel()
        }
    }
}
