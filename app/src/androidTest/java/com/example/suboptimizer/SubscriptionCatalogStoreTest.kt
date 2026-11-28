package com.example.suboptimizer

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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
class SubscriptionCatalogStoreTest {
    @Test
    fun insightThresholdTracksActualSavedChangesIndependentlyPerSubscription() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("subscription-insight", ".preferences_pb", context.cacheDir)
        val job = Job()
        try {
            val dataStore = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
            val store = SubscriptionStore(dataStore)
            val today = LocalDate.now()
            val netflix = Subscription("Netflix", 17000, BillingCycle.MONTHLY, today.plusDays(6))
            val spotify = Subscription("Spotify", 11900, BillingCycle.MONTHLY, today.plusDays(8))
            store.add(netflix)
            store.add(spotify)
            store.recordUsageInsightShown(netflix, today)
            store.recordUsageInsightShown(spotify, today)

            store.update(netflix.copy(nextPaymentDate = today.plusDays(12)))
            store.update(spotify.copy(amountWon = 9900))
            store.update(spotify)
            store.advanceUsageInsights(today.plusDays(30))
            val learning = store.usageInsightLearning.first()
            assertEquals(35, learning.getValue(netflix.id).thresholdPercent)
            assertEquals(30, learning.getValue(spotify.id).thresholdPercent)

            store.delete(netflix.id)
            store.recordUsageInsightShown(netflix, today.plusDays(30))
            assertEquals(setOf(spotify.id), store.usageInsightLearning.first().keys)
        } finally {
            job.cancelAndJoin()
            file.delete()
        }
        Unit
    }

    @Test
    fun discoveredRegistrationRejectsAnExistingManualEntry() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("subscription-discovery", ".preferences_pb", context.cacheDir)
        val job = Job()
        try {
            val dataStore = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
            val store = SubscriptionStore(dataStore)
            val manual = Subscription("넷플릭스", 17000, BillingCycle.MONTHLY, LocalDate.of(2027, 1, 1))
            store.add(manual)
            val discovered = manual.copy(id = "discovered", serviceName = "Netflix", catalogServiceId = CatalogService.NETFLIX.id)
            assertTrue(runCatching { store.add(discovered, onlyIfUnregistered = CatalogService.NETFLIX) }.isFailure)
            assertEquals(listOf(manual), store.subscriptions.first())
            store.add(discovered)
            assertEquals(listOf(manual, discovered), store.subscriptions.first())
        } finally {
            job.cancelAndJoin()
            file.delete()
        }
        Unit
    }

    @Test
    fun preservesLegacyCustomEntriesAndRestoresSelectedCatalogId() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("subscription-catalog", ".preferences_pb", context.cacheDir)
        val job = Job()
        val reopenedJob = Job()
        fun openStore(scopeJob: Job) = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + scopeJob),
            produceFile = { file }
        )
        try {
            val dataStore = openStore(job)
            val legacyKey = stringPreferencesKey("subscriptions_json")
            dataStore.edit {
                it[legacyKey] = """
                    {"version":1,"items":[
                      {"id":"legacy-1","serviceName":"iCloud+","amountWon":"3300","billingCycle":"MONTHLY","nextPaymentDate":"2027-01-01"},
                      {"id":"legacy-2","serviceName":"Google One","amountWon":"23900","billingCycle":"YEARLY","nextPaymentDate":"2027-02-01","appPackageName":"com.example.legacy"},
                      {"id":"legacy-3","serviceName":"YouTube Premium","amountWon":"14900","billingCycle":"MONTHLY","nextPaymentDate":"2027-03-01","appPackageName":"com.google.android.youtube"}
                    ]}
                """.trimIndent()
            }
            val store = SubscriptionStore(dataStore)
            val legacy = listOf(
                Subscription("iCloud+", 3300, BillingCycle.MONTHLY, LocalDate.of(2027, 1, 1), id = "legacy-1"),
                Subscription(
                    "Google One", 23900, BillingCycle.YEARLY, LocalDate.of(2027, 2, 1),
                    id = "legacy-2", appPackageName = "com.example.legacy"
                ),
                Subscription(
                    "YouTube Premium", 14900, BillingCycle.MONTHLY, LocalDate.of(2027, 3, 1),
                    id = "legacy-3", appPackageName = "com.google.android.youtube"
                )
            )
            assertEquals(legacy, store.subscriptions.first())

            val selected = legacy.last().copy(catalogServiceId = CatalogService.YOUTUBE_PREMIUM.id)
            store.update(selected)
            job.cancelAndJoin()
            val reopened = SubscriptionStore(openStore(reopenedJob))
            assertEquals(legacy.dropLast(1) + selected, reopened.subscriptions.first())
        } finally {
            job.cancelAndJoin()
            reopenedJob.cancelAndJoin()
            file.delete()
        }
        Unit
    }
}
