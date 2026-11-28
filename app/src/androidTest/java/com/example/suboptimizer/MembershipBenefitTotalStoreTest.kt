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
class MembershipBenefitTotalStoreTest {
    @Test
    fun savesEachPeriodPerSubscriptionAndKeepsExistingWowDiscounts() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("membership-totals", ".preferences_pb", context.cacheDir)
        val firstJob = Job()
        val reopenJob = Job()
        fun open(job: Job) = SubscriptionStore(
            PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
        )

        try {
            val start = LocalDate.of(2026, 11, 23)
            val end = LocalDate.of(2026, 12, 22)
            val total = MembershipBenefitTotal(start, end, 0)
            val naver = Subscription("네이버플러스", 4900, BillingCycle.YEARLY, end, catalogServiceId = CatalogService.NAVER_PLUS.id)
            val wow = Subscription("쿠팡 와우", 7890, BillingCycle.MONTHLY, end, catalogServiceId = CatalogService.COUPANG_WOW.id)
            val other = Subscription("직접 등록", 7890, BillingCycle.MONTHLY, end)
            val discount = WowBenefit(start, 400)
            val store = open(firstJob)
            store.add(naver)
            store.add(wow)
            store.add(other)
            store.saveWowBenefit(wow.id, discount, isEdit = false)
            store.saveMembershipBenefitTotal(naver.id, total)
            store.saveMembershipBenefitTotal(naver.id, total.copy(amount = 300))
            store.saveMembershipBenefitTotal(wow.id, total)
            val unrelated = runCatching { store.saveMembershipBenefitTotal(other.id, total) }
            assertTrue(unrelated.exceptionOrNull() is IllegalArgumentException)
            firstJob.cancelAndJoin()

            val reopened = open(reopenJob)
            assertEquals(listOf(total.copy(amount = 300)), reopened.membershipBenefitTotals(naver.id).first())
            assertEquals(listOf(total), reopened.membershipBenefitTotals(wow.id).first())
            reopened.deleteMembershipBenefitTotal(wow.id, total)
            assertTrue(reopened.membershipBenefitTotals(wow.id).first().isEmpty())
            assertEquals(listOf(discount), reopened.wowBenefits(wow.id).first())
            reopened.delete(naver.id)
            assertTrue(reopened.membershipBenefitTotals(naver.id).first().isEmpty())
        } finally {
            firstJob.cancelAndJoin()
            reopenJob.cancelAndJoin()
            file.delete()
        }
        Unit
    }
}
