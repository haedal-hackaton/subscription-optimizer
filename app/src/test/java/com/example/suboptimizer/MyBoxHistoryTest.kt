package com.example.suboptimizer

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class MyBoxHistoryTest {
    private val zone = ZoneId.of("Asia/Seoul")
    private val first = reading("2026-11-22T15:00:05Z", 42, 80)
    private val later = reading("2026-11-23T14:59:59Z", 46, 180)
    private val next = reading("2026-11-23T15:00:00Z", 44, 180)

    @Test
    fun keepsOnlyTheLatestReadingWithinEachDeviceDate() {
        val history = recordMyBoxDay(emptyMap(), first, zone)
        val updated = recordMyBoxDay(history, later, zone)
        val repeatedOlderResponse = recordMyBoxDay(updated, first, zone)
        val final = recordMyBoxDay(repeatedOlderResponse, next, zone)

        assertEquals(mapOf(LocalDate.of(2026, 11, 23) to later, LocalDate.of(2026, 11, 24) to next), final)
    }

    @Test
    fun showsThirtyCalendarDatesAndLeavesUnobservedDatesMissing() {
        val today = LocalDate.of(2026, 11, 23)
        val stored = mapOf(today.minusDays(30) to first, today.minusDays(29) to first, today.plusDays(1) to next)
        val updated = recordMyBoxDay(stored, later, zone)
        val visible = recentMyBoxHistory(updated, today)
        assertFalse(updated.containsKey(today.minusDays(30)))
        assertEquals(linkedMapOf(today.minusDays(29) to first, today to later), visible)
        assertEquals(4L, myBoxChangeBytes(visible))
        assertNull(myBoxChangeBytes(mapOf(today to later)))
    }

    @Test
    fun calculatesChangeFromUsedBytesEvenIfTotalCapacityChanges() {
        val today = LocalDate.of(2026, 11, 23)
        val decreased = mapOf(today.minusDays(1) to later, today to next)
        assertEquals(-2L, myBoxChangeBytes(recentMyBoxHistory(decreased, today)))
        assertEquals(0L, myBoxChangeBytes(mapOf(today.minusDays(1) to first, today to first)))
    }

    private fun reading(time: String, used: Long, total: Long) =
        MyBoxReading(MyBoxQuota(used, total), Instant.parse(time).toEpochMilli())
}
