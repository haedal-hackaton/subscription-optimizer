package com.example.suboptimizer

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.JsPromptResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import android.provider.Settings
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import org.json.JSONObject

class WebHomeActivity : ComponentActivity() {
    private lateinit var webView: WebView

    private val orderStore by lazy { CoupangOrderStore(applicationContext) }
    private var orderJob: Job? = null

    private val bundles by lazy { BundleSnapshot(applicationContext) }
    private var loadJob: Job? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ensureRegisteredPaymentReminderSchedule(this)
        val root = FrameLayout(this)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
                    or WindowInsetsCompat.Type.ime()
            )
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom)
            WindowInsetsCompat.CONSUMED
        }
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.blockNetworkLoads = true
            webChromeClient = object : WebChromeClient() {
                override fun onJsPrompt(view: WebView, url: String, message: String,
                    defaultValue: String?, result: JsPromptResult): Boolean {
                    if (message != "SubOptimizer.Bundle") {
                        return super.onJsPrompt(view, url, message, defaultValue, result)
                    }
                    if (url != HOME || view.url != HOME) {
                        result.cancel()
                        return true
                    }
                    val command = defaultValue.orEmpty()
                    result.confirm("ok")
                    view.post { if (!isDestroyed && !isFinishing && view.url == HOME) handleBundle(command) }
                    return true
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    if (url == HOME && view.url == HOME) view.evaluateJavascript("bundleConnected()", null)
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                    request.url.toString() != HOME
            }
        }
        root.addView(webView)
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
        webView.loadUrl(HOME)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript(
                    "typeof backInPreview === 'function' && backInPreview()"
                ) { handled ->
                    if (handled != "true" && !isFinishing && !isDestroyed) finish()
                }
            }
        })
    }

    private fun sendOrders(data: JSONObject) {
        if (webView.url == HOME && !isDestroyed && !isFinishing) {
            val json = JSONObject.quote(data.toString())
            webView.evaluateJavascript("window.receiveCoupangOrders?.(JSON.parse($json))", null)
        }
    }

    private fun observeOrders() {
        orderJob?.cancel()
        orderJob = lifecycleScope.launch {
            combine(orderStore.snapshot, CoupangNotificationListener.connected) { snapshot, connected ->
                val state = when {
                    !snapshot.enabled -> "off"
                    !hasNotificationListenerAccess(this@WebHomeActivity) -> "permission"
                    !connected || snapshot.startedAtMillis == null -> "waiting"
                    else -> "active"
                }
                val result = JSONObject().put("state", state)
                if (state == "active") {
                    val zone = ZoneId.systemDefault()
                    val today = LocalDate.now(zone)
                    val periods = coupangOrderPeriods(snapshot.orders, today, zone)
                    val windowStart = periods.first().start.atStartOfDay(zone).toInstant().toEpochMilli()
                    val complete = snapshot.startedAtMillis?.let { it <= windowStart } == true
                    result.put("completePeriods", complete)
                    if (complete) {
                        result.put("periodCounts", org.json.JSONArray(periods.map { it.count }))
                        result.put("declining", coupangOrderDecline(snapshot.startedAtMillis, snapshot.orders, today, zone) != null)
                    }
                    for (days in listOf(7, 30)) {
                        val start = today.minusDays(days.toLong() - 1).atStartOfDay(zone).toInstant().toEpochMilli()
                        val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                        result.put("days$days", snapshot.orders.count {
                            it.status == CoupangOrderStatus.PAID && it.observedAtMillis in start until end
                        })
                    }
                }
                result
            }.catch { sendOrders(JSONObject().put("state", "error")) }.collect { sendOrders(it) }
        }
    }

    private fun handleBundle(command: String) {
        when (command) {
            "load", "refresh" -> {
                loadJob?.cancel()
                loadJob = lifecycleScope.launch {
                    val data = try {
                        bundles.read(refresh = command == "refresh")
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        JSONObject().put("state", "error")
                    }
                    if (webView.url == HOME) {
                        val json = JSONObject.quote(data.toString())
                        webView.evaluateJavascript("bundleReceived(JSON.parse($json))", null)
                    }
                }
            }
            "orders" -> observeOrders()
            "orders-stop" -> orderJob?.cancel()
            "orders-enable" -> lifecycleScope.launch {
                try {
                    orderStore.setEnabled(true, System.currentTimeMillis().takeIf { CoupangNotificationListener.connected.value })
                } catch (_: java.io.IOException) {
                    sendOrders(JSONObject().put("state", "error"))
                }
            }
            "orders-permission" -> try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, "기기 설정에서 알림 접근을 확인해 주세요.", Toast.LENGTH_SHORT).show()
            }
            "plan" -> startActivity(Intent(this, BundlePlanActivity::class.java))
            "dashboard" -> startActivity(Intent(this, MainActivity::class.java))
            else -> if (command.startsWith("source/")) {
                val url = bundles.source(command.removePrefix("source/")) ?: return
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(this, "공식 안내를 열 수 있는 브라우저가 없어요.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized && webView.url == HOME) {
            webView.evaluateJavascript("window.bundleInvalidate?.()", null)
        }
    }

    override fun onDestroy() {
        loadJob?.cancel()
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
        super.onDestroy()
    }

    private companion object {
        const val HOME = "file:///android_asset/index.html"
    }
}
