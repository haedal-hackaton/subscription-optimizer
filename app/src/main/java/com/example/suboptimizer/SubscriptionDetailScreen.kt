package com.example.suboptimizer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale

@Composable
internal fun SubscriptionDetailScreen(
    subscriptionId: String,
    store: SubscriptionStore,
    savedSubscriptions: SavedSubscriptions,
    usageState: UsageQueryState,
    usageSettingsError: String?,
    today: LocalDate = LocalDate.now(),
    coupangMonitoring: CoupangMonitoring? = null,
    usageSummaries: Map<CatalogService, WeeklyUsageSummary> = emptyMap(),
    historyByPackage: Map<String, List<ObservedUsageDay>> = emptyMap(),
    usageHistoryError: Boolean = false,
    playbackCard: (@Composable (CatalogService) -> Unit)? = null,
    naverRewardCard: (@Composable () -> Unit)? = null,
    myBoxStorageCard: (@Composable (Subscription) -> Unit)? = null,
    onOpenCoupangSettings: () -> Unit = {},
    onBack: () -> Unit,
    onWriteInProgressChanged: (Boolean) -> Unit,
    onRefreshUsage: () -> Unit,
    onOpenUsageSettings: () -> Unit,
    onRetrySubscriptions: () -> Unit
) {
    val colors = dashboardColors()
    val formatter = remember { NumberFormat.getIntegerInstance(Locale.KOREA) }
    var savingBenefit by remember { mutableStateOf(false) }
    val subscription = (savedSubscriptions as? SavedSubscriptions.Loaded)
        ?.records?.firstOrNull { it.id == subscriptionId }
    val service = CatalogService.fromId(subscription?.catalogServiceId)
    val benefitItems = if (subscription != null && service == CatalogService.COUPANG_WOW) {
        rememberWowBenefitItems(subscription, store) { writing ->
            savingBenefit = writing
            onWriteInProgressChanged(writing)
        }
    } else {
        null
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { DashboardPageHeader("구독 상세", onBack = onBack, backEnabled = !savingBenefit) }

        when (savedSubscriptions) {
            SavedSubscriptions.Loading -> item {
                DashboardCard {
                    Text("구독 정보를 불러오고 있어요.", color = colors.muted)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            is SavedSubscriptions.Failed -> item {
                DashboardCard {
                    Text(savedSubscriptions.message, color = colors.urgent)
                    TextButton(onClick = onRetrySubscriptions) { Text("다시 불러오기") }
                }
            }
            is SavedSubscriptions.Loaded -> {
                if (subscription == null) {
                    item {
                        DashboardCard { Text("이 구독을 찾을 수 없어요.", color = colors.muted) }
                    }
                } else {
                    item {
                        DashboardCard {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                IconBadge(DashboardGlyph.CARD, colors, 42)
                                Text(
                                    subscription.serviceName,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleLarge
                                )
                            }
                            Text("등록한 1회 결제 금액", color = colors.muted)
                            Text(
                                "${formatter.format(subscription.amountWon)}원",
                                style = MaterialTheme.typography.headlineMedium
                            )
                            HorizontalDivider(color = colors.tile)
                            DetailRow(
                                "결제 주기",
                                if (subscription.billingCycle == BillingCycle.MONTHLY) "월간" else "연간"
                            )
                            DetailRow("등록한 다음 결제일", subscription.nextPaymentDate.toString())
                        }
                    }
                    val isWow = service == CatalogService.COUPANG_WOW
                    val weeklyService = subscription.weeklyUsageService()
                    val playbackService = subscription.playbackObservationService()
                    if (playbackService != null && playbackCard != null) {
                        item(key = "playback-${playbackService.id}") { playbackCard(playbackService) }
                    }
                    if (service == CatalogService.NAVER_PLUS && naverRewardCard != null) {
                        item { naverRewardCard() }
                    }
                    if (service == CatalogService.NAVER_MYBOX && myBoxStorageCard != null) {
                        item { myBoxStorageCard(subscription) }
                    }
                    val showUsage = (!isWow && service != CatalogService.NAVER_MYBOX) || !subscription.appPackageName.isNullOrBlank()
                    if (showUsage) {
                        item {
                            LinkedUsageCard(
                                subscription = subscription,
                                usageState = usageState,
                                history = subscription.appPackageName?.let(historyByPackage::get).orEmpty(),
                                historyError = usageHistoryError,
                                settingsError = usageSettingsError,
                                onRefresh = onRefreshUsage,
                                onOpenSettings = onOpenUsageSettings
                            )
                        }
                    }
                    if (weeklyService != null) {
                        item {
                            UsageHistoryCard(weeklyService, usageSummaries[weeklyService], usageHistoryError, usageState)
                        }
                    }
                    if (isWow && coupangMonitoring != null) {
                        item { CoupangOrderActivityCard(coupangMonitoring, onOpenCoupangSettings) }
                    }
                    membershipBenefitService(subscription)?.let { membershipService ->
                        item {
                            MembershipBenefitTotalsCard(subscription, membershipService, today, store) { writing ->
                                savingBenefit = writing
                                onWriteInProgressChanged(writing)
                            }
                        }
                    }
                    benefitItems?.invoke(this)
                    item {
                        DashboardCard(containerColor = colors.tile) {
                            Text("수집 범위", style = MaterialTheme.typography.titleMedium)
                            Text(
                                service?.usageGuide ?: "연결한 Android 앱의 전면 사용 시간을 표시해요.",
                                color = colors.muted
                            )
                            if (showUsage) {
                                Text(
                                    "조회한 날은 조회 시점까지 집계해요. Android 기록 보관 기간이나 누락으로 " +
                                        "일부 날짜의 기록이 없을 수 있어요. Android 전면 사용 시간에는 " +
                                        "백그라운드 재생이나 다른 기기에서 이용한 시간이 포함되지 않아요.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.muted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkedUsageCard(
    subscription: Subscription,
    usageState: UsageQueryState,
    history: List<ObservedUsageDay>,
    historyError: Boolean,
    settingsError: String?,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val colors = dashboardColors()
    DashboardCard {
        Text("앱 전면 사용 기록", style = MaterialTheme.typography.titleLarge)
        val packageName = subscription.appPackageName
        if (packageName.isNullOrBlank()) {
            Text("연결된 앱이 없어요.", color = colors.muted)
            Text("내 구독의 수정에서 사용 기록을 확인할 앱을 연결할 수 있어요.", color = colors.muted)
        } else {
            var period by rememberSaveable(packageName) { mutableStateOf(UsagePeriod.WEEK) }
            val context = LocalContext.current
            val appName = remember(context, packageName) { linkedAppDisplayName(context, packageName) }
            Text("연결 앱 · $appName", color = colors.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (option in UsagePeriod.entries) {
                    FilterChip(
                        selected = period == option,
                        onClick = { period = option },
                        label = { Text("${option.days}일") }
                    )
                }
            }
            if (usageState is UsageQueryState.Available) {
                val window = usageState.snapshot.window
                val start = period.startDate(window.dates.last()).atStartOfDay(window.zone).toInstant()
                Text(
                    window.formatRange(start.toEpochMilli()),
                    color = colors.muted,
                    style = MaterialTheme.typography.bodySmall
                )
                if (period == UsagePeriod.MONTH && historyError) {
                    Text(
                        "저장한 기록을 읽지 못해 지금 조회한 기록을 표시해요.",
                        color = colors.urgent,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            LinkedAppUsage(packageName, usageState, history, period)
            settingsError?.let { Text(it, color = colors.urgent) }
            when (usageState) {
                UsageQueryState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
                UsageQueryState.AccessDenied -> {
                    OutlinedButton(onClick = onOpenSettings) { Text("사용 기록 접근 설정") }
                }
                is UsageQueryState.Failed -> {
                    Text(usageState.message, color = colors.urgent)
                    TextButton(onClick = onRefresh) { Text("다시 조회") }
                }
                is UsageQueryState.Available -> TextButton(onClick = onRefresh) { Text("새로고침") }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    val colors = dashboardColors()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), color = colors.muted)
        Text(value, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
    }
}
