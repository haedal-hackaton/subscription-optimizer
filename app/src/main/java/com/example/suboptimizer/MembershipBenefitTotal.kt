package com.example.suboptimizer

import java.time.LocalDate
import java.time.format.DateTimeParseException

internal data class MembershipBenefitTotal(val start: LocalDate, val end: LocalDate, val amount: Long) {
    init {
        require(end >= start) { "이용 종료일은 시작일과 같거나 이후여야 해요." }
        require(amount >= 0L) { "합계는 0 이상이어야 해요." }
    }
}

internal fun membershipBenefitService(subscription: Subscription): CatalogService? =
    CatalogService.fromId(subscription.catalogServiceId)?.takeIf {
        it == CatalogService.NAVER_PLUS || it == CatalogService.COUPANG_WOW
    }

internal fun parseMembershipBenefitTotal(start: String, end: String, amount: String, today: LocalDate): MembershipBenefitTotal {
    val (startDate, endDate) = try {
        LocalDate.parse(start.trim()) to LocalDate.parse(end.trim())
    } catch (_: DateTimeParseException) {
        throw IllegalArgumentException("이용 기간을 YYYY-MM-DD 형식으로 입력해 주세요.")
    }
    require(startDate <= today) { "이미 시작한 이용 기간을 입력해 주세요." }
    val digits = amount.trim()
    val total = digits.toLongOrNull()
    require(total != null && digits.all { it in '0'..'9' }) { "합계는 0 이상의 정수로 입력해 주세요." }
    return MembershipBenefitTotal(startDate, endDate, total)
}

internal fun withMembershipBenefitTotal(
    existing: List<MembershipBenefitTotal>,
    total: MembershipBenefitTotal
): List<MembershipBenefitTotal> {
    val otherPeriods = existing.filterNot { it.start == total.start && it.end == total.end }
    require(otherPeriods.none { it.start <= total.end && total.start <= it.end }) {
        "겹치는 이용 기간의 기록이 있어요. 기존 기록에서 합계를 수정하거나 기록을 삭제해 주세요."
    }
    return (otherPeriods + total).sortedByDescending { it.start }
}
