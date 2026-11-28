package com.example.suboptimizer

internal enum class MobileCarrier(val label: String) {
    UNSPECIFIED("미입력"),
    SKT("SKT"),
    KT("KT"),
    LGU("LG U+"),
    MVNO("알뜰폰"),
    OTHER("기타")
}

internal enum class MobileNetwork(val label: String) {
    UNKNOWN("모름"),
    SKT("SKT망"),
    KT("KT망"),
    LGU("LG U+망")
}

internal data class MobilePlan(
    val carrier: MobileCarrier = MobileCarrier.UNSPECIFIED,
    val planName: String? = null,
    val monthlyBillWon: Long? = null,
    val operatorName: String? = null,
    val network: MobileNetwork = MobileNetwork.UNKNOWN,
    val familyDiscount: FamilyDiscountSelection = FamilyDiscountSelection(),
    val ktComparisonPlan: KtComparisonPlan? = null
) {
    init {
        require(monthlyBillWon == null || monthlyBillWon >= 0L)
        require(carrier == MobileCarrier.MVNO || (operatorName == null && network == MobileNetwork.UNKNOWN))
    }

    companion object {
        fun fromInput(
            carrier: MobileCarrier = MobileCarrier.UNSPECIFIED,
            planName: String = "",
            monthlyBill: String = "",
            operatorName: String = "",
            network: MobileNetwork = MobileNetwork.UNKNOWN,
            familyDiscount: FamilyDiscountSelection = FamilyDiscountSelection(),
            ktComparisonPlan: KtComparisonPlan? = null
        ): MobilePlan {
            val amount = monthlyBill.trim().takeIf { it.isNotEmpty() }?.let { text ->
                require(text.all { it in '0'..'9' }) {
                    "실제 월 통신요금은 0 이상의 원 단위 정수로 입력해 주세요."
                }
                requireNotNull(text.toLongOrNull()) {
                    "입력한 통신요금이 저장 가능한 범위를 초과했습니다."
                }
            }

            val isMvno = carrier == MobileCarrier.MVNO
            return MobilePlan(
                carrier = carrier,
                planName = planName.trim().takeIf { it.isNotEmpty() },
                monthlyBillWon = amount,
                operatorName = if (isMvno) operatorName.trim().takeIf { it.isNotEmpty() } else null,
                network = if (isMvno) network else MobileNetwork.UNKNOWN,
                familyDiscount = familyDiscount.forCarrier(carrier),
                ktComparisonPlan = ktComparisonPlan.takeIf { carrier == MobileCarrier.KT }
            )
        }
    }
}
