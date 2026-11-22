package com.example.suboptimizer

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

internal data class SpotifyPlaybackPoint(val time: Instant, val elapsedMillis: Long, val zone: ZoneId)

internal class SpotifyPlaybackCounter {
    private var lastPlaying: SpotifyPlaybackPoint? = null

    fun reset() {
        lastPlaying = null
    }

    fun observe(
        point: SpotifyPlaybackPoint,
        playing: Boolean,
        stateUpdatedAtMillis: Long = 0L
    ): Map<LocalDate, Long> {
        val previous = lastPlaying
        lastPlaying = point.takeIf { playing }
        if (previous == null || previous.zone != point.zone) return emptyMap()

        val elapsed = point.elapsedMillis - previous.elapsedMillis
        val wallElapsed = point.time.toEpochMilli() - previous.time.toEpochMilli()
        // Do not credit time across a suspended observer or a wall-clock jump.
        if (elapsed !in 1L..60_000L || abs(wallElapsed - elapsed) > 2_000L) return emptyMap()

        val stopAt = stateUpdatedAtMillis.takeIf {
            !playing && it > 0L && it in previous.elapsedMillis..point.elapsedMillis
        } ?: point.elapsedMillis
        val end = previous.time.plusMillis(stopAt - previous.elapsedMillis)
        val daily = mutableMapOf<LocalDate, Long>()
        var start = previous.time
        while (start < end) {
            val date = start.atZone(previous.zone).toLocalDate()
            val midnight = date.plusDays(1).atStartOfDay(previous.zone).toInstant()
            val segmentEnd = minOf(midnight, end)
            daily[date] = segmentEnd.toEpochMilli() - start.toEpochMilli()
            start = segmentEnd
        }
        return daily
    }
}
