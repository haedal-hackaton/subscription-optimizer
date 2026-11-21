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

    private const val CHANNEL_ID = "payment_reminders"
    private const val TEST_NOTIFICATION_ID = 1001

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

    fun showTestNotification(context: Context): String {
        createChannel(context)

        // Android 13 이상은 별도의 알림 권한이 필요합니다.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            )

            if (permission != PackageManager.PERMISSION_GRANTED) {
                return "알림 권한을 먼저 허용해 주세요."
            }
        }

        val notificationManager =
            NotificationManagerCompat.from(context)

        if (!notificationManager.areNotificationsEnabled()) {
            return "기기 설정에서 SubOptimizer 알림을 허용해 주세요."
        }

        val systemManager = context.getSystemService(
            NotificationManager::class.java
        ) ?: return "알림 서비스를 사용할 수 없습니다."

        val channel = systemManager.getNotificationChannel(CHANNEL_ID)

        if (channel?.importance == NotificationManager.IMPORTANCE_NONE) {
            return "기기 설정에서 ‘구독 결제 안내’ 알림을 허용해 주세요."
        }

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
            .setContentTitle("SubOptimizer 테스트 알림")
            .setContentText("알림 표시 확인용입니다. 실제 결제 안내가 아닙니다.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "알림 표시 확인용입니다. 실제 결제 안내가 아닙니다."
                )
            )
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

        return try {
            notificationManager.notify(
                TEST_NOTIFICATION_ID,
                notification
            )

            "테스트 알림을 요청했습니다. 위쪽 알림창을 확인하세요."
        } catch (_: SecurityException) {
            "알림 권한을 확인한 뒤 다시 시도해 주세요."
        }
    }
}