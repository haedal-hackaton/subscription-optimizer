package com.example.suboptimizer

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CoupangOrderStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val now = Instant.parse("2026-11-22T01:02:03Z").toEpochMilli()
    private val notice = CoupangOrderNotice("digest", CoupangOrderStatus.PAID)

    @Test
    fun onlyRecordsAfterOptInAndAnEstablishedConnection() = runBlocking {
        val job = Job()
        try {
            val store = open(job)
            store.listenerChanged(now)
            store.record(notice, now + 1)
            assertTrue(store.snapshot.first().orders.isEmpty())
            store.setEnabled(true, null)
            store.record(notice, now + 1)
            assertTrue(store.snapshot.first().orders.isEmpty())
            store.listenerChanged(now + 10)
            store.record(notice, now + 1)
            assertTrue(store.snapshot.first().orders.isEmpty())
            store.record(notice, now + 11)
            store.record(notice, now + 12)
            assertEquals(listOf(CoupangObservedOrder("digest", now + 11, CoupangOrderStatus.PAID)), store.snapshot.first().orders)
            store.listenerChanged(null)
            store.record(notice.copy(orderKey = "unseen"), now + 13)
            assertEquals(1, store.snapshot.first().orders.size)
            assertNull(store.snapshot.first().startedAtMillis)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun keepsPersistedCancellationAndResetsObservationOnRebindOrClear() = runBlocking {
        val firstJob = Job()
        val secondJob = Job()
        try {
            val store = open(firstJob)
            store.setEnabled(true, now)
            store.record(notice, now + 1)
            store.record(notice.copy(status = CoupangOrderStatus.CANCELLED), now + 2)
            firstJob.cancelAndJoin()

            val reopened = open(secondJob)
            reopened.listenerChanged(now + 3)
            reopened.record(notice, now + 4)
            assertEquals(now + 3, reopened.snapshot.first().startedAtMillis)
            assertEquals(CoupangOrderStatus.CANCELLED, reopened.snapshot.first().orders.single().status)
            reopened.clearHistory(now + 5)
            val cleared = reopened.snapshot.first()
            assertTrue(cleared.enabled)
            assertTrue(cleared.orders.isEmpty())
            assertEquals(now + 5, cleared.startedAtMillis)
        } finally {
            firstJob.cancelAndJoin()
            secondJob.cancelAndJoin()
        }
    }

    @Test
    fun optInAndBindingInitializeObservationInEitherOrder() = runBlocking {
        val job = Job()
        try {
            val store = open(job)
            store.listenerChanged(now)
            store.setEnabled(true, now + 1)
            assertEquals(now + 1, store.snapshot.first().startedAtMillis)

            store.setEnabled(false, null)
            store.setEnabled(true, null)
            store.listenerChanged(now + 2)
            assertEquals(now + 2, store.snapshot.first().startedAtMillis)
        } finally {
            job.cancelAndJoin()
        }
    }

    private fun open(job: Job) = CoupangOrderStore(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            folder.root.resolve("orders.preferences_pb")
        }
    )
}
