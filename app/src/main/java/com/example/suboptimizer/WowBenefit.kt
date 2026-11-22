package com.example.suboptimizer

import java.math.BigInteger
import java.time.DateTimeException
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.UUID

internal data class WowBenefit(
    val date: LocalDate,
    val amountWon: Long,
    val id: String = UUID.randomUUID().toString()
) {
    init {
        require(amountWon >= 0 && id.isNotBlank())
    }
}

internal data class WowBenefitPeriod(val start: LocalDate, val endExclusive: LocalDate) {
    operator fun contains(date: LocalDate): Boolean = !date.isBefore(start) && date.isBefore(endExclusive)

    fun totalWon(entries: List<WowBenefit>): BigInteger? {
        val inPeriod = entries.filter { it.date in this }
        if (inPeriod.isEmpty()) return null
        return inPeriod.fold(BigInteger.ZERO) { total, entry -> total + BigInteger.valueOf(entry.amountWon) }
    }
}

internal fun wowBenefitPeriod(subscription: Subscription): WowBenefitPeriod {
    val end = subscription.nextPaymentDate
    val start = try {
        when (subscription.billingCycle) {
            BillingCycle.MONTHLY -> end.minusMonths(1)
            BillingCycle.YEARLY -> end.minusYears(1)
        }
    } catch (_: DateTimeException) {
        LocalDate.MIN
    }
    return WowBenefitPeriod(start, end)
}

internal fun parseWowBenefit(
    dateText: String,
    amountText: String,
    today: LocalDate,
    existingId: String? = null
): WowBenefit {
    val date = try {
        LocalDate.parse(dateText.trim())
    } catch (_: DateTimeParseException) {
        throw IllegalArgumentException("혜택을 받은 날짜를 YYYY-MM-DD 형식으로 입력해 주세요.")
    }
    require(!date.isAfter(today)) { "혜택을 받은 날짜는 오늘까지 입력할 수 있어요." }

    val text = amountText.trim()
    val amount = text.toLongOrNull()
    require(text.all { it in '0'..'9' } && amount != null) {
        "할인 금액을 0 이상의 원 단위 정수로 입력해 주세요."
    }
    return if (existingId == null) WowBenefit(date, amount) else WowBenefit(date, amount, existingId)
}
