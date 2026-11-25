package com.example.suboptimizer

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.suboptimizer.ui.theme.SubOptimizerTheme
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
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
    fun togglingToThirtyDaysIncludesArchivedUsageAndUpdatesTheDateRange() {
        val today = LocalDate.of(2027, 1, 2)
        val window = UsageWindow(Instant.parse("2027-01-02T12:00:00Z"), ZoneId.of("UTC"))
        val subscription = Subscription(
            "Netflix", 17_000, BillingCycle.MONTHLY, today.plusDays(5), appPackageName = "com.netflix.mediaclient"
        )
        val packageName = requireNotNull(subscription.appPackageName)
        val archivedDate = today.minusDays(20)
        val usage = UsageQueryState.Available(UsageSnapshot(
            window, mapOf(packageName to listOf(0L, 0L, 0L, 0L, 0L, 0L, 120_000L)), emptyList()
        ))
        showDetail(
            subscription.id, listOf(subscription), usage,
            historyByPackage = mapOf(packageName to listOf(ObservedUsageDay(archivedDate, "UTC", 180_000L)))
        )

        val scroll = compose.onNode(hasScrollAction())
        scroll.performScrollToNode(hasText("30일"))
        compose.onNodeWithText("최근 7일 전면 사용 합계 (조회 기록 기준)").assertExists()
        compose.onNodeWithText("30일").performClick()

        compose.onNodeWithText("최근 30일 전면 사용 합계 (조회 기록 기준)").assertExists()
        compose.onNodeWithText("2026-12-04 00:00:00\n~ 2027-01-02 12:00:00").assertExists()
        compose.onNodeWithText("0시간 5분 0초").assertExists()
        compose.onNodeWithText(archivedDate.toString()).assertDoesNotExist()
        compose.onNodeWithText("일별 기록 보기").performClick()
        compose.onNodeWithText(archivedDate.toString()).assertExists()

        scroll.performScrollToNode(hasText("7일"))
        compose.onNodeWithText("7일").performClick()
        compose.onNodeWithText("최근 7일 전면 사용 합계 (조회 기록 기준)").assertExists()
        compose.onNodeWithText("0시간 5분 0초").assertDoesNotExist()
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

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun wowDetailShowsZeroOnlyAfterARecordIsSaved() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("wow-detail", ".preferences_pb", context.cacheDir)
        val job = Job()
        try {
            val store = SubscriptionStore(
                PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
            )
            val wow = Subscription(
                "쿠팡 와우", 7890, BillingCycle.MONTHLY, LocalDate.now().plusDays(1),
                catalogServiceId = CatalogService.COUPANG_WOW.id
            )
            runBlocking { store.add(wow) }
            showDetail(wow.id, listOf(wow), UsageQueryState.AccessDenied, testStore = store)

            compose.onNode(hasScrollAction()).performScrollToNode(hasText("쿠팡 와우 혜택"))
            compose.waitUntilAtLeastOneExists(hasText("혜택 기록 없음"), timeoutMillis = 5_000)
            compose.onNodeWithText("0원").assertDoesNotExist()
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("혜택 기록 추가"))
            compose.onNodeWithText("혜택 기록 추가").performClick()
            compose.onNode(hasSetTextAction() and hasText("와우 회원 할인액 (원)")).performTextInput("0")
            compose.onNodeWithText("저장").performClick()
            compose.waitUntilAtLeastOneExists(hasText("0원"), timeoutMillis = 5_000)
            compose.onNodeWithText("혜택 기록 없음").assertDoesNotExist()
        } finally {
            runBlocking { job.cancelAndJoin() }
            file.delete()
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun wowPeriodEditorOffersTheCoupangAppShortcutAndCapturePicker() {
        val wow = Subscription(
            "쿠팡 와우", 7890, BillingCycle.MONTHLY, LocalDate.now().plusDays(1),
            catalogServiceId = CatalogService.COUPANG_WOW.id
        )
        showDetail(wow.id, listOf(wow), UsageQueryState.AccessDenied)

        val scroll = compose.onNode(hasScrollAction())
        scroll.performScrollToNode(hasText("이용 기간별 혜택 합계"))
        compose.waitUntilAtLeastOneExists(hasText("기간 합계 입력"), timeoutMillis = 5_000)
        scroll.performScrollToNode(hasText("기간 합계 입력"))
        compose.onNodeWithText("기간 합계 입력").performClick()

        compose.onNodeWithText("쿠팡 앱 열기").assertIsDisplayed()
        compose.onNodeWithText("마이쿠팡 → 와우 멤버십에서 절약 금액과 기간을 확인해 주세요.").assertIsDisplayed()
        compose.onNodeWithText("캡처에서 불러오기").assertExists()
        compose.onNodeWithText("네이버 앱에서 적립 내역 보기").assertDoesNotExist()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun naverDetailComparesConfirmedPointsWithTheAnnualPlansMonthlyAverage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("naver-benefit-detail", ".preferences_pb", context.cacheDir)
        val job = Job()
        try {
            val store = SubscriptionStore(
                PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { file }
            )
            val start = LocalDate.of(2025, 11, 1)
            val end = start.plusMonths(1).minusDays(1)
            val naver = Subscription(
                "네이버플러스", 46_800, BillingCycle.YEARLY, start.plusYears(1),
                catalogServiceId = CatalogService.NAVER_PLUS.id
            )
            runBlocking {
                store.add(naver)
                store.saveMembershipBenefitTotal(naver.id, MembershipBenefitTotal(start, end, 4500))
            }
            showDetail(naver.id, listOf(naver), UsageQueryState.AccessDenied, testStore = store)

            compose.onNode(hasScrollAction()).performScrollToNode(hasText("이용 기간별 혜택 합계"))
            val difference = "기록한 혜택이 구독료보다 600원 많아요."
            compose.waitUntilAtLeastOneExists(hasText(difference), timeoutMillis = 5_000)
            compose.onNode(hasScrollAction()).performScrollToNode(hasText(difference))
            compose.onNodeWithText("등록 연간 구독료의 월평균 · 3,900원").assertExists()
            compose.onNodeWithText(difference).assertIsDisplayed()
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("기간 합계 입력"))
            compose.onNodeWithText("기간 합계 입력").performClick()
            compose.onNodeWithText("네이버 앱에서 적립 내역 보기").assertIsDisplayed()
            compose.onNodeWithText("쿠팡 앱 열기").assertDoesNotExist()
            compose.onNodeWithText("캡처에서 불러오기").assertDoesNotExist()
        } finally {
            runBlocking { job.cancelAndJoin() }
            file.delete()
        }
    }

    private fun showDetail(
        id: String,
        records: List<Subscription>,
        usageState: UsageQueryState,
        testStore: SubscriptionStore? = null,
        historyByPackage: Map<String, List<ObservedUsageDay>> = emptyMap(),
        onBack: () -> Unit = {}
    ) {
        compose.setContent {
            SubOptimizerTheme {
                SubscriptionDetailScreen(
                    subscriptionId = id,
                    store = testStore ?: SubscriptionStore(LocalContext.current),
                    savedSubscriptions = SavedSubscriptions.Loaded(records),
                    usageState = usageState,
                    usageSettingsError = null,
                    historyByPackage = historyByPackage,
                    onBack = onBack,
                    onWriteInProgressChanged = {},
                    onRefreshUsage = {},
                    onOpenUsageSettings = {},
                    onRetrySubscriptions = {}
                )
            }
        }
    }
}
