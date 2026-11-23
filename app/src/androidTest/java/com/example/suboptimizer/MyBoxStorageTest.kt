package com.example.suboptimizer

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MyBoxStorageTest {
    @Test
    fun acceptsOnlyNonnegativeWholeBytesAndARealQuota() {
        val response = """{"fileCounts":{"total":1},"usedBytes":0,"quotaBytes":32212254720}"""
        assertEquals(MyBoxQuota(0, 32_212_254_720), readMyBoxQuota(response.reader()))
        for (invalid in listOf(
            """{"usedBytes":"0","quotaBytes":100}""",
            """{"usedBytes":0.1,"quotaBytes":100}""",
            """{"usedBytes":-1,"quotaBytes":100}""",
            """{"usedBytes":0,"quotaBytes":0}""",
            """{"usedBytes":0}"""
        )) {
            assertThrows(MyBoxRequestException::class.java) { readMyBoxQuota(invalid.reader()) }
        }
    }

    @Test
    fun savesSuccessfulDatesAndPreservesManualReadingOnDisconnect() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("mybox-test", ".preferences_pb", context.cacheDir)
        val job = Job()
        val alias = "mybox_test_${UUID.randomUUID()}"
        try {
            val preferences = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
            val cipher = MyBoxTokenCipher(alias)
            var response = MyBoxQuota(250, 1000)
            var token = "mbx_pat_synthetic"
            var fail = false
            val day = LocalDate.of(2026, 11, 22)
            val zone = ZoneId.systemDefault()
            var now = day.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            val store = MyBoxStore(preferences, cipher, now = { now }) { supplied ->
                if (fail) throw IOException("synthetic request failure")
                assertEquals(token, supplied)
                response
            }
            val manual = MyBoxQuota(350, 700)
            store.saveManual(manual)
            store.connect(token)
            val saved = preferences.data.first()[stringPreferencesKey("encrypted_token")]
            assertNotEquals(token, saved)
            assertEquals(token, cipher.decrypt(requireNotNull(saved)))
            assertEquals(response, store.storage.first().automatic?.quota)

            // Older installs have a last result without a date-by-date history key.
            preferences.edit { it.remove(stringSetPreferencesKey("api_daily_history")) }
            assertEquals(mapOf(day to response), store.storage.first().officialHistory.mapValues { it.value.quota })
            response = MyBoxQuota(300, 1000)
            now = day.atTime(13, 0).atZone(zone).toInstant().toEpochMilli()
            store.refresh()
            assertEquals(mapOf(day to response), store.storage.first().officialHistory.mapValues { it.value.quota })

            val next = day.plusDays(1)
            now = next.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
            response = MyBoxQuota(400, 2000)
            fail = true
            assertTrue(runCatching { store.refresh() }.exceptionOrNull() is IOException)
            assertEquals(setOf(day), store.storage.first().officialHistory.keys)
            fail = false
            store.refresh()
            assertEquals(response, store.storage.first().automatic?.quota)
            assertEquals(setOf(day, next), store.storage.first().officialHistory.keys)

            token = "mbx_pat_other"
            store.connect(token)
            assertEquals(mapOf(next to response), store.storage.first().officialHistory.mapValues { it.value.quota })
            store.disconnect()
            val state = store.storage.first()
            assertFalse(state.connected)
            assertNull(state.automatic)
            assertTrue(state.officialHistory.isEmpty())
            assertEquals(manual, state.manual?.quota)
            assertNull(preferences.data.first()[stringPreferencesKey("encrypted_token")])
        } finally {
            job.cancelAndJoin()
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
            file.delete()
        }
        Unit
    }
}
