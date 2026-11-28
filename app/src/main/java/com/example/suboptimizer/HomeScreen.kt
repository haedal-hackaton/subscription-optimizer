package com.example.suboptimizer

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.text.NumberFormat
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

internal enum class DashboardPage(val label: String, val icon: DashboardGlyph) {
    HOME("홈", DashboardGlyph.HOME),
    SUBSCRIPTIONS("내 구독", DashboardGlyph.CARD),
    ANALYSIS("사용 분석", DashboardGlyph.CHART),
    RECOMMENDATIONS("절약 추천", DashboardGlyph.SAVINGS),
    PAYMENT_CALENDAR("결제 달력", DashboardGlyph.CALENDAR),
    SETTINGS("설정", DashboardGlyph.SETTINGS),
    MOBILE_PLAN("통신사·요금제", DashboardGlyph.CARD)
}

internal data class DashboardColors(
    val background: Color,
    val surface: Color,
    val tile: Color,
    val badge: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val urgent: Color
)

@Composable
internal fun dashboardColors(): DashboardColors = MaterialTheme.colorScheme.run {
    DashboardColors(
        background, surface, surfaceVariant, primaryContainer,
        onSurface, onSurfaceVariant, primary, error
    )
}

@Composable
internal fun DashboardNavigation(
    page: DashboardPage,
    enabled: Boolean,
    onSelect: (DashboardPage) -> Unit
) {
    val colors = dashboardColors()
    NavigationBar(
        modifier = Modifier.navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(22.dp)),
        containerColor = colors.surface,
        tonalElevation = 0.dp,
        windowInsets = WindowInsets(0, 0, 0, 0)
    ) {
        for (destination in listOf(
            DashboardPage.HOME, DashboardPage.SUBSCRIPTIONS, DashboardPage.ANALYSIS, DashboardPage.RECOMMENDATIONS
        )) {
            NavigationBarItem(
                selected = page == destination,
                onClick = { onSelect(destination) },
                enabled = enabled,
                icon = {
                    DashboardIcon(
                        destination.icon,
                        if (page == destination) colors.accent else colors.muted
                    )
                },
                label = { Text(destination.label) },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = colors.tile,
                    selectedTextColor = colors.accent,
                    unselectedTextColor = colors.muted
                )
            )
        }
    }
}

@Composable
internal fun HomeScreen(
    state: SavedSubscriptions,
    today: LocalDate,
    coupangDecline: CoupangOrderDecline?,
    insights: List<HomeInsight>,
    onUsageInsightShown: (Subscription) -> Unit,
    onOpenSubscription: (String) -> Unit,
    onReceiptGuide: () -> Unit,
    onAdd: () -> Unit,
    onSettings: () -> Unit,
    onSubscriptions: () -> Unit,
    onCalendar: () -> Unit,
    onAnalysis: () -> Unit,
    onRetry: () -> Unit,
    discovery: SubscriptionDiscoverySnapshot?,
    discoveryHasAccess: Boolean,
    discoveryWriting: Boolean,
    onRegisterDiscovery: (DetectedSubscriptionCharge) -> Unit,
    onDismissDiscovery: (DetectedSubscriptionCharge) -> Unit,
    onSnoozeDiscovery: (DetectedSubscriptionCharge) -> Unit
) {
    val colors = dashboardColors()
    val money = remember { NumberFormat.getIntegerInstance(Locale.KOREA) }
    val walletTrigger = remember { WalletTapTrigger() }
    var showWallet by remember { mutableStateOf(false) }
    var discoveryClock by remember(today, discovery) { mutableLongStateOf(System.currentTimeMillis()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { discoveryClock = System.currentTimeMillis() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        walletTrigger.reset()
        showWallet = false
    }
    val listState = rememberLazyListState()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val tracked by rememberUpdatedState(insights.filter { it.tracksUsageExposure }.associateBy { it.listKey })
    val recordShown by rememberUpdatedState(onUsageInsightShown)
    LaunchedEffect(lifecycle, listState, today) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow {
                val layout = listState.layoutInfo
                layout.visibleItemsInfo.mapNotNull { item ->
                    if (item.offset < layout.viewportEndOffset && item.offset + item.size > layout.viewportStartOffset) {
                        tracked[item.key]?.subscription
                    } else null
                }
            }.collect { visible -> visible.forEach(recordShown) }
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "나의 구독 현황",
                        fontSize = 26.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.text
                    )
                    Text(
                        "${today.year}년 ${today.monthValue}월",
                        color = colors.muted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                IconButton(onClick = onSettings) {
                    DashboardIcon(DashboardGlyph.SETTINGS, colors.muted, "설정")
                }
                FilledIconButton(
                    onClick = onAdd,
                    modifier = Modifier.size(46.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.surface)
                ) {
                    DashboardIcon(DashboardGlyph.ADD, colors.accent, "구독 추가")
                }
            }
        }
        when (state) {
            SavedSubscriptions.Loading -> item {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = colors.accent)
                Text("등록한 구독을 불러오는 중이에요.", color = colors.muted)
            }
            is SavedSubscriptions.Failed -> item {
                DashboardCard {
                    Text(state.message, color = colors.urgent)
                    TextButton(onClick = onRetry) { Text("다시 불러오기", color = colors.accent) }
                }
            }
            is SavedSubscriptions.Loaded -> {
                val subscriptions = state.records
                val costs = subscriptionCosts(subscriptions)
                val largestCharge = subscriptions.maxOfOrNull { it.amountWon }
                val upcoming = upcomingSubscriptions(subscriptions, today)
                item {
                    DashboardCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).clickable(interactionSource = null, indication = null) {
                                    if (walletTrigger.tap(SystemClock.uptimeMillis())) showWallet = true
                                },
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("월평균 구독 비용", color = colors.muted, fontSize = 15.sp)
                                Text(
                                    "${money.format(costs.monthlyAverageWon)}원",
                                    color = colors.text,
                                    fontSize = 38.sp,
                                    lineHeight = 45.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            Box(Modifier.size(width = 64.dp, height = 68.dp)) {
                                if (!showWallet) WalletReceiptLauncher {
                                    walletTrigger.reset()
                                    showWallet = true
                                }
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CostTile(
                                "등록한 구독", "${subscriptions.size}개",
                                DashboardGlyph.CARD, colors, Modifier.weight(1f)
                            )
                            CostTile(
                                "연간 환산", "${money.format(costs.annualWon)}원",
                                DashboardGlyph.CALENDAR, colors, Modifier.weight(1f)
                            )
                            CostTile(
                                "최고 1회 결제", largestCharge?.let { "${money.format(it)}원" } ?: "—",
                                DashboardGlyph.WALLET, colors, Modifier.weight(1f)
                            )
                        }
                    }
                }
                if (coupangDecline != null &&
                    subscriptions.any { it.catalogServiceId == CatalogService.COUPANG_WOW.id }
                ) {
                    item { CoupangOrderInsightCard(coupangDecline, onReceiptGuide) }
                }
                for (insight in insights) {
                    item(key = insight.listKey) {
                        ReviewInsightCard(
                            title = insight.title,
                            evidence = insight.evidence,
                            guidance = insight.guidance,
                            actionLabel = "자세히 보기",
                            onAction = { onOpenSubscription(insight.subscription.id) }
                        )
                    }
                }
                val charges = discovery.takeIf { discoveryHasAccess }?.available(subscriptions, discoveryClock).orEmpty()
                if (charges.isNotEmpty()) {
                    item(key = "discovery_receipt") {
                        SubscriptionDiscoveryReceipts(
                            charges = charges,
                            formattedAmount = { money.format(it) },
                            writing = discoveryWriting,
                            onRegister = onRegisterDiscovery,
                            onDismiss = onDismissDiscovery,
                            onSnooze = onSnoozeDiscovery
                        )
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionHeading("다가오는 결제", colors, "달력 보기", onCalendar)
                        DashboardCard {
                            if (upcoming.isEmpty()) {
                                Text(
                                    if (subscriptions.isEmpty()) "등록한 구독이 없어요. + 버튼으로 추가해 보세요."
                                    else "오늘 이후로 등록된 결제일이 없어요.",
                                    color = colors.muted,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            for ((index, subscription) in upcoming.take(3).withIndex()) {
                                if (index > 0) HorizontalDivider(color = colors.tile)
                                PaymentRow(subscription, today, money, colors) { onOpenSubscription(subscription.id) }
                            }
                            if (upcoming.size > 3) {
                                TextButton(onClick = onSubscriptions, modifier = Modifier.align(Alignment.End)) {
                                    Text("전체 보기 ›")
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionHeading("구독 이용 현황", colors)
                Surface(
                    onClick = onAnalysis,
                    color = colors.tile,
                    contentColor = colors.text,
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconBadge(DashboardGlyph.CHART, colors, 44)
                        Column(Modifier.weight(1f)) {
                            Text("구독한 앱, 얼마나 사용했을까요?", fontWeight = FontWeight.Bold)
                            Text(
                                "연결 앱의 7일·30일 사용 기록을 확인하세요.",
                                color = colors.muted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        DashboardIcon(DashboardGlyph.ARROW, colors.accent)
                    }
                }
            }
        }
    }
    if (showWallet) WalletEasterEgg { showWallet = false }
}

@Composable
internal fun ReviewInsightCard(
    title: String,
    evidence: String,
    guidance: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    val background = Color(0xFF192A48)
    val foreground = Color(0xFFF2F5FC)
    val muted = Color(0xFFC4D2F4)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = background,
        contentColor = foreground
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DashboardIcon(DashboardGlyph.SPARKLE, muted)
                Text("절약 인사이트", Modifier.weight(1f), color = muted, fontWeight = FontWeight.SemiBold)
                Surface(shape = CircleShape, color = foreground.copy(alpha = 0.14f), contentColor = foreground) {
                    Text("검토 추천", Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall)
                }
            }
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(evidence, style = MaterialTheme.typography.bodyMedium)
            Text(guidance, color = muted, style = MaterialTheme.typography.bodySmall)
            TextButton(
                onClick = onAction,
                modifier = Modifier.align(Alignment.End),
                colors = ButtonDefaults.textButtonColors(contentColor = foreground)
            ) {
                Text("$actionLabel ›")
            }
        }
    }
}

@Composable
internal fun DashboardPageHeader(
    title: String,
    onBack: (() -> Unit)? = null,
    backEnabled: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val colors = dashboardColors()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (onBack != null) {
            FilledIconButton(
                onClick = onBack,
                enabled = backEnabled,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = colors.surface,
                    contentColor = colors.accent
                )
            ) {
                DashboardIcon(DashboardGlyph.BACK, LocalContentColor.current, "뒤로")
            }
        }
        Text(
            title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.text
        )
        actions()
    }
}

@Composable
internal fun DashboardCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun CostTile(
    label: String,
    value: String,
    icon: DashboardGlyph,
    colors: DashboardColors,
    modifier: Modifier
) {
    Surface(modifier, color = colors.tile, shape = RoundedCornerShape(16.dp)) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconBadge(icon, colors, 32)
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.muted, textAlign = TextAlign.Center)
            Text(
                value,
                color = colors.text,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SectionHeading(
    title: String,
    colors: DashboardColors,
    actionLabel: String? = null,
    onAction: () -> Unit = {}
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            modifier = Modifier.weight(1f),
            color = colors.text,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        if (actionLabel != null) {
            TextButton(onClick = onAction) { Text(actionLabel, color = colors.accent) }
        }
    }
}

@Composable
private fun PaymentRow(
    subscription: Subscription,
    today: LocalDate,
    money: NumberFormat,
    colors: DashboardColors,
    onOpen: () -> Unit
) {
    val date = subscription.nextPaymentDate
    val daysLeft = ChronoUnit.DAYS.between(today, date)
    val cycle = if (subscription.billingCycle == BillingCycle.MONTHLY) "월간 결제" else "연간 결제"
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = "구독 상세 보기", onClick = onOpen)
            .heightIn(min = 54.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.widthIn(min = 38.dp)) {
            Text("${date.monthValue}월", color = colors.muted, style = MaterialTheme.typography.labelSmall)
            Text(date.dayOfMonth.toString(), color = colors.text, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f)) {
            Text(subscription.serviceName, color = colors.text, fontWeight = FontWeight.Bold)
            Text(cycle, color = colors.muted, style = MaterialTheme.typography.bodySmall)
        }
        Column(Modifier.weight(.7f), horizontalAlignment = Alignment.End) {
            Text(
                "${money.format(subscription.amountWon)}원",
                color = colors.text, fontWeight = FontWeight.Bold, textAlign = TextAlign.End
            )
            Text(
                if (daysLeft == 0L) "오늘" else "D-$daysLeft",
                color = if (daysLeft <= 1L) colors.urgent else colors.accent,
                style = MaterialTheme.typography.labelMedium
            )
        }
        DashboardIcon(DashboardGlyph.ARROW, colors.accent)
    }
}

@Composable
internal fun IconBadge(glyph: DashboardGlyph, colors: DashboardColors, diameter: Int) {
    Surface(color = colors.badge, shape = CircleShape, modifier = Modifier.size(diameter.dp)) {
        Box(contentAlignment = Alignment.Center) {
            DashboardIcon(glyph, colors.accent)
        }
    }
}

internal enum class DashboardGlyph { HOME, CARD, WALLET, CALENDAR, CHART, SETTINGS, ADD, ARROW, BACK, MORE, SAVINGS, SPARKLE }

@Composable
internal fun DashboardIcon(glyph: DashboardGlyph, color: Color, description: String? = null) {
    val modifier = Modifier.size(22.dp)
    Canvas(if (description == null) modifier else modifier.semantics { contentDescription = description }) {
        scale(size.width / 24f, size.height / 24f, Offset.Zero) {
            when (glyph) {
                DashboardGlyph.HOME -> {
                    outline(color, 3f, 10f, 12f, 3f, 21f, 10f, 21f, 21f, 3f, 21f, 3f, 10f)
                    outline(color, 9f, 21f, 9f, 14f, 15f, 14f, 15f, 21f)
                }
                DashboardGlyph.CARD -> {
                    box(color, 3f, 5f, 18f, 14f)
                    outline(color, 3f, 10f, 21f, 10f)
                    outline(color, 7f, 15f, 11f, 15f)
                }
                DashboardGlyph.WALLET -> {
                    box(color, 3f, 5f, 18f, 15f)
                    outline(color, 21f, 11f, 15f, 11f, 15f, 16f, 21f, 16f)
                }
                DashboardGlyph.CALENDAR -> {
                    box(color, 3f, 5f, 18f, 16f)
                    outline(color, 3f, 10f, 21f, 10f)
                    outline(color, 8f, 3f, 8f, 7f)
                    outline(color, 16f, 3f, 16f, 7f)
                    outline(color, 9f, 15f, 11f, 17f, 15f, 13f)
                }
                DashboardGlyph.CHART -> {
                    outline(color, 3f, 21f, 21f, 21f)
                    outline(color, 6f, 17f, 6f, 12f)
                    outline(color, 12f, 17f, 12f, 8f)
                    outline(color, 18f, 17f, 18f, 4f)
                }
                DashboardGlyph.SETTINGS -> {
                    outline(color, 10f, 3f, 14f, 3f, 15f, 6f, 18f, 6f, 20f, 9f, 18f, 12f,
                        20f, 15f, 18f, 18f, 15f, 18f, 14f, 21f, 10f, 21f, 9f, 18f, 6f, 18f,
                        4f, 15f, 6f, 12f, 4f, 9f, 6f, 6f, 9f, 6f, 10f, 3f)
                    drawCircle(color, radius = 3f, center = Offset(12f, 12f), style = Stroke(1.7f))
                }
                DashboardGlyph.ADD -> {
                    outline(color, 12f, 4f, 12f, 20f)
                    outline(color, 4f, 12f, 20f, 12f)
                }
                DashboardGlyph.ARROW -> outline(color, 9f, 6f, 15f, 12f, 9f, 18f)
                DashboardGlyph.BACK -> outline(color, 15f, 6f, 9f, 12f, 15f, 18f)
                DashboardGlyph.MORE -> {
                    drawCircle(color, radius = 1.6f, center = Offset(12f, 6f))
                    drawCircle(color, radius = 1.6f, center = Offset(12f, 12f))
                    drawCircle(color, radius = 1.6f, center = Offset(12f, 18f))
                }
                DashboardGlyph.SPARKLE -> outline(
                    color, 12f, 3f, 14.5f, 9.5f, 21f, 12f, 14.5f, 14.5f, 12f, 21f,
                    9.5f, 14.5f, 3f, 12f, 9.5f, 9.5f, 12f, 3f
                )
                DashboardGlyph.SAVINGS -> {
                    val bulb = Path().apply {
                        moveTo(9f, 17f)
                        cubicTo(9f, 14.5f, 5.5f, 14f, 5.5f, 9.5f)
                        cubicTo(5.5f, 5.9f, 8.4f, 3f, 12f, 3f)
                        cubicTo(15.6f, 3f, 18.5f, 5.9f, 18.5f, 9.5f)
                        cubicTo(18.5f, 14f, 15f, 14.5f, 15f, 17f)
                    }
                    drawPath(bulb, color, style = Stroke(1.8f, cap = StrokeCap.Round))
                    outline(color, 9.5f, 21f, 14.5f, 21f)
                }
            }
        }
    }
}

private fun DrawScope.outline(color: Color, vararg points: Float) {
    val path = Path().apply {
        moveTo(points[0], points[1])
        for (i in 2 until points.size step 2) lineTo(points[i], points[i + 1])
    }
    drawPath(path, color, style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.box(color: Color, x: Float, y: Float, width: Float, height: Float) {
    drawRoundRect(
        color, Offset(x, y), Size(width, height), CornerRadius(2f),
        style = Stroke(1.8f)
    )
}
