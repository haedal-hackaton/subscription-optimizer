package com.example.suboptimizer

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HomeInsightRulesTest {
    private val today = LocalDate.of(2027, 3, 1)

    @Test
    fun requiresBothSixtyDayDecreaseAndRecentWeeklyTrend() {
        val falling = observations(20, listOf(18, 14, 16, 4))
        assertNotNull(monthlyUsageDecline(falling + (today to 9_000_000L), today))
        assertNull(monthlyUsageDecline(observations(20, listOf(5, 7, 9, 12)), today))
        assertNull(monthlyUsageDecline(observations(20, listOf(20, 19, 18, 17)), today))
        assertNull(monthlyUsageDecline(falling.filterKeys { it.dayOfWeek.value <= 3 }, today))
        assertNull(monthlyUsageDecline(falling, today, 40))
    }

    @Test
    fun raisesTheThresholdOncePerThirtyDaysAndStopsAtForty() {
        val first = UsageInsightLearning().recordShown(today)
        assertEquals(30, first.at(today.plusDays(29)).thresholdPercent)
        assertEquals(first, first.recordShown(today.plusDays(3)))
        val secondDate = today.plusDays(30)
        val second = first.at(secondDate)
        assertEquals(35, second.thresholdPercent)
        assertEquals(35, second.at(secondDate.plusDays(30)).thresholdPercent)
        val capped = second.recordShown(secondDate).at(secondDate.plusDays(30))
        assertEquals(40, capped.thresholdPercent)
        assertEquals(capped, capped.recordShown(secondDate.plusDays(30)))
    }

    @Test
    fun aRegistrationChangeDuringTheWindowPreventsTheIncrease() {
        val state = UsageInsightLearning().recordShown(today)
        val changed = state.onRegistrationChanged(today.plusDays(29))
        assertEquals(30, changed.at(today.plusDays(30)).thresholdPercent)
        assertEquals(changed, changed.recordShown(today.plusDays(29)))
        assertEquals(35, state.onRegistrationChanged(today.plusDays(31)).thresholdPercent)
    }

    @Test
    fun naverUsesAdjacentCompletedPeriodsAndStrictlyLessThanHalf() {
        val subscription = Subscription("네이버플러스", 4_900, BillingCycle.MONTHLY, today, catalogServiceId = CatalogService.NAVER_PLUS.id)
        val january = MembershipBenefitTotal(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 31), 2_449)
        val february = MembershipBenefitTotal(LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 28), 1_200)
        assertNotNull(naverBenefitInsight(subscription, listOf(february, january), today))
        assertNull(naverBenefitInsight(subscription, listOf(january, february.copy(amount = 2_450)), today))
        assertNull(naverBenefitInsight(subscription, listOf(january, february), today.minusDays(1)))
        assertNull(naverBenefitInsight(subscription, listOf(january, february.copy(start = today, end = today.plusDays(30))), today.plusMonths(2)))
    }

    @Test
    fun myBoxNeedsAllFourWeeksAndChecksBothCapacityLimits() {
        val dates = listOf(0L, 7L, 14L, 21L).map(today::minusDays)
        val readings = dates.associateWith { day ->
            MyBoxReading(MyBoxQuota(64 * BYTES_PER_GB, 180 * BYTES_PER_GB), day.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        }
        val storage = MyBoxStorage(true, readings.getValue(today), null, readings)
        val subscription = Subscription("MYBOX+", 3_300, BillingCycle.MONTHLY, today, catalogServiceId = CatalogService.NAVER_MYBOX.id)
        assertEquals("80GB", myBoxHomeInsight(storage, subscription, MyBoxPlanKind.WEB, today, ZoneOffset.UTC)?.comparison?.capacityLabel)
        assertNull(myBoxHomeInsight(storage.copy(officialHistory = readings - dates.last()), subscription, MyBoxPlanKind.WEB, today, ZoneOffset.UTC))
        val aboveHalf = readings.getValue(dates.last()).copy(quota = MyBoxQuota(91 * BYTES_PER_GB, 180 * BYTES_PER_GB))
        assertNull(myBoxHomeInsight(storage.copy(officialHistory = readings + (dates.last() to aboveHalf)), subscription, MyBoxPlanKind.WEB, today, ZoneOffset.UTC))
    }

    private fun observations(olderDailyMinutes: Int, recentWeeks: List<Int>): Map<LocalDate, Long> =
        (1L..60L).associate { daysAgo ->
            val minutes = if (daysAgo > 30) olderDailyMinutes else recentWeeks[(3 - ((daysAgo - 1) / 7)).coerceAtLeast(0).toInt()]
            today.minusDays(daysAgo) to minutes * 60_000L
        }
}
