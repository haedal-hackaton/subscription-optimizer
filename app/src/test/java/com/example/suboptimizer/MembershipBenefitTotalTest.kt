package com.example.suboptimizer

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MembershipBenefitTotalTest {
    private val today = LocalDate.of(2026, 11, 23)

    @Test
    fun distinguishesConfirmedZeroFromMissingOrInvalidAmount() {
        assertEquals(0, parse("2026-11-01", "2026-11-30", "0").amount)
        for (amount in listOf("", "-1", "+1", "1.5", "1,000", "9223372036854775808")) {
            assertThrows(IllegalArgumentException::class.java) { parse("2026-11-01", "2026-11-30", amount) }
        }
    }

    @Test
    fun validatesBothDatesAndDoesNotInferTheUsagePeriodFromBilling() {
        val total = parse("2026-10-24", "2026-11-23", "1250")
        assertEquals(LocalDate.of(2026, 10, 24), total.start)
        assertEquals(today, total.end)
        assertThrows(IllegalArgumentException::class.java) { parse("2026-11-24", "2026-12-23", "10") }
        assertThrows(IllegalArgumentException::class.java) { parse("2026-11-03", "2026-11-02", "10") }
        assertThrows(IllegalArgumentException::class.java) { parse("2026-02-29", "2026-03-01", "10") }
    }

    @Test
    fun replacesSamePeriodAndRejectsOverlappingDates() {
        val first = parse("2026-10-15", "2026-11-14", "100")
        val second = parse("2026-11-15", "2026-12-14", "300")
        val updated = second.copy(amount = 400)
        assertEquals(listOf(updated, first), withMembershipBenefitTotal(listOf(second, first), updated))
        val overlap = second.copy(start = first.end)
        assertThrows(IllegalArgumentException::class.java) { withMembershipBenefitTotal(listOf(first), overlap) }
        assertEquals(listOf(second, first), withMembershipBenefitTotal(listOf(first), second))
    }

    private fun parse(start: String, end: String, amount: String) = parseMembershipBenefitTotal(start, end, amount, today)
}
