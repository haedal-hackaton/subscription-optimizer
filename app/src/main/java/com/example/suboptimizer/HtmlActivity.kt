package com.example.suboptimizer

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.util.Base64
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import java.io.ByteArrayOutputStream
import java.text.Collator
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class HtmlActivity : ComponentActivity() {

    private lateinit var webView: WebView
    private val usageReader by lazy { DeviceUsageReader(applicationContext) }
    private val iconCache = mutableMapOf<String, String>()
    private var pageLoaded = false

    private data class PeriodUsageData(
        val dates: List<LocalDate>,
        val dailyByPackage: Map<String, List<Long>>
    )

    private sealed interface PeriodUsageResult {
        data object AccessDenied : PeriodUsageResult
        data class Failed(val message: String) : PeriodUsageResult
        data class Available(val data: PeriodUsageData) : PeriodUsageResult
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ensureRegisteredPaymentReminderSchedule(this)

        webView = WebView(this).apply {
            setBackgroundColor(0xFFF5F7FC.toInt())
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true

            addJavascriptInterface(UsageBridge(), "SubOptimizerUsage")

            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    pageLoaded = true
                    refreshWebUsage()
                }
            }
        }

        val container = FrameLayout(this).apply {
            setBackgroundColor(0xFFF5F7FC.toInt())
            addView(webView)
        }

        ViewCompat.setOnApplyWindowInsetsListener(container) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }

        WindowCompat.getInsetsController(window, container).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }

        setContentView(container)
        webView.loadUrl("file:///android_asset/index.html")

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (!pageLoaded) {
                        finish()
                        return
                    }
                    webView.evaluateJavascript(
                        "typeof backInPreview === 'function' && backInPreview()"
                    ) { result ->
                        if (result != "true") {
                            finish()
                        }
                    }
                }
            }
        )
    }

    override fun onResume() {
        super.onResume()
        PaymentReminder.createChannel(this)
        if (PaymentReminder.blockedReason(this) == null) {
            checkRegisteredPaymentReminders(this)
        }
        if (pageLoaded) {
            refreshWebUsage()
        }
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.removeJavascriptInterface("SubOptimizerUsage")
            webView.destroy()
        }
        super.onDestroy()
    }

    private fun refreshWebUsage() {
        webView.evaluateJavascript(
            "if (typeof window.refreshDeviceLinks === 'function') window.refreshDeviceLinks();" +
                "if (typeof window.refreshPermissionStatus === 'function') window.refreshPermissionStatus();",
            null
        )
    }

    private fun replyToJs(id: Int, payload: JSONObject) {
        val json = payload.toString()
        runOnUiThread {
            if (!isDestroyed && ::webView.isInitialized) {
                webView.evaluateJavascript("window.receiveUsageReply($id, $json);", null)
            }
        }
    }

    private inner class UsageBridge {
        @JavascriptInterface
        fun request(id: Int, method: String, argsJson: String) {
            lifecycleScope.launch(Dispatchers.IO) {
                val reply = try {
                    val args = if (argsJson.isBlank()) JSONObject() else JSONObject(argsJson)
                    when (method) {
                        "usage" -> handleUsage(args)
                        "deviceUsage" -> handleDeviceUsage(args)
                        "apps" -> handleInstalledApps()
                        "labels" -> handleLabels(args)
                        "permissions" -> handlePermissions()
                        "settings" -> handleOpenUsageSettings()
                        "notificationSettings" -> handleOpenNotificationSettings()
                        else -> JSONObject().put("error", "지원하지 않는 요청입니다: $method")
                    }
                } catch (error: Exception) {
                    JSONObject().put("error", error.message ?: "기기 요청을 처리하지 못했어요.")
                }
                replyToJs(id, reply)
            }
        }
    }

    private fun isUsageAccessGranted(): Boolean {
        return runCatching {
            val appOps = getSystemService(AppOpsManager::class.java) ?: return false
            @Suppress("DEPRECATION")
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    packageName
                )
            } else {
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    packageName
                )
            }
            if (mode == AppOpsManager.MODE_DEFAULT) {
                checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                mode == AppOpsManager.MODE_ALLOWED
            }
        }.getOrDefault(false)
    }

    private suspend fun readPeriodUsage(dayCount: Int): PeriodUsageResult {
        if (!isUsageAccessGranted()) return PeriodUsageResult.AccessDenied
        val recentState = usageReader.read()
        val recentSnapshot = when (recentState) {
            UsageQueryState.AccessDenied -> return PeriodUsageResult.AccessDenied
            UsageQueryState.Loading -> return PeriodUsageResult.Failed("사용 기록을 읽는 중입니다.")
            is UsageQueryState.Failed -> return PeriodUsageResult.Failed(recentState.message)
            is UsageQueryState.Available -> recentState.snapshot
        }

        val zone = recentSnapshot.window.zone
        val endMillis = recentSnapshot.window.endMillis
        val today = recentSnapshot.window.dates.last()
        val firstDate = today.minusDays((dayCount - 1).toLong())
        val dates = List(dayCount) { firstDate.plusDays(it.toLong()) }
        val dayStarts = (dates + today.plusDays(1)).map {
            it.atStartOfDay(zone).toInstant().toEpochMilli()
        }
        val startMillis = dayStarts.first()

        val merged = mutableMapOf<String, LongArray>()
        val recentOffset = dayCount - recentSnapshot.window.dates.size
        for ((pkg, recentDays) in recentSnapshot.dailyByPackage) {
            val arr = LongArray(dayCount)
            for (i in recentDays.indices) {
                val targetIndex = recentOffset + i
                if (targetIndex in arr.indices) {
                    arr[targetIndex] = recentDays[i]
                }
            }
            merged[pkg] = arr
        }

        // Supplement days not covered by raw UsageEvents (e.g. 8~30 days ago or compacted stats)
        // using INTERVAL_DAILY without overwriting days already measured by UsageEvents.
        val manager = getSystemService(UsageStatsManager::class.java)
        val dailyStats = runCatching {
            manager?.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startMillis, endMillis)
        }.getOrNull().orEmpty()

        val dateIndexByDate = dates.withIndex().associate { (idx, date) -> date to idx }
        val statsDaily = mutableMapOf<String, LongArray>()
        for (stat in dailyStats) {
            val pkg = stat.packageName.orEmpty()
            val foregroundMs = stat.totalTimeInForeground
            val lastUsed = stat.lastTimeUsed
            if (pkg.isEmpty() || foregroundMs <= 0L) continue
            if (lastUsed < startMillis || lastUsed > endMillis) continue
            val localDate = Instant.ofEpochMilli(lastUsed).atZone(zone).toLocalDate()
            val dayIndex = dateIndexByDate[localDate] ?: continue
            val bucket = statsDaily.getOrPut(pkg) { LongArray(dayCount) }
            bucket[dayIndex] += foregroundMs
        }
        for ((pkg, statDays) in statsDaily) {
            val existing = merged.getOrPut(pkg) { LongArray(dayCount) }
            for (i in statDays.indices) {
                if (existing[i] == 0L && statDays[i] > 0L) {
                    val dayEnd = minOf(dayStarts[i + 1], endMillis)
                    val dayLength = (dayEnd - dayStarts[i]).coerceAtLeast(0L)
                    existing[i] = minOf(statDays[i], dayLength)
                }
            }
        }

        return PeriodUsageResult.Available(
            PeriodUsageData(
                dates = dates,
                dailyByPackage = merged.mapValues { (_, arr) -> arr.toList() }
            )
        )
    }

    private suspend fun handleUsage(args: JSONObject): JSONObject {
        val packagesArray = args.optJSONArray("packages") ?: JSONArray()
        val packages = List(packagesArray.length()) { packagesArray.optString(it) }
            .filter { it.isNotBlank() }
        val days = args.optInt("days", 7).let { if (it == 30) 30 else 7 }

        val results = JSONObject()
        when (val result = readPeriodUsage(days)) {
            PeriodUsageResult.AccessDenied -> {
                for (pkg in packages) {
                    results.put(pkg, JSONObject().put("state", "denied"))
                }
            }
            is PeriodUsageResult.Failed -> {
                for (pkg in packages) {
                    results.put(pkg, JSONObject().put("state", "failed"))
                }
            }
            is PeriodUsageResult.Available -> {
                val data = result.data
                val periodEnd = data.dates.last().toString()
                for (pkg in packages) {
                    val daily = data.dailyByPackage[pkg]
                    val totalMs = daily?.sum() ?: 0L
                    val installed = isPackageInstalled(pkg)
                    if (!installed && totalMs == 0L) {
                        results.put(pkg, JSONObject().put("state", "removed"))
                        continue
                    }
                    val activeDates = JSONArray()
                    if (daily != null) {
                        for (i in daily.indices) {
                            if (daily[i] > 0L) {
                                activeDates.put(data.dates[i].toString())
                            }
                        }
                    }
                    val entry = JSONObject()
                        .put("state", "ok")
                        .put("ms", totalMs)
                        .put("name", appLabelOrNull(pkg) ?: pkg)
                        .put("activeDates", activeDates)
                        .put("periodEnd", periodEnd)
                    results.put(pkg, entry)
                }
            }
        }
        return JSONObject().put("results", results)
    }

    private suspend fun handleDeviceUsage(args: JSONObject): JSONObject {
        val days = args.optInt("days", 7).let { if (it == 30) 30 else 7 }
        return when (val result = readPeriodUsage(days)) {
            PeriodUsageResult.AccessDenied -> JSONObject()
                .put("state", "denied")
                .put("days", days)
                .put("apps", JSONArray())
            is PeriodUsageResult.Failed -> JSONObject()
                .put("state", "failed")
                .put("days", days)
                .put("message", result.message)
                .put("apps", JSONArray())
            is PeriodUsageResult.Available -> {
                val data = result.data
                val launchable = queryLaunchablePackages()
                val homePackages = queryHomePackages()
                val allApps = data.dailyByPackage.mapNotNull { (pkg, daily) ->
                    val total = daily.sum()
                    if (total > 0L) AppUsage(appLabelOrNull(pkg) ?: pkg, pkg, total) else null
                }.sortedByDescending { it.milliseconds }

                val filtered = allApps.filter { app ->
                    app.packageName != packageName &&
                        app.packageName !in homePackages &&
                        (launchable.isEmpty() || app.packageName in launchable)
                }.ifEmpty {
                    allApps.filter { app ->
                        app.packageName != packageName && app.packageName !in homePackages
                    }
                }

                val appsArray = JSONArray()
                for (app in filtered.take(15)) {
                    val daily = data.dailyByPackage[app.packageName].orEmpty()
                    val usedDays = daily.count { it > 0L }
                    val item = JSONObject()
                        .put("pkg", app.packageName)
                        .put("name", app.name)
                        .put("ms", app.milliseconds)
                        .put("usedDays", usedDays)
                        .put("icon", appIconDataUri(app.packageName))
                    appsArray.put(item)
                }
                JSONObject()
                    .put("state", "ok")
                    .put("days", days)
                    .put("periodStart", data.dates.first().toString())
                    .put("periodEnd", data.dates.last().toString())
                    .put("apps", appsArray)
            }
        }
    }

    private fun handleInstalledApps(): JSONObject {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(intent, 0)
        val byPackage = LinkedHashMap<String, String>()
        for (info in resolved) {
            val pkg = info.activityInfo?.packageName ?: continue
            if (pkg == packageName || byPackage.containsKey(pkg)) continue
            val label = info.loadLabel(pm)?.toString()?.trim().takeUnless { it.isNullOrEmpty() }
                ?: appLabelOrNull(pkg)
                ?: pkg
            byPackage[pkg] = label
        }
        val collator = Collator.getInstance(Locale.KOREA)
        val sorted = byPackage.entries.sortedWith { a, b ->
            collator.compare(a.value, b.value)
        }
        val appsArray = JSONArray()
        for ((pkg, label) in sorted) {
            appsArray.put(
                JSONObject()
                    .put("pkg", pkg)
                    .put("name", label)
                    .put("icon", appIconDataUri(pkg))
            )
        }
        return JSONObject().put("apps", appsArray)
    }

    private fun handleLabels(args: JSONObject): JSONObject {
        val packagesArray = args.optJSONArray("packages") ?: JSONArray()
        val labels = JSONObject()
        for (i in 0 until packagesArray.length()) {
            val pkg = packagesArray.optString(i)
            if (pkg.isBlank()) continue
            val label = appLabelOrNull(pkg)
            if (label != null) {
                labels.put(pkg, label)
            } else {
                labels.put(pkg, JSONObject.NULL)
            }
        }
        return JSONObject().put("labels", labels)
    }

    private fun handlePermissions(): JSONObject {
        val usageAccess = isUsageAccessGranted()
        val notifications = PaymentReminder.blockedReason(this) == null
        return JSONObject()
            .put("usageAccess", usageAccess)
            .put("notifications", notifications)
    }

    private suspend fun handleOpenUsageSettings(): JSONObject = withContext(Dispatchers.Main) {
        val opened = try {
            startActivity(
                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                    .setData(Uri.fromParts("package", packageName, null))
            )
            true
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
        }
        if (opened) JSONObject().put("ok", true)
        else JSONObject().put("error", "사용정보 접근 설정을 열 수 없어요.")
    }

    private suspend fun handleOpenNotificationSettings(): JSONObject = withContext(Dispatchers.Main) {
        val opened = try {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            )
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
        if (opened) JSONObject().put("ok", true)
        else JSONObject().put("error", "알림 설정을 열 수 없어요.")
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        return try {
            packageManager.getApplicationInfo(pkg, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun appLabelOrNull(pkg: String): String? {
        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info)?.toString()
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    private fun queryLaunchablePackages(): Set<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(intent, 0)
            .mapNotNull { it.activityInfo?.packageName }
            .toSet()
    }

    private fun queryHomePackages(): Set<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return packageManager.queryIntentActivities(intent, 0)
            .mapNotNull { it.activityInfo?.packageName }
            .toSet()
    }

    private fun appIconDataUri(pkg: String): String {
        synchronized(iconCache) {
            iconCache[pkg]?.let { return it }
        }
        val encoded = try {
            val drawable = packageManager.getApplicationIcon(pkg)
            drawableToDataUri(drawable)
        } catch (_: Exception) {
            DEFAULT_ICON_URI
        }
        synchronized(iconCache) {
            iconCache[pkg] = encoded
        }
        return encoded
    }

    private fun drawableToDataUri(drawable: Drawable): String {
        val size = 64
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
        bitmap.recycle()
        return "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    companion object {
        private const val DEFAULT_ICON_URI =
            "data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 40 40'%3E%3Crect width='40' height='40' rx='11' fill='%23eaf0ff'/%3E%3Cpath d='M10 14h20v14H10z M10 18h20' fill='none' stroke='%23345395' stroke-width='2'/%3E%3C/svg%3E"
    }
}
