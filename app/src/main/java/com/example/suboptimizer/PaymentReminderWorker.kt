package com.example.suboptimizer

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

class PaymentReminderWorker(
    appContext: Context,
    workerParameters: WorkerParameters
) : CoroutineWorker(appContext, workerParameters) {

    override suspend fun doWork(): Result {
        val message = PaymentReminder.showTestNotification(
            applicationContext
        )

        // 작업 실행 결과입니다.
        // 실제 알림 표시 여부는 권한·기기 설정에도 영향을 받습니다.
        return Result.success(
            workDataOf("notificationMessage" to message)
        )
    }
}

fun schedulePaymentReminderTest(context: Context) {
    val request =
        OneTimeWorkRequestBuilder<PaymentReminderWorker>()
            .setInitialDelay(1, TimeUnit.MINUTES)
            .build()

    WorkManager.getInstance(context.applicationContext)
        .enqueueUniqueWork(
            "payment_reminder_background_test",
            ExistingWorkPolicy.REPLACE,
            request
        )
}