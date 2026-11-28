package com.example.suboptimizer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.suboptimizer.ui.theme.SubOptimizerTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UsageAnalysisScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun linkedAppsStartCollapsedAndOnlyTheTappedAppShowsWeeklyDetails() {
        val netflixPackage = "com.netflix.mediaclient"
        val date = LocalDate.of(2026, 11, 22)
        val records = listOf(
            Subscription("YouTube Premium", 14_900L, BillingCycle.MONTHLY, date, appPackageName = YOUTUBE_PACKAGE_NAME),
            Subscription("Netflix", 17_000L, BillingCycle.MONTHLY, date, appPackageName = netflixPackage)
        )
        val window = UsageWindow(Instant.parse("2026-11-22T12:00:00Z"), ZoneOffset.UTC)
        val usage = UsageQueryState.Available(UsageSnapshot(
            window,
            mapOf(
                YOUTUBE_PACKAGE_NAME to listOf(0L, 0L, 0L, 0L, 0L, 60_000L, 120_000L),
                netflixPackage to listOf(0L, 0L, 0L, 0L, 0L, 60_000L, 240_000L)
            ),
            emptyList()
        ))

        compose.setContent {
            SubOptimizerTheme {
                UsageAnalysisScreen(usage, SavedSubscriptions.Loaded(records), null, {}, {}, {})
            }
        }

        val list = compose.onNode(hasScrollAction())
        val youtubeCard = hasText("YouTube") and hasClickAction()
        list.performScrollToNode(youtubeCard)
        compose.onNodeWithText("0시간 3분 0초").assertDoesNotExist()
        compose.onNodeWithText("0시간 5분 0초").assertDoesNotExist()
        compose.onNode(youtubeCard).performClick()
        compose.onNodeWithText("최근 7일 전면 사용 합계 (조회 기록 기준)").assertExists()
        list.performScrollToNode(hasText("0시간 3분 0초"))
        compose.onNodeWithText("0시간 3분 0초").assertIsDisplayed()
        compose.onNodeWithText("2026-11-22 (조회일 · 부분)").assertExists()

        val netflixCard = hasText("Netflix") and hasClickAction()
        list.performScrollToNode(netflixCard)
        compose.onNode(netflixCard).performClick()
        compose.onNodeWithText("0시간 3분 0초").assertDoesNotExist()
        list.performScrollToNode(hasText("0시간 5분 0초"))
        compose.onNodeWithText("0시간 5분 0초").assertIsDisplayed()

        list.performScrollToNode(netflixCard)
        compose.onNode(netflixCard).performClick()
        compose.onNodeWithText("최근 7일 전면 사용 합계 (조회 기록 기준)").assertDoesNotExist()
    }

    @Test
    fun selectingThirtyDaysShowsSavedTimeAndKeepsTheLongDailyListCollapsed() {
        val date = LocalDate.of(2026, 11, 22)
        val packageName = YOUTUBE_PACKAGE_NAME
        val records = listOf(Subscription("YouTube Premium", 14_900L, BillingCycle.MONTHLY, date, appPackageName = packageName))
        val window = UsageWindow(Instant.parse("2026-11-22T12:00:00Z"), ZoneOffset.UTC)
        val usage = UsageQueryState.Available(UsageSnapshot(window, emptyMap(), emptyList()))
        val earlier = date.minusDays(20)

        compose.setContent {
            SubOptimizerTheme {
                UsageAnalysisScreen(
                    usage, SavedSubscriptions.Loaded(records), null, {}, {}, {},
                    historyByPackage = mapOf(packageName to listOf(ObservedUsageDay(earlier, "Z", 180_000L)))
                )
            }
        }

        compose.onNodeWithText("최근 30일").performClick()
        val list = compose.onNode(hasScrollAction())
        list.performScrollToNode(hasText("구독별 이용일 수"))
        compose.onNodeWithText("최근 30일 · 연결 앱 전면 사용이 관측된 날짜").assertExists()
        compose.onNodeWithText("1일").assertExists()
        val youtubeCard = hasText("YouTube") and hasClickAction()
        list.performScrollToNode(youtubeCard)
        compose.onNode(youtubeCard).performClick()
        list.performScrollToNode(hasText("사용이 관측된 날 · 1일"))
        compose.onNodeWithText("0시간 3분 0초").assertExists()
        compose.onNodeWithText(earlier.toString()).assertDoesNotExist()
        compose.onNodeWithText("일별 기록 보기").performClick()
        compose.onNodeWithText(earlier.toString()).assertExists()
    }
}
