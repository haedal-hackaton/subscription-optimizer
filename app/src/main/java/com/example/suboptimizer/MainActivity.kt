package com.example.suboptimizer

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.example.suboptimizer.ui.theme.SubOptimizerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

data class AppUsage(
    val name: String,
    val packageName: String,
    val milliseconds: Long
)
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
    private var accessAllowed by mutableStateOf(false)
    private var loading by mutableStateOf(false)
    private var usageList by mutableStateOf<List<AppUsage>>(emptyList())
    private var errorMessage by mutableStateOf<String?>(null)
    private var queryTime by mutableStateOf("")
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
                if (showSubscriptions) {
                    SubscriptionScreen(
                        onBack = { showSubscriptions = false },
                        usageList = usageList,
                        usageAccessAllowed = accessAllowed,
                        usageLoading = loading,
                        usageError = errorMessage,
                        usageQueryTime = queryTime,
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

                        item {
                            Text(
                                if (accessAllowed) {
                                    "사용 기록 접근: 허용됨"
                                } else {
                                    "사용 기록 접근: 허용되지 않음"
                                }
                            )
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

                        if (!accessAllowed) {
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

                        errorMessage?.let { message ->
                            item {
                                Text(
                                    message,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        if (queryTime.isNotEmpty()) {
                            item {
                                Text(queryTime)
                                Text("오늘 사용한 앱: ${usageList.size}개")
                            }

                            if (usageList.isEmpty()) {
                                item {
                                    Text(
                                        "조회된 기록이 없습니다. 다른 앱을 " +
                                                "30초 이상 사용한 뒤 새로고침하세요."
                                    )
                                }
                            }
                        }

                        items(
                            items = usageList,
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

                                    val seconds = app.milliseconds / 1000

                                    Text(
                                        "${seconds / 3600}시간 " +
                                                "${seconds % 3600 / 60}분 " +
                                                "${seconds % 60}초"
                                    )
                                }
                            }
                        }

                        item {
                            Text(
                                "이 가상 휴대폰의 실제 사용 기록입니다. " +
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

    private fun hasUsageAccess(): Boolean {
        val appOps = getSystemService(AppOpsManager::class.java)
            ?: return false

        return appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    private fun openUsageSettings() {
        errorMessage = null

        try {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            errorMessage = "사용 기록 접근 설정을 열 수 없습니다."
        }
    }

    private fun refreshUsage() {
        refreshJob?.cancel()

        refreshJob = lifecycleScope.launch {
            accessAllowed = hasUsageAccess()
            usageList = emptyList()
            queryTime = ""
            errorMessage = null
            loading = accessAllowed

            if (!accessAllowed) return@launch

            try {
                val end = System.currentTimeMillis()
                val zone = ZoneId.systemDefault()
                val start = Instant.ofEpochMilli(end)
                    .atZone(zone)
                    .toLocalDate()
                    .atStartOfDay(zone)
                    .toInstant()
                    .toEpochMilli()

                val result = withContext(Dispatchers.IO) {
                    readUsage(start, end)
                }

                accessAllowed = hasUsageAccess()

                if (accessAllowed) {
                    usageList = result

                    val formatter = DateTimeFormatter
                        .ofPattern("yyyy-MM-dd HH:mm:ss")
                        .withZone(zone)

                    queryTime =
                        "${formatter.format(Instant.ofEpochMilli(start))}\n" +
                                "~ ${formatter.format(Instant.ofEpochMilli(end))}"
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                accessAllowed = hasUsageAccess()
                errorMessage =
                    "조회 실패: ${error.message ?: "원인을 확인할 수 없습니다."}"
            } finally {
                loading = false
            }
        }
    }

    private fun readUsage(start: Long, end: Long): List<AppUsage> {
        check(hasUsageAccess()) {
            "사용 기록 접근 권한이 필요합니다."
        }

        val manager = getSystemService(UsageStatsManager::class.java)
            ?: error("사용 기록 서비스를 사용할 수 없습니다.")

        // 자정 전에 시작된 사용을 복원하기 위해 이전 기록도 읽습니다.
        // Android가 이미 삭제한 기록은 복원하거나 임의 추정하지 않습니다.
        val lookback = start - 7L * 24 * 60 * 60 * 1000
        val events = manager.queryEvents(lookback, end)
            ?: error("기기 잠금을 해제한 뒤 다시 시도해 주세요.")

        val active = mutableMapOf<String, MutableSet<String>>()
        val opened = mutableMapOf<String, Long>()
        val totals = mutableMapOf<String, Long>()

        fun closeSession(pkg: String, time: Long) {
            val from = opened.remove(pkg) ?: return
            val duration = (
                    minOf(time, end) - maxOf(from, start)
                    ).coerceAtLeast(0L)

            if (duration > 0) {
                totals[pkg] = (totals[pkg] ?: 0L) + duration
            }
        }

        val event = UsageEvents.Event()

        while (events.hasNextEvent()) {
            events.getNextEvent(event)

            val pkg = event.packageName.orEmpty()
            val activity = event.className.orEmpty()

            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (pkg.isNotEmpty()) {
                        val activities = active.getOrPut(pkg) {
                            mutableSetOf()
                        }

                        if (activities.isEmpty()) {
                            opened[pkg] = event.timeStamp
                        }

                        activities.add(activity)
                    }
                }

                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED -> {
                    val activities = active[pkg]

                    if (activities != null) {
                        activities.remove(activity)

                        if (activities.isEmpty()) {
                            closeSession(pkg, event.timeStamp)
                            active.remove(pkg)
                        }
                    }
                }

                UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                UsageEvents.Event.DEVICE_SHUTDOWN,
                UsageEvents.Event.DEVICE_STARTUP -> {
                    opened.keys.toList().forEach {
                        closeSession(it, event.timeStamp)
                    }
                    active.clear()
                }
            }
        }

        // 조회 시점에도 실행 중인 앱의 시간까지 포함합니다.
        opened.keys.toList().forEach {
            closeSession(it, end)
        }

        check(hasUsageAccess()) {
            "사용 기록 접근 권한이 해제되었습니다."
        }

        return totals.map { (pkg, duration) ->
            val appName = try {
                val info = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(info).toString()
            } catch (_: PackageManager.NameNotFoundException) {
                pkg
            }

            AppUsage(
                name = appName,
                packageName = pkg,
                milliseconds = duration
            )
        }.sortedByDescending { it.milliseconds }
    }
}