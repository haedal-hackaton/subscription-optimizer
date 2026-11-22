package com.example.suboptimizer

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.UserManager
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class AppUsage(
    val name: String,
    val packageName: String,
    val milliseconds: Long
)

internal data class UsageSnapshot(
    val window: UsageWindow,
    val dailyByPackage: Map<String, List<Long>>,
    val todayApps: List<AppUsage>
)

internal sealed interface UsageQueryState {
    data object Loading : UsageQueryState
    data object AccessDenied : UsageQueryState
    data class Failed(val message: String) : UsageQueryState
    data class Available(val snapshot: UsageSnapshot) : UsageQueryState
}

internal class DeviceUsageReader(private val context: Context) {
    // [수정] 조회 기간을 매개변수로 받도록 변경
    suspend fun read(days: Int = 7): UsageQueryState {
        return try {
            if (!hasUsageAccess()) return UsageQueryState.AccessDenied
            // [수정] 선택한 기간 전달
            val window = UsageWindow(
                Instant.now(),
                ZoneId.systemDefault(),
                days
            )
            val snapshot = readSnapshot(window)
            if (hasUsageAccess()) UsageQueryState.Available(snapshot)
            else UsageQueryState.AccessDenied
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (runCatching { hasUsageAccess() }.getOrNull() == false) {
                UsageQueryState.AccessDenied
            } else {
                UsageQueryState.Failed(error.message ?: "원인을 확인할 수 없습니다.")
            }
        }
    }

    private fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java)
            ?: error("사용 기록 접근 상태를 확인할 수 없습니다.")
        return appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }

    private suspend fun readSnapshot(window: UsageWindow): UsageSnapshot {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val userManager = context.getSystemService(UserManager::class.java)
                ?: error("기기 잠금 상태를 확인할 수 없습니다.")
            // Some Android versions return an empty stream when the user is still locked.
            check(userManager.isUserUnlocked) { "기기 잠금을 해제한 뒤 다시 시도해 주세요." }
        }
        val manager = context.getSystemService(UsageStatsManager::class.java)
            ?: error("사용 기록 서비스를 사용할 수 없습니다.")
        val events = manager.queryEvents(window.lookbackMillis, window.endMillis)
            ?: error("사용 기록을 읽을 수 없습니다.")

        val usage = ForegroundUsageAccumulator(window)
        val event = UsageEvents.Event()
        val coroutine = currentCoroutineContext()
        while (events.hasNextEvent()) {
            coroutine.ensureActive()
            check(events.getNextEvent(event)) { "사용 기록 이벤트를 읽을 수 없습니다." }
            val pkg = event.packageName.orEmpty()
            val activity = event.className.orEmpty()
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED ->
                    if (pkg.isNotEmpty()) usage.resume(pkg, activity, event.timeStamp)
                UsageEvents.Event.ACTIVITY_PAUSED,
                UsageEvents.Event.ACTIVITY_STOPPED ->
                    usage.pause(pkg, activity, event.timeStamp)
                UsageEvents.Event.SCREEN_NON_INTERACTIVE ->
                    usage.closeAll(event.timeStamp)
                UsageEvents.Event.DEVICE_SHUTDOWN,
                UsageEvents.Event.DEVICE_STARTUP -> usage.reset()
            }
        }

        val daily = usage.finish()
        val todayApps = daily.mapNotNull { (pkg, days) ->
            val duration = days.last()
            if (duration > 0L) AppUsage(appName(pkg), pkg, duration) else null
        }.sortedByDescending { it.milliseconds }

        return UsageSnapshot(window, daily, todayApps)
    }

    private fun appName(packageName: String): String {
        val manager = context.packageManager
        return try {
            val info = manager.getApplicationInfo(packageName, 0)
            manager.getApplicationLabel(info).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName
        }
    }
}
