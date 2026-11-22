package com.example.suboptimizer

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException

class CoupangNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store by lazy { CoupangOrderStore(applicationContext) }
    private val spotifyPlayback by lazy { SpotifyPlaybackMonitor(this, scope) }
    private var generation = 0
    private var initialization: Job? = null

    override fun onListenerConnected() {
        isBound = true
        initializeObservation()
        spotifyPlayback.start()
    }

    private fun initializeObservation() {
        val connectedGeneration = ++generation
        connection.value = false
        val now = System.currentTimeMillis()
        initialization = scope.launch {
            try {
                // A process restart or rebind cannot establish continuous observation.
                store.listenerChanged(now)
                if (connectedGeneration == generation) connection.value = true
            } catch (_: IOException) {
                connection.value = false
            }
        }
    }

    override fun onListenerDisconnected() {
        ++generation
        isBound = false
        connection.value = false
        spotifyPlayback.stop()
        scope.launch {
            try {
                store.listenerChanged(null)
            } catch (_: IOException) {
                // The in-process connection gate is already closed.
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != COUPANG_SHOPPING_PACKAGE || !isBound) return
        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (!connection.value && initialization?.isCompleted != false) initializeObservation()
        val receivedGeneration = generation
        val sessionInitialization = initialization
        scope.launch {
            try {
                sessionInitialization?.join()
                if (!connection.value || generation != receivedGeneration) return@launch
                val state = store.snapshot.first()
                val since = state.startedAtMillis ?: return@launch
                if (!state.enabled || since > sbn.postTime || generation != receivedGeneration) return@launch
                val extras = sbn.notification.extras ?: return@launch
                val notice = parseCoupangOrderNotice(
                    extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                    extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
                    extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
                ) ?: return@launch
                store.record(notice, sbn.postTime)
            } catch (_: IOException) {
                connection.value = false
            }
        }
    }

    override fun onDestroy() {
        isBound = false
        connection.value = false
        spotifyPlayback.stop()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private val connection = MutableStateFlow(false)
        internal val connected = connection.asStateFlow()
        internal var isBound = false
            private set
    }
}

internal fun hasNotificationListenerAccess(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        val component = ComponentName(context, CoupangNotificationListener::class.java)
        return context.getSystemService(NotificationManager::class.java)
            ?.isNotificationListenerAccessGranted(component) == true
    }
    return NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
}
