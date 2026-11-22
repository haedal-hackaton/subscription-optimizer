package com.example.suboptimizer

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.suboptimizer.ui.theme.SubOptimizerTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class YouTubeUsageHistoryCardTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun requiresUsageAccessBeforeDisplayingSavedTotals() {
        val today = LocalDate.of(2026, 11, 22)
        val zone = ZoneOffset.UTC
        val summary = youtubeUsageSummary(
            listOf(YouTubeUsageDay(today.minusDays(1), zone.id, 3_600_000L)),
            today,
            zone
        )
        val usageState = mutableStateOf<UsageQueryState>(UsageQueryState.AccessDenied)
        compose.setContent {
            SubOptimizerTheme {
                YouTubeUsageHistoryCard(summary, historyError = false, usageState = usageState.value)
            }
        }

        compose.onNodeWithText("1시간 0분 0초").assertDoesNotExist()
        compose.onNodeWithText("사용 기록 접근을 허용하면 저장된 주별 추이를 확인할 수 있어요.").assertIsDisplayed()
        compose.runOnIdle {
            val window = UsageWindow(Instant.parse("2026-11-22T12:00:00Z"), zone)
            usageState.value = UsageQueryState.Available(UsageSnapshot(window, emptyMap(), emptyList()))
        }
        compose.onNodeWithText("1시간 0분 0초").assertIsDisplayed()
    }
}
