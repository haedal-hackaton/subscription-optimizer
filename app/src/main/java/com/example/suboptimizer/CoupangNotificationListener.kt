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
    private val playbackMonitors by lazy {
        CatalogService.playbackServices.map { PlaybackMonitor(this, scope, it) }
    }
    private val naverRewards by lazy { NaverRewardStore(applicationContext) }
    private val subscriptionDiscovery by lazy { SubscriptionDiscoveryStore(applicationContext) }
    private val subscriptions by lazy { SubscriptionStore(applicationContext) }
    private var generation = 0
    private var initialization: Job? = null
    private var listenerConnectedAt: Long? = null

    override fun onListenerConnected() {
        listenerConnection.value = true
        listenerConnectedAt = System.currentTimeMillis()
        initializeObservation()
        playbackMonitors.forEach(PlaybackMonitor::start)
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
        listenerConnection.value = false
        listenerConnectedAt = null
        connection.value = false
        playbackMonitors.forEach(PlaybackMonitor::stop)
        scope.launch {
            try {
                store.listenerChanged(null)
            } catch (_: IOException) {
                // The in-process connection gate is already closed.
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!isBound) return
        if (sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        when (sbn.packageName) {
            COUPANG_SHOPPING_PACKAGE -> observeCoupang(sbn)
            in NAVER_REWARD_PACKAGES -> observeNaver(sbn)
            in subscriptionPaymentSources -> observeSubscriptionPayment(sbn)
        }
    }

    private fun observeCoupang(sbn: StatusBarNotification) {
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

    private fun observeNaver(sbn: StatusBarNotification) {
        val connectedAt = listenerConnectedAt ?: return
        if (sbn.postTime < connectedAt) return
        scope.launch {
            try {
                val enabledSince = naverRewards.snapshot.first().enabledSince ?: return@launch
                if (sbn.postTime < enabledSince) return@launch
                if (subscriptions.subscriptions.first().none { it.catalogServiceId == CatalogService.NAVER_PLUS.id }) return@launch
                val extras = sbn.notification.extras ?: return@launch
                val notice = parseNaverRewardNotice(
                    sbn.packageName,
                    extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                    extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
                    extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
                ) ?: return@launch
                if (listenerConnectedAt == connectedAt) naverRewards.record(notice, sbn.postTime)
            } catch (_: IOException) {
                // The next notification can retry after the local store becomes available.
            }
        }
    }

    private fun observeSubscriptionPayment(sbn: StatusBarNotification) {
        val connectedAt = listenerConnectedAt ?: return
        if (sbn.postTime < connectedAt) return
        scope.launch {
            try {
                val enabledSince = subscriptionDiscovery.snapshot.first().enabledSince ?: return@launch
                if (sbn.postTime < enabledSince || listenerConnectedAt != connectedAt) return@launch
                val extras = sbn.notification.extras ?: return@launch
                val payment = parseSubscriptionPayment(
                    sbn.packageName,
                    extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                    extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
                    extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
                ) ?: return@launch
                if (payment.service.isRegisteredIn(subscriptions.subscriptions.first())) return@launch
                if (listenerConnectedAt == connectedAt && hasNotificationListenerAccess(this@CoupangNotificationListener)) {
                    subscriptionDiscovery.record(payment, sbn.postTime)
                }
            } catch (_: IOException) {
                // The next matching notification can retry when the local stores become available.
            }
        }
    }

    override fun onDestroy() {
        listenerConnection.value = false
        listenerConnectedAt = null
        connection.value = false
        playbackMonitors.forEach(PlaybackMonitor::stop)
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private val connection = MutableStateFlow(false)
        private val listenerConnection = MutableStateFlow(false)
        internal val connected = connection.asStateFlow()
        internal val listenerActive = listenerConnection.asStateFlow()
        internal val isBound: Boolean get() = listenerConnection.value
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
