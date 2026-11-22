package com.example.suboptimizer

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyPlaybackCounterTest {
    private val midnight = Instant.parse("2026-11-22T15:00:00Z")
    private val seoul = ZoneId.of("Asia/Seoul")
    private val today = LocalDate.of(2026, 11, 23)

    @Test
    fun keepsOneTotalAcrossPlayingSamplesAndStopsAtThePauseEvent() {
        val counter = SpotifyPlaybackCounter()
        assertTrue(counter.observe(point(0), playing = true).isEmpty())
        assertEquals(mapOf(today to 20_000L), counter.observe(point(20), playing = true))
        assertEquals(
            mapOf(today to 7_000L),
            counter.observe(point(30), playing = false, stateUpdatedAtMillis = 27_000L)
        )
        assertTrue(counter.observe(point(40), playing = false).isEmpty())
        assertTrue(counter.observe(point(50), playing = true).isEmpty())
    }

    @Test
    fun splitsOneIntervalAtTheDeviceLocalMidnight() {
        val counter = SpotifyPlaybackCounter()
        counter.observe(point(-10, elapsedSeconds = 100), playing = true)
        assertEquals(
            mapOf(today.minusDays(1) to 10_000L, today to 10_000L),
            counter.observe(point(10, elapsedSeconds = 120), playing = true)
        )
    }

    @Test
    fun dropsUnobservedGapsClockChangesAndZoneChanges() {
        val counter = SpotifyPlaybackCounter()
        counter.observe(point(0), playing = true)
        counter.reset()
        assertTrue(counter.observe(point(20), playing = true).isEmpty())
        assertTrue(counter.observe(point(81), playing = true).isEmpty())
        assertTrue(counter.observe(point(90, elapsedSeconds = 82), playing = true).isEmpty())
        assertTrue(counter.observe(point(100, elapsedSeconds = 92, zone = ZoneOffset.UTC), playing = true).isEmpty())
        assertEquals(
            mapOf(today.minusDays(1) to 10_000L),
            counter.observe(point(110, elapsedSeconds = 102, zone = ZoneOffset.UTC), playing = true)
        )
    }

    private fun point(seconds: Long, elapsedSeconds: Long = seconds, zone: ZoneId = seoul) =
        SpotifyPlaybackPoint(midnight.plusSeconds(seconds), elapsedSeconds * 1_000L, zone)
}
