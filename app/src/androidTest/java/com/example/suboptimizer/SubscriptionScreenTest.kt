package com.example.suboptimizer

import android.view.View
import android.widget.DatePicker
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.suboptimizer.ui.theme.SubOptimizerTheme
import java.time.LocalDate
import org.hamcrest.Matcher
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SubscriptionScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private val today = LocalDate.of(2026, 11, 22)

    @Test
    fun usesTheRegisteredAmountsAndKeepsDetailAndEditReachable() {
        val netflix = Subscription(
            "Netflix", 17_000L, BillingCycle.MONTHLY, today.plusDays(1),
            appPackageName = "com.netflix.mediaclient", catalogServiceId = CatalogService.NETFLIX.id
        )
        val yearly = Subscription("직접 등록", 12_000L, BillingCycle.YEARLY, today.plusDays(5))
        var opened: String? = null
        showScreen(listOf(netflix, yearly)) { opened = it }

        compose.onNodeWithText("18,000원").assertIsDisplayed()
        val list = compose.onNode(hasScrollAction())
        list.performScrollToNode(hasText("월간 · 11.23"))
        compose.onNodeWithText("17,000원").assertIsDisplayed()
        compose.onNodeWithText("월간 · 11.23").assertIsDisplayed()
        compose.onNodeWithText("D-1").assertIsDisplayed()
        compose.onNodeWithText("Netflix").performClick()
        compose.runOnIdle { assertEquals(netflix.id, opened) }

        list.performScrollToNode(hasContentDescription("Netflix 구독 관리"))
        compose.onNodeWithContentDescription("Netflix 구독 관리").performClick()
        compose.onNodeWithText("등록 정보 삭제").assertIsDisplayed()
        compose.onNodeWithText("수정").performClick()
        compose.onNodeWithText("구독 정보 수정").assertIsDisplayed()
        compose.onNodeWithText("17000").assertExists()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("연결 앱"))
        compose.onNodeWithText("연결 앱").assertIsDisplayed()
    }

    @Test
    fun backArrowFromTheHomeAddShortcutReturnsToHome() {
        var returnedHome = false
        showScreen(emptyList(), initiallyShowRegistration = true, onBack = { returnedHome = true })

        compose.onNodeWithText("구독 추가").assertIsDisplayed()
        compose.onNodeWithContentDescription("뒤로").performClick()

        compose.runOnIdle { assertEquals(true, returnedHome) }
    }

    @Test
    fun backArrowFromTheSubscriptionListAddButtonReturnsToTheList() {
        showScreen(emptyList(), onBack = { error("Leaving the subscription list was unexpected") })
        compose.onNodeWithText("+ 구독 추가").performClick()

        compose.onNodeWithContentDescription("뒤로").performClick()

        compose.onNodeWithText("내 구독").assertIsDisplayed()
    }

    @Test
    fun discoveredChargePrefillsServiceAndAmountAndRequiresBillingDetails() {
        showScreen(
            emptyList(),
            initialDiscovery = DetectedSubscriptionCharge(
                DetectedSubscriptionPayment(CatalogService.NETFLIX, 17_000), 1L
            )
        )

        compose.onNodeWithText("Netflix").assertIsDisplayed()
        compose.onNodeWithText("17000").assertExists()
        compose.onNodeWithText("월간").assertIsNotSelected()
        compose.onNodeWithText("연간").assertIsNotSelected()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("저장"))
        compose.onNodeWithText("저장").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("결제 주기를 선택해 주세요."))
        compose.onNodeWithText("결제 주기를 선택해 주세요.").assertIsDisplayed()
    }

    @Test
    fun ignoredChargeCanBeReviewedAndRegistrationReturnsToTheList() {
        val now = System.currentTimeMillis()
        val charge = DetectedSubscriptionCharge(
            DetectedSubscriptionPayment(CatalogService.NETFLIX, 17_000), now, dismissed = true
        )
        showScreen(
            emptyList(),
            discoverySnapshot = SubscriptionDiscoverySnapshot(now, listOf(charge)),
            onBack = { error("Leaving the subscription list was unexpected") }
        )

        val list = compose.onNode(hasScrollAction())
        list.performScrollToNode(hasText("무시한 후보"))
        compose.onNodeWithText("무시한 후보").assertIsDisplayed()
        list.performScrollToNode(hasText("등록하기"))
        compose.onNodeWithText("등록하기").performClick()
        compose.onNodeWithText("17000").assertExists()
        compose.onNodeWithText("월간").assertIsNotSelected()
        compose.onNodeWithContentDescription("뒤로").performClick()
        compose.onNodeWithText("내 구독").assertIsDisplayed()
    }

    @Test
    fun serviceSelectionCanOpenTheCustomEntryForm() {
        showScreen(emptyList())
        compose.onNodeWithText("+ 구독 추가").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("ChatGPT"))
        compose.onNodeWithText("ChatGPT").performClick()

        compose.onNodeWithText("ChatGPT").assertIsDisplayed()
        compose.onNodeWithText("월 결제액 (원)").assertExists()
        compose.onNodeWithText("서비스 변경").performClick()
        compose.onNodeWithContentDescription("뒤로").performClick()
        compose.onNodeWithText("ChatGPT").assertIsDisplayed()
        compose.onNodeWithText("서비스 변경").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("기타 서비스"))
        compose.onNodeWithText("기타 서비스").performClick()
        compose.onNodeWithText("서비스명").assertExists()
    }

    @Test
    fun paymentCalendarKeepsTheExistingDateOnCancelAndUsesTheConfirmedDay() {
        val registered = today.plusDays(1)
        val selected = LocalDate.of(2027, 1, 1)
        val netflix = Subscription("Netflix", 17_000L, BillingCycle.MONTHLY, registered)
        showScreen(listOf(netflix))
        compose.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Netflix 구독 관리"))
        compose.onNodeWithContentDescription("Netflix 구독 관리").performClick()
        compose.onNodeWithText("수정").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(registered.toString()))

        compose.onNodeWithText(registered.toString()).performClick()
        changeCalendarDay(selected)
        onView(withId(android.R.id.button2)).perform(click())
        compose.onNodeWithText(registered.toString()).assertIsDisplayed()

        compose.onNodeWithText(registered.toString()).performClick()
        changeCalendarDay(selected)
        onView(withId(android.R.id.button1)).perform(click())
        compose.onNodeWithText(selected.toString()).assertIsDisplayed()
    }

    @Test
    fun subscriptionsCalendarShowsRegisteredChargesAndOpensTheSelectedSubscription() {
        val date = today.plusDays(1)
        val netflix = Subscription("Netflix", 17_000L, BillingCycle.MONTHLY, date)
        val annual = Subscription("연간 구독", 12_000L, BillingCycle.YEARLY, date)
        var openedId: String? = null
        showScreen(listOf(netflix, annual)) { openedId = it }

        val list = compose.onNode(hasScrollAction())
        val day = "2026-11-23 · 등록 결제액 29,000원"
        list.performScrollToNode(hasContentDescription(day))
        compose.onNodeWithContentDescription(day).performClick()
        val charges = "이날 등록 결제액 · 29,000원"
        list.performScrollToNode(hasText(charges))
        compose.onNodeWithText(charges).assertIsDisplayed()

        val annualCharge = hasText("연간 구독") and hasText("연간 · 결제 예정")
        list.performScrollToNode(annualCharge)
        compose.onNode(annualCharge).performClick()
        compose.runOnIdle { assertEquals(annual.id, openedId) }
    }

    private fun changeCalendarDay(date: LocalDate) {
        onView(isAssignableFrom(DatePicker::class.java)).perform(object : ViewAction {
            override fun getConstraints(): Matcher<View> = isAssignableFrom(DatePicker::class.java)
            override fun getDescription(): String = "select calendar day $date"
            override fun perform(uiController: UiController, view: View) {
                (view as DatePicker).updateDate(date.year, date.monthValue - 1, date.dayOfMonth)
                uiController.loopMainThreadUntilIdle()
            }
        })
    }

    @Test
    fun monthlySpendingShowsOnlyTheRegisteredUpcomingCharges() {
        val netflix = Subscription("Netflix", 17_000L, BillingCycle.MONTHLY, today.plusDays(1))
        val overdue = Subscription("지난 결제일", 10_000L, BillingCycle.MONTHLY, today.minusDays(1))
        showScreen(listOf(overdue, netflix))

        compose.onNodeWithText("등록한 구독 서비스 2개").assertIsDisplayed()
        compose.onNodeWithText("11.23 · Netflix").assertIsDisplayed()
        compose.onNodeWithText("월별 지출").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("2026년 11월"))
        compose.onNodeWithText("2026년 11월").assertIsDisplayed()
        compose.onNodeWithText("지난 결제일").assertDoesNotExist()
    }

    @Test
    fun nextPaymentAndAnalysisShortcutsOpenTheirDestinations() {
        val netflix = Subscription("Netflix", 17_000L, BillingCycle.MONTHLY, today.plusDays(1))
        var opened: String? = null
        var openedAnalysis = false
        showScreen(listOf(netflix), onOpenAnalysis = { openedAnalysis = true }) { opened = it }

        compose.onNodeWithText("11.23 · Netflix").performClick()
        compose.runOnIdle { assertEquals(netflix.id, opened) }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("구독 사용 분석 보기"))
        compose.onNodeWithText("구독 사용 분석 보기").performClick()
        compose.runOnIdle { assertEquals(true, openedAnalysis) }
    }

    private fun showScreen(
        records: List<Subscription>,
        initiallyShowRegistration: Boolean = false,
        onBack: () -> Unit = {},
        initialDiscovery: DetectedSubscriptionCharge? = null,
        discoverySnapshot: SubscriptionDiscoverySnapshot? = null,
        onOpenAnalysis: () -> Unit = {},
        onOpenDetail: (String) -> Unit = {}
    ) {
        compose.setContent {
            var calendarDate by remember { mutableStateOf(today) }
            SubOptimizerTheme {
                SubscriptionScreen(
                    onBack = onBack,
                    onOpenDetail = onOpenDetail,
                    onOpenAnalysis = onOpenAnalysis,
                    initiallyShowRegistration = initiallyShowRegistration,
                    onRegistrationVisibilityChanged = {},
                    onWriteInProgressChanged = {},
                    today = today,
                    calendarDate = calendarDate,
                    onSelectCalendarDate = { calendarDate = it },
                    listState = rememberLazyListState(),
                    store = SubscriptionStore(LocalContext.current),
                    savedSubscriptions = SavedSubscriptions.Loaded(records),
                    onRetrySubscriptions = {},
                    initialDiscovery = initialDiscovery,
                    discoverySnapshot = discoverySnapshot
                )
            }
        }
    }
}
