package com.example.suboptimizer

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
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

class NaverRewardStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun onlyCountsNewOptedInCreditsWithDistinctReferences() = runBlocking {
        val job = Job()
        try {
            val store = open(job)
            store.record(NaverRewardNotice(300, "first"), 8)
            assertTrue(store.snapshot.first().credited.isEmpty())

            store.setEnabled(true, 10)
            store.record(NaverRewardNotice(300, "first"), 9)
            store.record(NaverRewardNotice(500, "second"), 11)
            store.record(NaverRewardNotice(500, "second"), 12)
            store.record(NaverRewardNotice(500, "third"), 13)
            store.record(NaverRewardNotice(50, null), 14)
            store.record(NaverRewardNotice(80, null), 12)

            assertEquals(setOf("second", "third"), store.snapshot.first().credited.map { it.referenceKey }.toSet())
            assertEquals(NaverRewardEvent(14, 50), store.snapshot.first().latestWithoutReference)
            store.setEnabled(false)
            store.record(NaverRewardNotice(200, "fourth"), 16)
            assertEquals(2, store.snapshot.first().credited.size)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun clearRemovesBothTypesAndRejectsNotificationsFromBeforeClear() = runBlocking {
        val job = Job()
        try {
            val store = open(job)
            store.setEnabled(true, 10)
            store.record(NaverRewardNotice(100, "reference"), 12)
            store.record(NaverRewardNotice(200, null), 13)
            store.clearHistory(15)
            store.record(NaverRewardNotice(100, "reference"), 12)
            val cleared = store.snapshot.first()
            assertEquals(15L, cleared.enabledSince)
            assertTrue(cleared.credited.isEmpty())
            assertNull(cleared.latestWithoutReference)
            store.record(NaverRewardNotice(100, "new"), 16)
            assertEquals("new", store.snapshot.first().credited.single().referenceKey)
        } finally {
            job.cancelAndJoin()
        }
    }

    private fun open(job: Job) = NaverRewardStore(
        PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) {
            folder.root.resolve("naver_rewards.preferences_pb")
        }
    )
}
