package com.example.suboptimizer

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.IOException
import java.util.concurrent.TimeUnit

class RegisteredPaymentReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        PaymentReminder.createChannel(context)
        if (PaymentReminder.blockedReason(context) != null) return Result.success()

        return try {
            SubscriptionStore(context).deliverDueReminders { reminder ->
                PaymentReminder.showRegisteredReminder(context, reminder)
            }
            Result.success()
        } catch (_: IOException) {
            Result.retry()
        }
    }
}

internal fun ensureRegisteredPaymentReminderSchedule(context: Context) {
    val request = PeriodicWorkRequestBuilder<RegisteredPaymentReminderWorker>(1, TimeUnit.HOURS)
        .build()

    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        "registered_payment_reminders",
        ExistingPeriodicWorkPolicy.KEEP,
        request
    )
}

internal fun checkRegisteredPaymentReminders(context: Context) {
    WorkManager.getInstance(context).enqueue(
        OneTimeWorkRequestBuilder<RegisteredPaymentReminderWorker>().build()
    )
}
