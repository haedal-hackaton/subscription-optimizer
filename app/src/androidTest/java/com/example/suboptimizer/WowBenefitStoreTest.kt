package com.example.suboptimizer

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WowBenefitStoreTest {
    @Test
    fun recordsSurviveReopeningAndStayIsolatedBySubscription() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("wow-benefits", ".preferences_pb", context.cacheDir)
        val initialJob = Job()
        val reopenedJob = Job()
        fun open(job: Job) = SubscriptionStore(
            PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
        )

        try {
            val subscription = Subscription(
                "쿠팡 와우", 7890, BillingCycle.MONTHLY, LocalDate.of(2026, 12, 1),
                catalogServiceId = CatalogService.COUPANG_WOW.id
            )
            val other = subscription.copy(id = "other-subscription")
            val unrelated = subscription.copy(id = "other-service", catalogServiceId = CatalogService.NETFLIX.id)
            val benefit = WowBenefit(LocalDate.of(2026, 11, 22), 5000)

            val store = open(initialJob)
            store.add(subscription)
            store.add(other)
            store.add(unrelated)
            val rejected = runCatching { store.saveWowBenefit(unrelated.id, benefit, isEdit = false) }
            assertTrue(rejected.exceptionOrNull() is IllegalArgumentException)
            store.saveWowBenefit(subscription.id, benefit, isEdit = false)
            store.saveWowBenefit(other.id, benefit, isEdit = false)
            val updated = benefit.copy(amountWon = 4200)
            store.saveWowBenefit(subscription.id, updated, isEdit = true)
            val changeService = runCatching {
                store.update(subscription.copy(catalogServiceId = CatalogService.NETFLIX.id))
            }
            assertTrue(changeService.exceptionOrNull() is IllegalArgumentException)
            store.update(subscription.copy(amountWon = 8000))
            initialJob.cancelAndJoin()

            val reopened = open(reopenedJob)
            assertEquals(listOf(updated), reopened.wowBenefits(subscription.id).first())
            assertEquals(listOf(benefit), reopened.wowBenefits(other.id).first())
            assertTrue(reopened.wowBenefits(unrelated.id).first().isEmpty())
            reopened.deleteWowBenefit(subscription.id, updated.id)
            assertTrue(reopened.wowBenefits(subscription.id).first().isEmpty())

            reopened.delete(other.id)
            assertTrue(reopened.wowBenefits(other.id).first().isEmpty())
        } finally {
            initialJob.cancelAndJoin()
            reopenedJob.cancelAndJoin()
            file.delete()
        }
        Unit
    }
}
