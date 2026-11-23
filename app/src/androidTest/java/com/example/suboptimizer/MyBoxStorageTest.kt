package com.example.suboptimizer

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.KeyStore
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
    fun encryptsTokenAndPreservesManualReadingOnDisconnect() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("mybox-test", ".preferences_pb", context.cacheDir)
        val job = Job()
        val alias = "mybox_test_${UUID.randomUUID()}"
        try {
            val preferences = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
            val cipher = MyBoxTokenCipher(alias)
            var response = MyBoxQuota(250, 1000)
            val token = "mbx_pat_synthetic"
            val store = MyBoxStore(preferences, cipher) { supplied ->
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

            response = MyBoxQuota(300, 1000)
            store.refresh()
            assertEquals(response, store.storage.first().automatic?.quota)
            store.disconnect()
            val state = store.storage.first()
            assertFalse(state.connected)
            assertNull(state.automatic)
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
