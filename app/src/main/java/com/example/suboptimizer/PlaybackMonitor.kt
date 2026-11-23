package com.example.suboptimizer

import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal enum class PlaybackStatus { WAITING, READY, PLAYING, UNAVAILABLE }

internal class PlaybackMonitor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val service: CatalogService
) {
    private val store = PlaybackStore(context, service)
    private val subscriptions = SubscriptionStore(context.applicationContext)
    private val component = ComponentName(context, CoupangNotificationListener::class.java)
    private val packageName = requireNotNull(service.app).packageName
    private val status = statuses.getValue(service)
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            val settings = store.snapshot.map { it.settings }.distinctUntilChanged()
            val linked = subscriptions.subscriptions.map { records ->
                records.any { it.playbackObservationService() == service }
            }.distinctUntilChanged()
            combine(settings, linked) { config, hasLink -> config.takeIf { it.enabled && hasLink } }
                .distinctUntilChanged()
                .retryWhen { failure, _ ->
                    if (failure !is IOException) return@retryWhen false
                    status.value = PlaybackStatus.UNAVAILABLE
                    delay(5_000L)
                    true
                }
                .collectLatest { config ->
                    if (config == null) {
                        status.value = PlaybackStatus.WAITING
                    } else {
                        observeWhileEnabled(config.revision)
                    }
                }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        status.value = PlaybackStatus.WAITING
    }

    private suspend fun observeWhileEnabled(revision: Long) {
        while (currentCoroutineContext().isActive) {
            try {
                observeSessions(revision)
            } catch (_: SecurityException) {
                // Access can be revoked before the system disconnects the listener.
            } catch (_: IOException) {
                // Start a new observation after recovering from a failed write.
            }
            status.value = PlaybackStatus.UNAVAILABLE
            delay(5_000L)
        }
    }

    private suspend fun observeSessions(revision: Long) {
        val manager = context.getSystemService(MediaSessionManager::class.java) ?: return
        val handler = Handler(Looper.getMainLooper())
        val updates = Channel<Unit>(Channel.CONFLATED)
        val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { updates.trySend(Unit) }
        val controllerChanged = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) { updates.trySend(Unit) }
            override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) { updates.trySend(Unit) }
            override fun onSessionDestroyed() { updates.trySend(Unit) }
        }
        val counter = PlaybackCounter()
        var controller: MediaController? = null
        manager.addOnActiveSessionsChangedListener(sessionsChanged, component, handler)
        try {
            while (currentCoroutineContext().isActive) {
                val active = manager.getActiveSessions(component).firstOrNull { it.packageName == packageName }
                if (active?.sessionToken != controller?.sessionToken) {
                    controller?.unregisterCallback(controllerChanged)
                    controller = active
                    controller?.registerCallback(controllerChanged, handler)
                    counter.reset()
                }

                val isLocal = controller?.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL
                val playback = controller?.playbackState?.takeIf { isLocal }
                val playing = playback?.state == PlaybackState.STATE_PLAYING
                if (playback == null) {
                    counter.reset()
                } else {
                    val point = PlaybackPoint(Instant.now(), SystemClock.elapsedRealtime(), ZoneId.systemDefault())
                    val daily = counter.observe(point, playing, playback.lastPositionUpdateTime)
                    store.record(revision, daily, point.time.atZone(point.zone).toLocalDate())
                }
                status.value = if (playing) PlaybackStatus.PLAYING else PlaybackStatus.READY

                if (playing) {
                    // Persist long sessions in short intervals so a process stop cannot inflate the total.
                    withTimeoutOrNull(20_000L) { updates.receive() }
                } else {
                    updates.receive()
                }
            }
        } finally {
            controller?.unregisterCallback(controllerChanged)
            manager.removeOnActiveSessionsChangedListener(sessionsChanged)
            updates.close()
        }
    }

    companion object {
        private val statuses = CatalogService.playbackServices.associateWith { MutableStateFlow(PlaybackStatus.WAITING) }

        fun statusFor(service: CatalogService) = statuses.getValue(service).asStateFlow()
    }
}
