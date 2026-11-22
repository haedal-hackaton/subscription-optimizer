package com.example.suboptimizer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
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
import java.time.ZoneId
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SubscriptionDetailScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun showsTheSelectedSubscriptionsOwnCostAndUsage() {
        val spotify = CatalogService.SPOTIFY
        val app = requireNotNull(spotify.app)
        val selected = Subscription(
            "Spotify", 12345, BillingCycle.YEARLY, LocalDate.of(2027, 1, 15),
            id = "selected", appPackageName = app.packageName, catalogServiceId = spotify.id
        )
        val other = selected.copy(id = "other", amountWon = 23456)
        val window = UsageWindow(Instant.parse("2027-01-02T12:00:00Z"), ZoneId.of("UTC"))
        val usage = UsageQueryState.Available(UsageSnapshot(
            window, mapOf(app.packageName to listOf(0L, 0L, 0L, 0L, 60000L, 0L, 120000L)), emptyList()
        ))

        showDetail("selected", listOf(other, selected), usage)

        compose.onNodeWithText("12,345원").assertIsDisplayed()
        compose.onNodeWithText("23,456원").assertDoesNotExist()
        compose.onNodeWithText("2027-01-15").assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("0시간 3분 0초"))
        compose.onNodeWithText("0시간 3분 0초").assertIsDisplayed()
        compose.onNodeWithText("0시간 2분 0초").assertExists()
        compose.onNodeWithText("2027-01-02 (조회일 · 부분)").assertExists()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(spotify.usageGuide))
        compose.onNodeWithText(spotify.usageGuide).assertIsDisplayed()
    }

    @Test
    fun showsMissingAppAndProvidesBackNavigation() {
        val unlinked = Subscription("직접 등록", 1000, BillingCycle.MONTHLY, LocalDate.of(2027, 1, 15))
        var backClicked = false
        showDetail(unlinked.id, listOf(unlinked), UsageQueryState.AccessDenied) { backClicked = true }

        compose.onNode(hasScrollAction()).performScrollToNode(hasText("연결된 앱이 없어요."))
        compose.onNodeWithText("연결된 앱이 없어요.").assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("구독 상세"))
        compose.onNode(hasContentDescription("뒤로")).performClick()
        compose.runOnIdle { assertTrue(backClicked) }
    }

    private fun showDetail(
        id: String,
        records: List<Subscription>,
        usageState: UsageQueryState,
        onBack: () -> Unit = {}
    ) {
        compose.setContent {
            SubOptimizerTheme {
                SubscriptionDetailScreen(
                    subscriptionId = id,
                    savedSubscriptions = SavedSubscriptions.Loaded(records),
                    usageState = usageState,
                    usageSettingsError = null,
                    onBack = onBack,
                    onRefreshUsage = {},
                    onOpenUsageSettings = {},
                    onRetrySubscriptions = {}
                )
            }
        }
    }
}
