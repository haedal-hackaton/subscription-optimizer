package com.example.suboptimizer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.suboptimizer.ui.theme.SubOptimizerTheme
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SavingsRecommendationScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun confirmedComparisonUpdatesOverviewAndSurvivesClosingDetails() {
        val date = LocalDate.of(2026, 11, 28)
        val subscriptions = SavedSubscriptions.Loaded(listOf(
            Subscription("넷플릭스", 30_000, BillingCycle.MONTHLY, date),
            Subscription("유튜브 프리미엄", 240_000, BillingCycle.YEARLY, date)
        ))
        val officialOffer = bundledBundleOffers.first { it.availableAcrossCarriers }.copy(officialCheckedOn = date)

        compose.setContent {
            SubOptimizerTheme {
                SavingsRecommendationContent(
                    subscriptions = subscriptions,
                    usageState = UsageQueryState.AccessDenied,
                    planResult = Result.success(MobilePlan(MobileCarrier.LGU, "테스트 요금제")),
                    officialCatalog = OfficialBundleCatalog(listOf(officialOffer), emptySet()),
                    offers = listOf(officialOffer),
                    onOpenMobilePlan = {},
                    onRetrySubscriptions = {},
                    onRetryPlan = {},
                    onRefreshOffers = {},
                    onOpenSource = {}
                )
            }
        }

        val list = compose.onNode(hasScrollAction())
        fun scrollTo(text: String) = list.performScrollToNode(hasText(text))
        val separateBilling = "YouTube Premium 개인 요금제와 넷플릭스를 각각 결제 중이에요."
        val maxSaving = "최대 25,600원/월"

        scrollTo("50,000원")
        compose.onNodeWithText("50,000원").assertIsDisplayed()
        scrollTo("자세히 보기")
        compose.onNodeWithText("자세히 보기").performClick()
        scrollTo("스탠다드")
        compose.onNodeWithText("스탠다드").performClick()
        scrollTo("월 구독료")
        compose.onNodeWithText(maxSaving).assertDoesNotExist()
        scrollTo(separateBilling)
        compose.onNodeWithText(separateBilling).performClick()
        scrollTo("접기")
        compose.onNodeWithText("접기").performClick()

        scrollTo("25,600원/월")
        compose.onNodeWithText("25,600원/월").assertIsDisplayed()
        scrollTo(maxSaving)
        compose.onNodeWithText(maxSaving).assertIsDisplayed()

        scrollTo("자세히 보기")
        compose.onNodeWithText("자세히 보기").performClick()
        scrollTo("스탠다드")
        compose.onNodeWithText("스탠다드").assertIsSelected()
        scrollTo(separateBilling)
        compose.onNodeWithText(separateBilling).assertIsOn()
        compose.onNodeWithText(separateBilling).performClick()
        scrollTo("월 구독료")
        compose.onNodeWithText(maxSaving).assertDoesNotExist()
    }
}
