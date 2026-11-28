package com.example.suboptimizer

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.example.suboptimizer.ui.theme.SubOptimizerTheme
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var today by mutableStateOf(LocalDate.now())
    private var zone by mutableStateOf(ZoneId.systemDefault())
    private var notificationAccessGranted by mutableStateOf(false)
    private var appNotificationsEnabled by mutableStateOf(false)
    private var coupangSettingsMessage by mutableStateOf<String?>(null)
    private var savingCoupangSettings by mutableStateOf(false)
    private val coupangStore by lazy { CoupangOrderStore(applicationContext) }
    private val subscriptionDiscoveryStore by lazy { SubscriptionDiscoveryStore(applicationContext) }
    private var discoveryWriting by mutableStateOf(false)
    private val naverRewardStore by lazy { NaverRewardStore(applicationContext) }
    private val spotifyPlaybackStore by lazy { PlaybackStore(applicationContext, CatalogService.SPOTIFY) }
    private val milliePlaybackStore by lazy { PlaybackStore(applicationContext, CatalogService.MILLIE) }
    private val myBoxStore by lazy { MyBoxStore(applicationContext) }
    private val subscriptionStore by lazy { SubscriptionStore(applicationContext) }
    private val usageHistoryStore by lazy { UsageHistoryStore(applicationContext) }
    private var usageHistory by mutableStateOf<Map<String, List<ObservedUsageDay>>>(emptyMap())
    private var usageHistoryError by mutableStateOf(false)
    private var usageState by mutableStateOf<UsageQueryState>(UsageQueryState.Loading)
    private var usageSettingsError by mutableStateOf<String?>(null)
    private val usageReader by lazy { DeviceUsageReader(applicationContext) }
    private var refreshJob: Job? = null
    private var reminderBlockedReason by mutableStateOf<String?>(null)

    private val notificationPermissionLauncher =
        registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            refreshPaymentReminders()
            val message = if (granted) {
                "알림 권한이 허용되었습니다."
            } else {
                "알림 권한이 허용되지 않았습니다."
            }

            Toast.makeText(
                this,
                message,
                Toast.LENGTH_SHORT
            ).show()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ensureRegisteredPaymentReminderSchedule(this)

        setContent {
            SubOptimizerTheme {
                var page by rememberSaveable { mutableStateOf(DashboardPage.HOME) }
                var openRegistration by rememberSaveable { mutableStateOf(false) }
                var initialDiscovery by rememberSaveable(stateSaver = discoveryChargeSaver) {
                    mutableStateOf<DetectedSubscriptionCharge?>(null)
                }
                var detailSubscriptionId by rememberSaveable { mutableStateOf<String?>(null) }
                var detailBackPage by rememberSaveable { mutableStateOf(DashboardPage.SUBSCRIPTIONS) }
                var mobilePlanBackPage by rememberSaveable { mutableStateOf(DashboardPage.SETTINGS) }
                var calendarEpochDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
                var subscriptionCalendarEpochDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
                val subscriptionListState = rememberLazyListState()
                var subscriptionWriteInProgress by remember { mutableStateOf(false) }
                DisposableEffect(Unit) {
                    val receiver = object : BroadcastReceiver() {
                        override fun onReceive(context: Context, intent: Intent) {
                            val currentZone = ZoneId.systemDefault()
                            val currentDate = LocalDate.now(currentZone)
                            val windowChanged = today != currentDate || zone != currentZone
                            today = currentDate
                            zone = currentZone
                            if ((windowChanged || intent.action == Intent.ACTION_TIME_CHANGED) &&
                                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                            ) {
                                refreshUsage()
                            }
                        }
                    }
                    val dateChanges = IntentFilter().apply {
                        addAction(Intent.ACTION_DATE_CHANGED)
                        addAction(Intent.ACTION_TIME_CHANGED)
                        addAction(Intent.ACTION_TIMEZONE_CHANGED)
                    }
                    ContextCompat.registerReceiver(
                        this@MainActivity, receiver, dateChanges, ContextCompat.RECEIVER_NOT_EXPORTED
                    )
                    onDispose { unregisterReceiver(receiver) }
                }
                var loadAttempt by remember { mutableIntStateOf(0) }
                val store = subscriptionStore
                val subscriptions by produceState<SavedSubscriptions>(
                    SavedSubscriptions.Loading, store, loadAttempt
                ) {
                    value = SavedSubscriptions.Loading
                    try {
                        store.subscriptions.collect { value = SavedSubscriptions.Loaded(it) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        value = SavedSubscriptions.Failed(
                            "등록한 구독을 불러오지 못했습니다. " +
                                (error.message ?: "다시 시도해 주세요.")
                        )
                    }
                }
                val coupangSnapshot by produceState<CoupangOrderSnapshot?>(null) {
                    try {
                        coupangStore.snapshot.collect { value = it }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        coupangSettingsMessage = "쿠팡 주문 집계 정보를 불러오지 못했어요."
                    }
                }
                val coupangConnected by CoupangNotificationListener.connected.collectAsState()
                var discoveryLoadFailed by remember { mutableStateOf(false) }
                val discovery by produceState<SubscriptionDiscoverySnapshot?>(null) {
                    try {
                        subscriptionDiscoveryStore.snapshot.collect { value = it }
                    } catch (_: IOException) {
                        value = null
                        discoveryLoadFailed = true
                    }
                }
                val coupangMonitoring = CoupangMonitoring(coupangSnapshot, notificationAccessGranted, coupangConnected, today, zone)
                val decline = remember(coupangMonitoring) {
                    coupangOrderDecline(coupangMonitoring.activeSince, coupangSnapshot?.orders.orEmpty(), today, zone)
                }
                val usageSummaries = remember(usageHistory, today, zone) {
                    CatalogService.entries.filter { it.hasWeeklyUsage }.mapNotNull { service ->
                        val history = service.app?.packageName?.let(usageHistory::get) ?: return@mapNotNull null
                        service to weeklyUsageSummary(history, today, zone, detectDecline = service.supportsUsageReview)
                    }.toMap()
                }
                val usageWindow = (usageState as? UsageQueryState.Available)?.snapshot?.window
                val homeForegroundHistory = usageHistory.takeIf {
                    !usageHistoryError && usageWindow != null && usageWindow.zone == zone && usageWindow.dates.last() == today
                }

                fun closeDetail() {
                    detailSubscriptionId = null
                    page = detailBackPage
                }

                fun openDetail(id: String, backPage: DashboardPage) {
                    openRegistration = false
                    detailBackPage = backPage
                    detailSubscriptionId = id
                    page = DashboardPage.SUBSCRIPTIONS
                    if (usageState != UsageQueryState.Loading) refreshUsage()
                }

                BackHandler(page != DashboardPage.HOME && page != DashboardPage.MOBILE_PLAN) {
                    if (!subscriptionWriteInProgress) {
                        if (detailSubscriptionId != null) closeDetail()
                        else page = DashboardPage.HOME
                    }
                }
                val showsTabs = detailSubscriptionId == null && (
                    page == DashboardPage.HOME || page == DashboardPage.ANALYSIS || page == DashboardPage.RECOMMENDATIONS ||
                        (page == DashboardPage.SUBSCRIPTIONS && !openRegistration)
                )
                val colors = dashboardColors()
                Scaffold(
                    containerColor = colors.background,
                    bottomBar = {
                        if (showsTabs) {
                            DashboardNavigation(page, enabled = !subscriptionWriteInProgress) { target ->
                                if (!subscriptionWriteInProgress && page != target) {
                                    openRegistration = false
                                    initialDiscovery = null
                                    if (target == DashboardPage.SUBSCRIPTIONS) subscriptionListState.requestScrollToItem(0)
                                    page = target
                                }
                            }
                        }
                    }
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                        when (page) {
                            DashboardPage.HOME -> {
                                val insights = rememberHomeInsights(
                                    records = (subscriptions as? SavedSubscriptions.Loaded)?.records.orEmpty(),
                                    store = store,
                                    foregroundHistory = homeForegroundHistory,
                                    spotifyStore = spotifyPlaybackStore,
                                    millieStore = milliePlaybackStore,
                                    myBoxStore = myBoxStore,
                                    notificationAccess = notificationAccessGranted,
                                    today = today,
                                    zone = zone
                                )
                                HomeScreen(
                                    state = subscriptions,
                                    today = today,
                                    coupangDecline = decline,
                                    insights = insights,
                                    onUsageInsightShown = { subscription ->
                                        val shownOn = today
                                        lifecycleScope.launch {
                                            try {
                                                store.recordUsageInsightShown(subscription, shownOn)
                                            } catch (_: IOException) {
                                                // Keep the last saved preference if persistence is unavailable.
                                            }
                                        }
                                    },
                                    onOpenSubscription = { openDetail(it, DashboardPage.HOME) },
                                    onReceiptGuide = ::openCoupangReceiptGuide,
                                    onAdd = {
                                        openRegistration = true
                                        subscriptionListState.requestScrollToItem(0)
                                        page = DashboardPage.SUBSCRIPTIONS
                                    },
                                    onSettings = { page = DashboardPage.SETTINGS },
                                    onSubscriptions = {
                                        openRegistration = false
                                        subscriptionListState.requestScrollToItem(0)
                                        page = DashboardPage.SUBSCRIPTIONS
                                    },
                                    onCalendar = {
                                        calendarEpochDay = today.toEpochDay()
                                        page = DashboardPage.PAYMENT_CALENDAR
                                    },
                                    onAnalysis = { page = DashboardPage.ANALYSIS },
                                    onRetry = { loadAttempt++ },
                                    discovery = discovery,
                                    discoveryHasAccess = notificationAccessGranted,
                                    discoveryWriting = discoveryWriting,
                                    onRegisterDiscovery = { charge ->
                                        initialDiscovery = charge
                                        openRegistration = true
                                        subscriptionListState.requestScrollToItem(0)
                                        page = DashboardPage.SUBSCRIPTIONS
                                    },
                                    onDismissDiscovery = ::dismissDiscoveryCharge,
                                    onSnoozeDiscovery = ::snoozeDiscoveryCharge
                                )
                            }
                            DashboardPage.PAYMENT_CALENDAR -> PaymentCalendarScreen(
                                subscriptions = subscriptions,
                                today = today,
                                selectedDate = LocalDate.ofEpochDay(calendarEpochDay),
                                onSelectDate = { calendarEpochDay = it.toEpochDay() },
                                onOpenSubscription = { openDetail(it, DashboardPage.PAYMENT_CALENDAR) },
                                onBack = { page = DashboardPage.HOME },
                                onRetry = { loadAttempt++ }
                            )
                            DashboardPage.SUBSCRIPTIONS -> {
                                val id = detailSubscriptionId
                                if (id == null) {
                                    SubscriptionScreen(
                                        onBack = {
                                            openRegistration = false
                                            initialDiscovery = null
                                            page = DashboardPage.HOME
                                        },
                                        onOpenDetail = { openDetail(it, DashboardPage.SUBSCRIPTIONS) },
                                        onOpenAnalysis = { page = DashboardPage.ANALYSIS },
                                        initiallyShowRegistration = openRegistration,
                                        onRegistrationVisibilityChanged = { visible ->
                                            openRegistration = visible
                                            if (!visible) initialDiscovery = null
                                        },
                                        onWriteInProgressChanged = { subscriptionWriteInProgress = it },
                                        today = today,
                                        calendarDate = LocalDate.ofEpochDay(subscriptionCalendarEpochDay),
                                        onSelectCalendarDate = { subscriptionCalendarEpochDay = it.toEpochDay() },
                                        listState = subscriptionListState,
                                        store = store,
                                        savedSubscriptions = subscriptions,
                                        onRetrySubscriptions = { loadAttempt++ },
                                        initialDiscovery = initialDiscovery,
                                        onDiscoveryRegistered = ::dismissDiscoveryCharge,
                                        discoverySnapshot = discovery,
                                        discoveryWriting = discoveryWriting,
                                        onDismissDiscovery = ::dismissDiscoveryCharge,
                                        onSnoozeDiscovery = ::snoozeDiscoveryCharge
                                    )
                                } else {
                                    SubscriptionDetailScreen(
                                        subscriptionId = id,
                                        store = store,
                                        savedSubscriptions = subscriptions,
                                        usageState = usageState,
                                        usageSettingsError = usageSettingsError,
                                        today = today,
                                        coupangMonitoring = coupangMonitoring,
                                        usageSummaries = usageSummaries,
                                        historyByPackage = usageHistory,
                                        usageHistoryError = usageHistoryError,
                                        playbackCard = { service ->
                                            val playbackStore = remember(service) {
                                                when (service) {
                                                    CatalogService.SPOTIFY -> spotifyPlaybackStore
                                                    CatalogService.MILLIE -> milliePlaybackStore
                                                    else -> PlaybackStore(applicationContext, service)
                                                }
                                            }
                                            PlaybackCard(playbackStore, notificationAccessGranted, today, ::openNotificationAccessFromDetail)
                                        },
                                        naverRewardCard = {
                                            NaverRewardCard(naverRewardStore, notificationAccessGranted, today, zone) {
                                                openNotificationAccessFromDetail()
                                            }
                                        },
                                        myBoxStorageCard = { subscription ->
                                            MyBoxStorageCard(myBoxStore, today, subscription = subscription)
                                        },
                                        onOpenCoupangSettings = {
                                            detailSubscriptionId = null
                                            page = DashboardPage.SETTINGS
                                        },
                                        onBack = ::closeDetail,
                                        onWriteInProgressChanged = { subscriptionWriteInProgress = it },
                                        onRefreshUsage = ::refreshUsage,
                                        onOpenUsageSettings = ::openUsageSettings,
                                        onRetrySubscriptions = { loadAttempt++ }
                                    )
                                }
                            }
                            DashboardPage.ANALYSIS -> UsageAnalysisScreen(
                                usageState = usageState,
                                subscriptions = subscriptions,
                                settingsError = usageSettingsError,
                                onRefresh = ::refreshUsage,
                                onOpenAccessSettings = ::openUsageSettings,
                                onRetrySubscriptions = { loadAttempt++ },
                                historyByPackage = usageHistory,
                                usageHistoryError = usageHistoryError
                            )
                            DashboardPage.RECOMMENDATIONS -> SavingsRecommendationScreen(
                                subscriptions = subscriptions,
                                usageState = usageState,
                                onOpenMobilePlan = {
                                    mobilePlanBackPage = DashboardPage.RECOMMENDATIONS
                                    page = DashboardPage.MOBILE_PLAN
                                },
                                onRetrySubscriptions = { loadAttempt++ }
                            )
                            DashboardPage.SETTINGS -> SettingsScreen(
                                coupangMonitoring = coupangMonitoring,
                                discovery = discovery,
                                discoveryLoadFailed = discoveryLoadFailed,
                                onBack = { page = DashboardPage.HOME },
                                onOpenMobilePlan = {
                                    mobilePlanBackPage = DashboardPage.SETTINGS
                                    page = DashboardPage.MOBILE_PLAN
                                }
                            )
                            DashboardPage.MOBILE_PLAN -> MobilePlanScreen(
                                onBack = { page = mobilePlanBackPage }
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun SettingsScreen(
        coupangMonitoring: CoupangMonitoring,
        discovery: SubscriptionDiscoverySnapshot?,
        discoveryLoadFailed: Boolean,
        onBack: () -> Unit,
        onOpenMobilePlan: () -> Unit
    ) {
        val colors = dashboardColors()
        val listenerActive by CoupangNotificationListener.listenerActive.collectAsState()
        val hasMyBoxData by produceState(false) {
            try {
                myBoxStore.storage.collect { value = it.connected || it.manual != null }
            } catch (_: IOException) {
                value = false
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { DashboardPageHeader("설정", onBack = onBack) }
            item {
                Surface(
                    onClick = onOpenMobilePlan,
                    color = colors.surface,
                    shape = MaterialTheme.shapes.large
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconBadge(DashboardGlyph.CARD, colors, 42)
                        Text(
                            "통신사·요금제",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium
                        )
                        DashboardIcon(DashboardGlyph.ARROW, colors.accent)
                    }
                }
            }
            item {
                DashboardCard {
                    Text("앱 권한 관리", style = MaterialTheme.typography.titleLarge)
                    SettingsPermission(
                        title = "사용 기록 접근",
                        status = when (usageState) {
                            UsageQueryState.Loading -> "확인 중"
                            UsageQueryState.AccessDenied -> "허용 안 됨"
                            is UsageQueryState.Available -> "허용됨"
                            is UsageQueryState.Failed -> "조회 실패"
                        },
                        action = "설정 열기",
                        onAction = ::openUsageSettings
                    )
                    usageSettingsError?.let { Text(it, color = colors.urgent) }
                    HorizontalDivider()
                    SettingsPermission(
                        title = "앱 알림 보내기",
                        status = if (appNotificationsEnabled) "허용됨" else "허용 안 됨",
                        action = if (appNotificationsEnabled) "설정 열기" else "권한 요청",
                        onAction = if (appNotificationsEnabled) ::openAppNotificationSettings else ::requestNotificationPermission
                    )
                    HorizontalDivider()
                    SettingsPermission(
                        title = "다른 앱의 알림 접근",
                        status = if (notificationAccessGranted) "허용됨" else "허용 안 됨",
                        action = "설정 열기",
                        onAction = ::openNotificationAccessFromDetail
                    )
                }
            }
            item { Text("알림 및 자동 집계", style = MaterialTheme.typography.titleMedium, color = colors.text) }
            item {
                SubscriptionDiscoverySettingsCard(
                    snapshot = discovery,
                    loadFailed = discoveryLoadFailed,
                    hasAccess = notificationAccessGranted,
                    listenerActive = listenerActive,
                    writing = discoveryWriting,
                    onSetEnabled = { enabled ->
                        updateDiscovery { subscriptionDiscoveryStore.setEnabled(enabled) }
                    },
                    onOpenAccess = ::openNotificationAccessFromDetail,
                    onClearHistory = { updateDiscovery { subscriptionDiscoveryStore.clearHistory() } }
                )
            }
            item {
                CoupangOrderSettingsCard(
                    monitoring = coupangMonitoring,
                    message = coupangSettingsMessage,
                    writing = savingCoupangSettings,
                    onSetEnabled = { enabled ->
                        updateCoupangSettings { coupangStore.setEnabled(enabled, observationStartIfConnected()) }
                    },
                    onOpenAccess = {
                        if (!openNotificationListenerSettings()) {
                            coupangSettingsMessage = "기기에서 알림 접근 설정을 열 수 없어요."
                        }
                    },
                    onClearHistory = {
                        updateCoupangSettings { coupangStore.clearHistory(observationStartIfConnected()) }
                    }
                )
            }
            item {
                DashboardCard {
                    Text("결제 알림", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "등록한 결제일 3일 전·1일 전·당일에 안내합니다. " +
                            "Android의 백그라운드 실행 제한으로 늦거나 누락될 수 있으며, " +
                            "실제 청구 여부는 확인하지 않습니다. 안내일이 지나면 알림을 건너뜁니다.",
                        color = colors.muted,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    reminderBlockedReason?.let { Text(it, color = colors.urgent) }
                    FilledTonalButton(onClick = ::openReminderSettings, modifier = Modifier.fillMaxWidth()) {
                        Text("결제 안내 알림 설정")
                    }
                }
            }
            if (hasMyBoxData) {
                item { Text("연결 데이터", style = MaterialTheme.typography.titleMedium, color = colors.text) }
                item { MyBoxStorageCard(myBoxStore, today, refreshOnOpen = false) }
            }
            item {
                DashboardCard {
                    Text("알림 테스트", style = MaterialTheme.typography.titleLarge)
                    OutlinedButton(
                        onClick = {
                            Toast.makeText(
                                this@MainActivity, PaymentReminder.showTestNotification(this@MainActivity),
                                Toast.LENGTH_LONG
                            ).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("테스트 알림 보내기") }
                    OutlinedButton(
                        onClick = {
                            schedulePaymentReminderTest(this@MainActivity)
                            Toast.makeText(
                                this@MainActivity, "1분 뒤 테스트를 예약했습니다. 홈으로 이동하세요.",
                                Toast.LENGTH_LONG
                            ).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("1분 뒤 백그라운드 알림 테스트") }
                }
            }
        }
    }

    @Composable
    private fun SettingsPermission(title: String, status: String, action: String, onAction: () -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(status, color = dashboardColors().muted, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = onAction) { Text(action) }
        }
    }

    private fun requestNotificationPermission() {
        PaymentReminder.createChannel(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openAppNotificationSettings()
        }
    }

    override fun onResume() {
        super.onResume()
        val currentZone = ZoneId.systemDefault()
        today = LocalDate.now(currentZone)
        zone = currentZone
        notificationAccessGranted = hasNotificationListenerAccess(this)
        refreshPaymentReminders()
        refreshUsage()
    }

    private fun observationStartIfConnected(): Long? =
        System.currentTimeMillis().takeIf {
            hasNotificationListenerAccess(this) && CoupangNotificationListener.isBound
        }

    private fun dismissDiscoveryCharge(charge: DetectedSubscriptionCharge) =
        updateDiscovery { subscriptionDiscoveryStore.dismiss(charge) }

    private fun snoozeDiscoveryCharge(charge: DetectedSubscriptionCharge) =
        updateDiscovery { subscriptionDiscoveryStore.snooze(charge) }

    private fun updateDiscovery(update: suspend () -> Unit) {
        if (discoveryWriting) return
        discoveryWriting = true
        lifecycleScope.launch {
            try {
                update()
            } catch (_: IOException) {
                Toast.makeText(this@MainActivity, "구독 결제 기록을 변경하지 못했어요.", Toast.LENGTH_SHORT).show()
            } finally {
                discoveryWriting = false
            }
        }
    }

    private fun updateCoupangSettings(update: suspend () -> Unit) {
        if (savingCoupangSettings) return
        savingCoupangSettings = true
        coupangSettingsMessage = null
        lifecycleScope.launch {
            try {
                update()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                coupangSettingsMessage = "쿠팡 주문 집계 설정을 저장하지 못했어요."
            } finally {
                savingCoupangSettings = false
            }
        }
    }

    private fun openNotificationListenerSettings(): Boolean =
        try {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }

    private fun openNotificationAccessFromDetail() {
        if (!openNotificationListenerSettings()) {
            Toast.makeText(this, "알림 접근 설정을 열 수 없어요.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openCoupangReceiptGuide() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://news.coupang.com/archives/64381/")))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "영수증 안내를 열 수 없어요.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshPaymentReminders() {
        PaymentReminder.createChannel(this)
        appNotificationsEnabled = NotificationManagerCompat.from(this).areNotificationsEnabled()
        reminderBlockedReason = PaymentReminder.blockedReason(this)
        if (reminderBlockedReason == null) checkRegisteredPaymentReminders(this)
    }

    private fun openReminderSettings() {
        if (!appNotificationsEnabled) return openAppNotificationSettings()
        showNotificationSettings(
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_CHANNEL_ID, PaymentReminder.CHANNEL_ID)
        )
    }

    private fun openAppNotificationSettings() = showNotificationSettings(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS))

    private fun showNotificationSettings(intent: Intent) {
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                this,
                "기기 설정에서 ${getString(R.string.app_name)} 알림을 확인해 주세요.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun openUsageSettings() {
        usageSettingsError = null
        try {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            usageSettingsError = "사용 기록 접근 설정을 열 수 없습니다."
        }
    }

    private fun refreshUsage() {
        refreshJob?.cancel()
        usageSettingsError = null
        usageState = UsageQueryState.Loading
        refreshJob = lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { usageReader.read() }
            usageHistoryError = false
            usageHistory = if (result is UsageQueryState.Available) {
                try {
                    withContext(Dispatchers.IO) {
                        val linkedPackages = subscriptionStore.subscriptions.first()
                            .mapNotNull { it.appPackageName?.takeIf(String::isNotBlank) }
                            .toSet()
                        val devicePackages = findLaunchableApps(applicationContext).map { it.packageName }
                        usageHistoryStore.record(result.snapshot, linkedPackages + devicePackages)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    usageHistoryError = true
                    emptyMap()
                }
            } else {
                emptyMap()
            }
            usageState = result
        }
    }
}
