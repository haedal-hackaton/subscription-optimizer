package com.example.suboptimizer

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object PaymentReminder {

    internal const val CHANNEL_ID = "payment_reminders"
    private const val TEST_NOTIFICATION_ID = 1001
    private const val REGISTERED_NOTIFICATION_ID = 1002

    fun createChannel(context: Context) {
        val manager = context.getSystemService(
            NotificationManager::class.java
        ) ?: return

        val channel = NotificationChannel(
            CHANNEL_ID,
            "구독 결제 안내",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "등록한 구독의 결제일 안내"
        }

        manager.createNotificationChannel(channel)
    }

    internal fun blockedReason(context: Context): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return "알림 권한을 먼저 허용해 주세요."
        }

        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            return "기기 설정에서 ${context.getString(R.string.app_name)} 알림을 허용해 주세요."
        }

        val systemManager = context.getSystemService(NotificationManager::class.java)
            ?: return "알림 서비스를 사용할 수 없습니다."

        return when (systemManager.getNotificationChannel(CHANNEL_ID)?.importance) {
            null -> "구독 결제 안내 채널을 사용할 수 없습니다."
            NotificationManager.IMPORTANCE_NONE ->
                "기기 설정에서 ‘구독 결제 안내’ 알림을 허용해 주세요."
            else -> null
        }
    }

    fun showTestNotification(context: Context): String {
        createChannel(context)
        blockedReason(context)?.let { return it }

        return if (post(
                context = context,
                id = TEST_NOTIFICATION_ID,
                tag = null,
                title = "${context.getString(R.string.app_name)} 테스트 알림",
                text = "알림 표시 확인용입니다. 실제 결제 안내가 아닙니다."
            )
        ) {
            "테스트 알림을 요청했습니다. 위쪽 알림창을 확인하세요."
        } else {
            blockedReason(context) ?: "알림 권한을 확인한 뒤 다시 시도해 주세요."
        }
    }

    internal fun showRegisteredReminder(
        context: Context,
        reminder: RegisteredPaymentReminder
    ): Boolean {
        val subscription = reminder.subscription
        val timing = when (reminder.daysBefore) {
            0 -> "오늘"
            1 -> "1일 전"
            else -> "3일 전"
        }
        return post(
            context = context,
            id = REGISTERED_NOTIFICATION_ID,
            tag = reminder.key,
            title = "${subscription.serviceName} 결제일 안내 · $timing",
            text = "등록한 결제일은 ${subscription.nextPaymentDate}입니다. 실제 청구 여부는 확인하지 않습니다."
        )
    }

    @android.annotation.SuppressLint("MissingPermission") // Checked immediately before notify.
    private fun post(context: Context, id: Int, tag: String?, title: String, text: String): Boolean {
        val openAppIntent = Intent(
            context,
            MainActivity::class.java
        ).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(
            context,
            CHANNEL_ID
        )
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOnlyAlertOnce(tag != null)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

        if (blockedReason(context) != null) return false

        return try {
            NotificationManagerCompat.from(context).notify(tag, id, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
