package com.example.suboptimizer

import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal const val COUPANG_SHOPPING_PACKAGE = "com.coupang.mobile"
internal const val COUPANG_ORDER_PERIOD_DAYS = 28L
internal const val COUPANG_ORDER_COMPARISON_DAYS = COUPANG_ORDER_PERIOD_DAYS * 3

internal enum class CoupangOrderStatus { PAID, CANCELLED }

internal data class CoupangOrderNotice(val orderKey: String, val status: CoupangOrderStatus)

internal data class CoupangObservedOrder(
    val orderKey: String,
    val observedAtMillis: Long,
    val status: CoupangOrderStatus
)

internal data class CoupangOrderPeriod(
    val start: LocalDate,
    val endInclusive: LocalDate,
    val count: Int
)

internal data class CoupangOrderDecline(val periods: List<CoupangOrderPeriod>) {
    val counts: List<Int> get() = periods.map { it.count }
}

// Match explicit order status and a labelled ID. Free text, shipping and marketing are not counted.
private const val COUPANG_PREFIX = """(?:\[쿠팡\]\s*|쿠팡\s+)?"""
private const val STATUS_END = """[.!]?(?:$|[\r\n]|\s*[·|:]?\s*주문\s*번호)"""
private val paymentMarker = Regex(
    """^${COUPANG_PREFIX}(?:주문\s*)?결제(?:가)?\s*완료(?:(?:되었|됐)습니다)?$STATUS_END"""
)
private val cancellationMarker = Regex(
    """^${COUPANG_PREFIX}(?:주문(?:이)?|결제(?:가)?)\s*취소(?:\s*완료|(?:되었|됐)습니다)$STATUS_END"""
)
private val excludedNotice = Regex(
    """와우\s*(?:멤버십|회비|이용료|이용권|구독)|멤버십\s*회비|자동\s*갱신|""" +
        """(?:부분\s*|일부[^\r\n.!?]{0,32})(?:취소|환불)"""
)
private val orderIdMarker = Regex("""주문\s*번호\s*[:：#]?\s*([0-9]{8,24})(?![\p{L}\p{N}_/-])""")

internal fun parseCoupangOrderNotice(title: String, body: String, expandedBody: String = ""): CoupangOrderNotice? {
    val parts = listOf(title.trim(), body.trim(), expandedBody.trim())
    if (parts.any(excludedNotice::containsMatchIn)) return null
    val orderNumbers = parts.asSequence().flatMap(orderIdMarker::findAll)
        .map { it.groupValues[1] }.distinct().toList()
    val orderNumber = orderNumbers.singleOrNull() ?: return null
    val paid = parts.any(paymentMarker::containsMatchIn)
    val cancelled = parts.any(cancellationMarker::containsMatchIn)
    if (paid == cancelled) return null

    val orderKey = MessageDigest.getInstance("SHA-256").digest(orderNumber.toByteArray())
        .joinToString("") { "%02x".format(it) }
    return CoupangOrderNotice(orderKey, if (paid) CoupangOrderStatus.PAID else CoupangOrderStatus.CANCELLED)
}

internal fun updateCoupangOrder(
    existing: CoupangObservedOrder?,
    notice: CoupangOrderNotice,
    observedAt: Long
): CoupangObservedOrder {
    if (existing?.status == CoupangOrderStatus.CANCELLED) return existing
    if (notice.status == CoupangOrderStatus.CANCELLED) {
        return CoupangObservedOrder(notice.orderKey, observedAt, notice.status)
    }
    val first = minOf(existing?.observedAtMillis ?: observedAt, observedAt)
    return CoupangObservedOrder(notice.orderKey, first, notice.status)
}

internal fun coupangOrderPeriods(
    orders: List<CoupangObservedOrder>,
    today: LocalDate,
    zone: ZoneId
): List<CoupangOrderPeriod> {
    val oldestDate = today.minusDays(COUPANG_ORDER_COMPARISON_DAYS)
    val counts = IntArray(3)
    for (order in orders) {
        if (order.status != CoupangOrderStatus.PAID) continue
        val date = Instant.ofEpochMilli(order.observedAtMillis).atZone(zone).toLocalDate()
        val days = ChronoUnit.DAYS.between(oldestDate, date)
        if (days in 0L until COUPANG_ORDER_COMPARISON_DAYS) {
            counts[(days / COUPANG_ORDER_PERIOD_DAYS).toInt()]++
        }
    }
    return counts.mapIndexed { index, count ->
        val start = oldestDate.plusDays(index * COUPANG_ORDER_PERIOD_DAYS)
        CoupangOrderPeriod(start, start.plusDays(COUPANG_ORDER_PERIOD_DAYS - 1), count)
    }
}

internal fun coupangOrderDecline(
    startedAtMillis: Long?,
    orders: List<CoupangObservedOrder>,
    today: LocalDate,
    zone: ZoneId
): CoupangOrderDecline? {
    if (startedAtMillis == null) return null
    val periods = coupangOrderPeriods(orders, today, zone)
    val start = periods.first().start.atStartOfDay(zone).toInstant().toEpochMilli()
    if (startedAtMillis > start) return null
    val (first, middle, recent) = periods
    if (first.count <= middle.count || middle.count <= recent.count || recent.count == 0) return null
    return CoupangOrderDecline(periods)
}
