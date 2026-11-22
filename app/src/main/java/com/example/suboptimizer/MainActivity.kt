package com.example.suboptimizer

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.suboptimizer.ui.theme.SubOptimizerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun subscriptionCandidate(packageName: String): String? {
    return when (packageName) {
        "com.google.android.youtube" -> "YouTube"
        "com.netflix.mediaclient" -> "Netflix"
        "net.cj.cjhv.gs.tving" -> "TVING"
        "com.spotify.music" -> "Spotify"
        "com.openai.chatgpt" -> "ChatGPT"
        else -> null
    }
}

class MainActivity : ComponentActivity() {
    private var showSubscriptions by mutableStateOf(false)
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
                var showMobilePlan by rememberSaveable { mutableStateOf(false) }

                // [추가] ai 분석 화면 표시 상태
                var showUsageAnalysis by rememberSaveable {
                    mutableStateOf(false)
                }

                if (showMobilePlan) {
                    MobilePlanScreen(onBack = { showMobilePlan = false })
                    return@SubOptimizerTheme
                }

                // [추가] ai 분석 화면으로 이동
                if (showUsageAnalysis) {
                    UsageAnalysisScreen(
                        onBack = { showUsageAnalysis = false }
                    )
                    return@SubOptimizerTheme
                }
                val currentUsage = usageState
                val snapshot = (currentUsage as? UsageQueryState.Available)?.snapshot
                val loading = currentUsage == UsageQueryState.Loading
                if (showSubscriptions) {
                    SubscriptionScreen(
                        onBack = { showSubscriptions = false },
                        usageState = currentUsage,
                        onRefreshUsage = { refreshUsage() }
                    )
                    return@SubOptimizerTheme
                }
                Scaffold(
                    modifier = Modifier.fillMaxSize()
                ) { innerPadding ->
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(horizontal = 20.dp),
                        contentPadding = PaddingValues(vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Text(
                                "SubOptimizer",
                                style = MaterialTheme.typography.headlineMedium
                            )
                        }

                        if (snapshot != null) {
                            item { Text("사용 기록 접근: 허용됨") }
                        }

                        item {
                            Text(
                                "등록한 결제일 3일 전·1일 전·당일에 안내합니다. " +
                                    "실제 청구 여부는 확인하지 않습니다. " +
                                    "Android의 백그라운드 실행 제한으로 알림이 늦거나 누락될 수 있습니다. " +
                                    "안내일이 지나면 해당 알림은 건너뜁니다."
                            )
                            reminderBlockedReason?.let { reason ->
                                Text(reason)
                                OutlinedButton(onClick = { openReminderSettings() }) {
                                    Text("결제 안내 알림 설정")
                                }
                            }
                        }

                        item {
                            Button(
                                onClick = { showSubscriptions = true }
                            ) {
                                Text("구독 관리")
                            }
                            OutlinedButton(onClick = { showMobilePlan = true }) {
                                Text("통신사·요금제")
                            }
                            // [추가] ai 분석 메뉴
                            OutlinedButton(
                                onClick = { showUsageAnalysis = true }
                            ) {
                                Text("AI 맞춤 분석")
                            }
                            OutlinedButton(
                                onClick = {
                                    PaymentReminder.createChannel(
                                        this@MainActivity
                                    )

                                    if (
                                        Build.VERSION.SDK_INT >=
                                        Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(
                                            this@MainActivity,
                                            Manifest.permission.POST_NOTIFICATIONS
                                        ) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        notificationPermissionLauncher.launch(
                                            Manifest.permission.POST_NOTIFICATIONS
                                        )
                                    } else {
                                        Toast.makeText(
                                            this@MainActivity,
                                            "알림 테스트 버튼으로 표시 여부를 확인하세요.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            ) {
                                Text("알림 권한 요청")
                            }

                            OutlinedButton(
                                onClick = {
                                    val result =
                                        PaymentReminder.showTestNotification(
                                            this@MainActivity
                                        )

                                    Toast.makeText(
                                        this@MainActivity,
                                        result,
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            ) {
                                Text("테스트 알림 보내기")
                            }

                            OutlinedButton(
                                onClick = {
                                    schedulePaymentReminderTest(
                                        this@MainActivity
                                    )

                                    Toast.makeText(
                                        this@MainActivity,
                                        "1분 뒤 테스트를 예약했습니다. 홈으로 이동하세요.",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                            ) {
                                Text("1분 뒤 백그라운드 알림 테스트")
                            }

                            Button(onClick = { openUsageSettings() }) {
                                Text("사용 기록 접근 설정")
                            }

                            OutlinedButton(
                                onClick = { refreshUsage() },
                                enabled = !loading
                            ) {
                                Text("새로고침")
                            }
                        }

                        if (currentUsage == UsageQueryState.AccessDenied) {
                            item {
                                Text(
                                    "설정에서 SubOptimizer의 " +
                                            "사용 기록 접근을 허용해 주세요."
                                )
                            }
                        }

                        if (loading) {
                            item {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text("사용 기록을 조회하고 있습니다.")
                            }
                        }

                        usageSettingsError?.let { message ->
                            item { Text(message, color = MaterialTheme.colorScheme.error) }
                        }

                        if (currentUsage is UsageQueryState.Failed) {
                            item {
                                Text(
                                    "조회 실패: ${currentUsage.message}",
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        if (snapshot != null) {
                            item {
                                val window = snapshot.window
                                Text(window.formatRange(window.todayStartMillis))
                                Text("오늘 전면 사용 기록이 조회된 앱: ${snapshot.todayApps.size}개")
                            }

                            if (snapshot.todayApps.isEmpty()) {
                                item { Text("오늘 조회된 전면 사용 기록이 없습니다.") }
                            }
                        }

                        items(
                            items = snapshot?.todayApps.orEmpty(),
                            key = { it.packageName }
                        ) { app ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement =
                                        Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        app.name,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    val candidate =
                                        subscriptionCandidate(app.packageName)

                                    if (candidate != null) {
                                        Text(
                                            text = "구독 서비스 후보 · $candidate",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        app.packageName,
                                        style = MaterialTheme.typography.bodySmall
                                    )

                                    Text(formatUsageDuration(app.milliseconds))
                                }
                            }
                        }

                        item {
                            Text(
                                "이 기기의 Android 사용 기록입니다. " +
                                        "오늘 자정부터 조회 시점까지의 전면 활성 시간을 " +
                                        "계산하며, 백그라운드 재생이나 서비스 계정 전체 " +
                                        "이용량은 측정하지 않습니다.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        item {
                            Text(
                                "Android 기록 누락·보관 기간·다중 창 등에 따라 " +
                                        "차이가 날 수 있습니다. 앱 이름을 확인할 수 " +
                                        "없으면 패키지명을 표시합니다.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPaymentReminders()
        refreshUsage()
    }

    private fun refreshPaymentReminders() {
        PaymentReminder.createChannel(this)
        reminderBlockedReason = PaymentReminder.blockedReason(this)
        if (reminderBlockedReason == null) checkRegisteredPaymentReminders(this)
    }

    private fun openReminderSettings() {
        val intent = if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_CHANNEL_ID, PaymentReminder.CHANNEL_ID)
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        }
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "기기 설정에서 SubOptimizer 알림을 확인해 주세요.", Toast.LENGTH_LONG).show()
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
            usageState = withContext(Dispatchers.IO) { usageReader.read() }
        }
    }
}
