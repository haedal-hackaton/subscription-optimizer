package com.example.suboptimizer

import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class ObservedDeviceUsageTest {
    private val window = UsageWindow(Instant.parse("2026-11-28T12:00:00Z"), ZoneOffset.UTC)

    @Test
    fun ranksAtMostFifteenLaunchableAppsWithPositiveObservedUsage() {
        val launchable = (1..16).map { CatalogApp("App $it", "app.$it") }
        val unused = CatalogApp("No record", "app.unused")
        val dailyByPackage = launchable.associate { app ->
            app.packageName to (List(6) { 0L } + app.packageName.substringAfter('.').toLong())
        } + mapOf(unused.packageName to List(7) { 0L }, "android.system" to (List(6) { 0L } + 20L))
        val snapshot = UsageSnapshot(window, dailyByPackage, emptyList())

        val results = rankedDeviceUsage(launchable + unused, snapshot, emptyMap(), UsagePeriod.WEEK)

        assertEquals((16 downTo 2).map { "app.$it" }, results.map { it.app.packageName })
        assertEquals(16L, results.first().totalMillis)
        assertEquals(1, results.first().observedDays)
        assertEquals(emptyList<ObservedDeviceAppUsage>(), rankedDeviceUsage(listOf(unused), snapshot, emptyMap(), UsagePeriod.WEEK))
    }

    @Test
    fun includesOlderObservedDaysOnlyInThirtyDayWindowWithoutCountingSavedToday() {
        val recent = CatalogApp("Recent app", "app.recent")
        val older = CatalogApp("Older app", "app.older")
        val snapshot = UsageSnapshot(window, mapOf(recent.packageName to List(7) { 60_000L }), emptyList())
        val today = window.dates.last()
        val history = mapOf(
            recent.packageName to listOf(ObservedUsageDay(today, window.zone.id, 1_200_000L)),
            older.packageName to listOf(
                ObservedUsageDay(today.minusDays(20), window.zone.id, 600_000L),
                ObservedUsageDay(today.minusDays(18), window.zone.id, 60_000L)
            )
        )
        val apps = listOf(recent, older)

        val weekly = rankedDeviceUsage(apps, snapshot, history, UsagePeriod.WEEK)
        val monthly = rankedDeviceUsage(apps, snapshot, history, UsagePeriod.MONTH)

        assertEquals(listOf(recent), weekly.map { it.app })
        assertEquals(listOf(older, recent), monthly.map { it.app })
        assertEquals(listOf(660_000L, 420_000L), monthly.map { it.totalMillis })
        assertEquals(listOf(2, 7), monthly.map { it.observedDays })
    }
}
