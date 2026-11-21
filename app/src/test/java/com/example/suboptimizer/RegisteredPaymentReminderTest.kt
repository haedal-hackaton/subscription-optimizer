package com.example.suboptimizer

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegisteredPaymentReminderTest {
    private val paymentDate = LocalDate.of(2027, 1, 2)
    private val subscription = Subscription("Example", 1000, BillingCycle.MONTHLY, paymentDate)

    @Test
    fun selectsOnlyThreeOneAndZeroDaysBeforeAcrossYearBoundary() {
        val offsets = (5L downTo -1L).mapNotNull { days ->
            duePaymentReminder(subscription, paymentDate.minusDays(days), emptySet())?.daysBefore
        }
        assertEquals(listOf(3, 1, 0), offsets)
    }

    @Test
    fun postedReminderDoesNotRepeatAndDoesNotSuppressOtherReminders() {
        val first = requireNotNull(duePaymentReminder(subscription, paymentDate.minusDays(3), emptySet()))
        val delivered = setOf(first.key)
        assertEquals(null, duePaymentReminder(subscription, paymentDate.minusDays(3), delivered))
        assertEquals(1, duePaymentReminder(subscription, paymentDate.minusDays(1), delivered)?.daysBefore)
        assertEquals(3, duePaymentReminder(subscription.copy(id = "another"), paymentDate.minusDays(3), delivered)?.daysBefore)
    }

    @Test
    fun usesEditedDateAndKeepsIdentityWhenOnlyNameChanges() {
        val first = requireNotNull(duePaymentReminder(subscription, paymentDate, emptySet()))
        val delivered = setOf(first.key)
        val renamed = subscription.copy(serviceName = "Renamed")
        assertEquals(null, duePaymentReminder(renamed, paymentDate, delivered))

        val moved = renamed.copy(nextPaymentDate = paymentDate.plusDays(3))
        assertEquals(3, duePaymentReminder(moved, paymentDate, delivered)?.daysBefore)
        assertEquals(0, duePaymentReminder(moved, moved.nextPaymentDate, delivered)?.daysBefore)
        assertEquals(null, duePaymentReminder(subscription, paymentDate.plusDays(1), delivered))
    }

    @Test
    fun doesNotRollForwardPastDatesForEitherBillingCycle() {
        assertTrue(BillingCycle.entries.all { cycle ->
            val item = subscription.copy(billingCycle = cycle)
            val nextCycle = when (cycle) {
                BillingCycle.MONTHLY -> paymentDate.plusMonths(1)
                BillingCycle.YEARLY -> paymentDate.plusYears(1)
            }
            duePaymentReminder(item, nextCycle, emptySet()) == null
        })
    }
}
