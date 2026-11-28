package com.example.suboptimizer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.suboptimizer.ui.theme.SubOptimizerTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PaymentCalendarScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun dayCellAndDetailsUseTheRegisteredDatesAndActualChargeAmounts() {
        val today = LocalDate.of(2027, 1, 2)
        val paymentDate = today.plusDays(1)
        val netflix = Subscription("Netflix", 20_000, BillingCycle.MONTHLY, paymentDate)
        val annual = Subscription("연간 구독", 5_500, BillingCycle.YEARLY, paymentDate)
        var openedId: String? = null

        compose.setContent {
            var selectedDate by remember { mutableStateOf(today) }
            SubOptimizerTheme {
                PaymentCalendarScreen(
                    subscriptions = SavedSubscriptions.Loaded(listOf(netflix, annual)),
                    today = today,
                    selectedDate = selectedDate,
                    onSelectDate = { selectedDate = it },
                    onOpenSubscription = { openedId = it },
                    onBack = {},
                    onRetry = {}
                )
            }
        }

        val list = compose.onNode(hasScrollAction())
        val dayDescription = "2027-01-03 · 등록 결제액 25,500원"
        list.performScrollToNode(hasContentDescription(dayDescription))
        compose.onNodeWithContentDescription(dayDescription).performClick()
        list.performScrollToNode(hasText("이날 등록 결제액 · 25,500원"))
        compose.onNodeWithText("이날 등록 결제액 · 25,500원").assertIsDisplayed()
        list.performScrollToNode(hasText("Netflix"))
        compose.onNodeWithText("Netflix").performClick()
        compose.runOnIdle { assertEquals(netflix.id, openedId) }

        list.performScrollToNode(hasContentDescription("다음 달"))
        compose.onNodeWithContentDescription("다음 달").performClick()
        list.performScrollToNode(hasText("등록된 결제 일정이 없어요."))
        compose.onNodeWithText("등록된 결제 일정이 없어요.").assertIsDisplayed()
    }
}
