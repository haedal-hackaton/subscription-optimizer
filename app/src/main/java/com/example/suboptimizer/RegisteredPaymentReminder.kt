package com.example.suboptimizer

import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal data class RegisteredPaymentReminder(
    val subscription: Subscription,
    val daysBefore: Int
) {
    val key = "${subscription.id}/${subscription.nextPaymentDate}/$daysBefore"
}

internal fun duePaymentReminder(
    subscription: Subscription,
    today: LocalDate,
    delivered: Set<String>
): RegisteredPaymentReminder? {
    val daysBefore = when (ChronoUnit.DAYS.between(today, subscription.nextPaymentDate)) {
        3L -> 3
        1L -> 1
        0L -> 0
        else -> return null
    }
    val reminder = RegisteredPaymentReminder(subscription, daysBefore)
    return reminder.takeUnless { it.key in delivered }
}
