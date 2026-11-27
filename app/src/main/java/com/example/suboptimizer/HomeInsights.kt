package com.example.suboptimizer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import java.io.IOException
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.flow.combine

internal data class HomeInsight(
    val subscription: Subscription,
    val title: String,
    val evidence: String,
    val guidance: String,
    val tracksUsageExposure: Boolean = false
) {
    val listKey: String get() = "insight:" + subscription.id
}

@Composable
internal fun rememberHomeInsights(
    records: List<Subscription>,
    store: SubscriptionStore,
    foregroundHistory: Map<String, List<ObservedUsageDay>>?,
    spotifyStore: PlaybackStore,
    millieStore: PlaybackStore,
    myBoxStore: MyBoxStore,
    notificationAccess: Boolean,
    today: LocalDate,
    zone: ZoneId
): List<HomeInsight> {
    val learning by produceState<Map<String, UsageInsightLearning>?>(null, store) {
        try {
            store.usageInsightLearning.collect { value = it }
        } catch (_: IOException) {
            value = null
        }
    }
    LaunchedEffect(store, today) {
        try {
            store.advanceUsageInsights(today)
        } catch (_: IOException) {
            // An unsuccessful write leaves the saved observations intact.
        }
    }

    val linkedServices = remember(records) { records.mapNotNull { subscription ->
        subscription.weeklyUsageService()?.let { it to subscription }
    }.groupBy({ it.first }, { it.second }).mapNotNull { (service, subscriptions) ->
        subscriptions.singleOrNull()?.let { service to it }
    }.toMap() }
    val spotify = rememberPlaybackForInsight(spotifyStore, notificationAccess && CatalogService.SPOTIFY in linkedServices)
    val millie = rememberPlaybackForInsight(millieStore, notificationAccess && CatalogService.MILLIE in linkedServices)
    val usageInsights = remember(linkedServices, foregroundHistory, spotify, millie, learning, today, zone) {
        val policies = learning
        if (policies == null) emptyList() else linkedServices.mapNotNull { (service, subscription) ->
            val state = (policies[subscription.id] ?: UsageInsightLearning()).at(today)
            val threshold = state.thresholdPercent
            val foreground = subscription.appPackageName?.let { foregroundHistory?.get(it) }.orEmpty()
                .filter { it.zoneId == zone.id }.associate { it.date to it.foregroundMillis }
            val compared = when (service) {
                CatalogService.SPOTIFY -> playbackMonthlyComparison(spotify, today)
                    ?.takeIf { it.qualifies(threshold) }?.let { "재생 시간" to it }
                CatalogService.MILLIE -> millieUsageComparison(foreground, millie, today, threshold)
                else -> if (service.supportsUsageReview) {
                    monthlyUsageDecline(foreground, today, threshold)?.let { "앱 전면 사용 시간" to it }
                } else null
            } ?: return@mapNotNull null
            val (metric, change) = compared
            HomeInsight(
                subscription = subscription,
                title = service.displayName + " 구독을 점검해 보세요",
                evidence = "같은 요일의 관측 " + change.matchedDays + "일을 각각 비교했어요. " + metric +
                    "은 이전 30일 " + formatUsageDuration(change.earlierMillis) + "에서 최근 30일 " +
                    formatUsageDuration(change.recentMillis) + "로 줄었어요.",
                guidance = "최근 4주도 하락 흐름이에요. 이 기기의 관측 기록으로 비교했고, 오늘과 관측이 빠진 날짜는 제외했어요.",
                tracksUsageExposure = state.canRecord(today)
            )
        }
    }

    val naverSubscriptions = remember(records) { records.filter { membershipBenefitService(it) == CatalogService.NAVER_PLUS } }
    val totalsById by produceState(emptyMap<String, List<MembershipBenefitTotal>>(), store, naverSubscriptions) {
        value = emptyMap()
        if (naverSubscriptions.isEmpty()) return@produceState
        val flows = naverSubscriptions.map { subscription -> store.membershipBenefitTotals(subscription.id) }
        try {
            combine(flows) { totals -> naverSubscriptions.map { it.id }.zip(totals.toList()).toMap() }.collect { value = it }
        } catch (_: IOException) {
            value = emptyMap()
        }
    }
    val money = remember { NumberFormat.getIntegerInstance(Locale.KOREA) }
    val naverInsights = remember(naverSubscriptions, totalsById, today) {
        naverSubscriptions.mapNotNull { subscription ->
            val evidence = naverBenefitInsight(subscription, totalsById[subscription.id].orEmpty(), today)
                ?: return@mapNotNull null
            HomeInsight(
                subscription,
                "네이버플러스 추가 적립을 확인해 보세요",
                "종료된 두 이용 기간의 확정 추가 적립이 각각 등록 구독료의 절반 미만이에요. " +
                    money.format(evidence.earlier.amount) + "P → " + money.format(evidence.latest.amount) + "P.",
                "멤버십 추가 적립 기준이에요. 다른 혜택도 구독 상세에서 함께 확인해 보세요."
            )
        }
    }

    val myBoxSubscription = records.singleOrNull { it.catalogServiceId == CatalogService.NAVER_MYBOX.id }
    val myBoxStorage by produceState<MyBoxStorage?>(null, myBoxStore, myBoxSubscription?.id) {
        value = null
        if (myBoxSubscription == null) return@produceState
        try {
            myBoxStore.storage.collect { value = it }
        } catch (_: IOException) {
            value = null
        }
    }
    val myBoxInsight = remember(myBoxSubscription, myBoxStorage, today, zone) {
        val subscription = myBoxSubscription ?: return@remember null
        val storage = myBoxStorage ?: return@remember null
        val kind = storage.planKind ?: return@remember null
        val result = myBoxHomeInsight(storage, subscription, kind, today, zone) ?: return@remember null
        val cycle = if (subscription.billingCycle == BillingCycle.MONTHLY) "월" else "연"
        HomeInsight(
            subscription,
            "MYBOX에서 더 작은 이용권을 확인해 보세요",
            "최근 30일간 저장한 공식 조회 기록 중 최대 " + formatMyBoxGb(result.observation.peakUsedBytes) +
                "GB를 사용했어요. " + result.comparison.capacityLabel + " 이용권과 비교하면 예상 " +
                cycle + " " + money.format(result.comparison.savingsWon) + "원 차이예요.",
            "선택한 이용권 종류와 등록 결제액 기준이에요. 구독 상세에서 파일 이용 조건과 공식 가격을 확인해 주세요."
        )
    }

    return usageInsights + naverInsights + listOfNotNull(myBoxInsight)
}

@Composable
private fun rememberPlaybackForInsight(store: PlaybackStore, enabled: Boolean): PlaybackSnapshot? {
    val statusFlow = remember(store.service) { PlaybackMonitor.statusFor(store.service) }
    val status by statusFlow.collectAsState()
    val result by produceState<PlaybackSnapshot?>(null, store, enabled) {
        value = null
        if (!enabled) return@produceState
        try {
            store.snapshot.collect { value = it }
        } catch (_: IOException) {
            value = null
        }
    }
    return result.takeIf { enabled && status in listOf(PlaybackStatus.READY, PlaybackStatus.PLAYING) }
}

private fun millieUsageComparison(
    foreground: Map<LocalDate, Long>,
    playback: PlaybackSnapshot?,
    today: LocalDate,
    threshold: Int
): Pair<String, MonthlyUsageComparison>? {
    val screen = compareMonthlyUsage(foreground, today) ?: return null
    val audio = playbackMonthlyComparison(playback, today) ?: return null
    if (screen.increasing || audio.increasing) return null
    return when {
        screen.qualifies(threshold) -> "앱 전면 사용 시간" to screen
        audio.qualifies(threshold) -> "재생 시간" to audio
        else -> null
    }
}
