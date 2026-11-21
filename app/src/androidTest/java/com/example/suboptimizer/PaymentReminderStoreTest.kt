package com.example.suboptimizer

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PaymentReminderStoreTest {
    private val today = LocalDate.of(2027, 1, 2)
    private val item = Subscription("Example", 1000, BillingCycle.MONTHLY, today)
    private lateinit var file: File
    private lateinit var dataStoreJob: Job
    private lateinit var store: SubscriptionStore

    @Before
    fun setUp() {
        val cacheDir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        file = File.createTempFile("payment-reminders", ".preferences_pb", cacheDir)
        openStore()
    }

    @After
    fun tearDown() = runBlocking {
        dataStoreJob.cancelAndJoin()
        file.delete()
        Unit
    }

    @Test
    fun parallelChecksPostOnceAndReopeningStoreDoesNotPostAgain() = runBlocking {
        store.add(item)
        val posted = mutableListOf<String>()
        val jobs = List(2) {
            async(Dispatchers.Default) {
                store.deliverDueReminders({ today }) { posted.add(it.key) }
            }
        }
        jobs.awaitAll()
        dataStoreJob.cancelAndJoin()
        openStore()
        store.deliverDueReminders({ today }) { posted.add(it.key) }

        assertEquals(1, posted.size)
    }

    @Test
    fun checkUsesSavedEditAndIgnoresDeletedSubscription() = runBlocking {
        val deleted = item.copy(id = "deleted")
        store.add(item.copy(nextPaymentDate = today.minusDays(1)))
        store.add(deleted)
        val edited = item.copy(serviceName = "Edited", nextPaymentDate = today.plusDays(3))
        store.update(edited)
        store.delete(deleted.id)

        val posted = mutableListOf<RegisteredPaymentReminder>()
        store.deliverDueReminders({ today }) { posted.add(it) }
        assertEquals(listOf(RegisteredPaymentReminder(edited, 3)), posted)
    }

    @Test
    fun rejectedPostCanBeRetriedOnSameDay() = runBlocking {
        store.add(item)
        var attempts = 0
        store.deliverDueReminders({ today }) {
            attempts++
            false
        }
        repeat(2) {
            store.deliverDueReminders({ today }) {
                attempts++
                true
            }
        }
        assertEquals(2, attempts)
    }

    @Test
    fun dateChangeBeforePostingSkipsAlertAndReleasesItsClaim() = runBlocking {
        store.add(item)
        val dates = listOf(today, today.plusDays(1)).iterator()
        var posted = 0
        store.deliverDueReminders({ dates.next() }) {
            posted++
            true
        }
        assertEquals(0, posted)

        store.deliverDueReminders({ today }) {
            posted++
            true
        }
        assertEquals(1, posted)
    }

    private fun openStore() {
        dataStoreJob = Job()
        store = SubscriptionStore(
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO + dataStoreJob),
                produceFile = { file }
            )
        )
    }
}
