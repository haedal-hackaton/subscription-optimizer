package com.example.suboptimizer

internal enum class FamilyBundle(
    val label: String,
    val carrier: MobileCarrier? = null,
    val sourceUrl: String? = null
) {
    UNKNOWN("잘 모르겠어요"),
    NONE("결합 없이 이용 중"),
    SKT_FAMILY("요즘가족결합", MobileCarrier.SKT, "https://m.tworld.co.kr/product/callplan?prod_id=NH00000157"),
    KT_TOTAL("총액 결합할인", MobileCarrier.KT, "https://product.kt.com/wDic/productDetail.do?ItemCode=1133"),
    LGU_EASY("참 쉬운 가족 결합", MobileCarrier.LGU, "https://www.lguplus.com/benefit-uplus/combined-discount/B200000016"),
    OTHER("다른 결합을 이용 중");

    companion object {
        fun choices(carrier: MobileCarrier): List<FamilyBundle> {
            val supported = entries.firstOrNull { it.carrier == carrier } ?: return emptyList()
            return listOf(UNKNOWN, NONE, supported, OTHER)
        }
    }
}

internal enum class FamilyDiscountOption(val bundle: FamilyBundle, val label: String) {
    SKT_PHONES_ONLY(FamilyBundle.SKT_FAMILY, "휴대폰만 할인받아요"),
    SKT_BASIC_INTERNET(FamilyBundle.SKT_FAMILY, "광랜인터넷도 함께 할인받아요"),
    SKT_FAST_INTERNET(FamilyBundle.SKT_FAMILY, "기가라이트·기가인터넷도 함께 할인받아요"),
    KT_SLIM(FamilyBundle.KT_TOTAL, "인터넷 슬림"),
    KT_BASIC(FamilyBundle.KT_TOTAL, "인터넷 베이직·에센스·프리미엄급"),
    KT_SINGLE_BASIC(FamilyBundle.KT_TOTAL, "싱글 인터넷 베이직"),
    LGU_BELOW_69_000(FamilyBundle.LGU_EASY, "69,000원 미만"),
    LGU_FROM_69_000(FamilyBundle.LGU_EASY, "69,000원 이상 ~ 88,000원 미만"),
    LGU_FROM_88_000(FamilyBundle.LGU_EASY, "88,000원 이상")
}

internal enum class KtFamilyTotal(
    val label: String,
    val minimumWon: Long,
    private val basicWon: Long,
    private val slimWon: Long,
    private val singleBasicWon: Long
) {
    BELOW_22_000("22,000원 미만", 0L, 2_200L, 1_650L, 0L),
    FROM_22_000("22,000원 이상 ~ 64,900원 미만", 22_000L, 5_500L, 3_300L, 0L),
    FROM_64_900("64,900원 이상 ~ 108,900원 미만", 64_900L, 11_000L, 8_800L, 5_500L),
    FROM_108_900("108,900원 이상 ~ 141,900원 미만", 108_900L, 22_110L, 19_800L, 16_610L),
    FROM_141_900("141,900원 이상 ~ 174,900원 미만", 141_900L, 27_610L, 24_200L, 22_110L),
    FROM_174_900("174,900원 이상", 174_900L, 33_110L, 28_600L, 27_610L);

    fun discount(option: FamilyDiscountOption?): Long? = when (option) {
        FamilyDiscountOption.KT_BASIC -> basicWon
        FamilyDiscountOption.KT_SLIM -> slimWon
        FamilyDiscountOption.KT_SINGLE_BASIC -> singleBasicWon
        else -> null
    }
}

internal enum class FamilyDiscountScope(val label: String) {
    FAMILY_PHONES("가족 휴대폰 전체 결합 할인"),
    HOUSEHOLD("가족 휴대폰·인터넷 결합 할인"),
    OWN_PHONE("내 휴대폰 기본 결합 할인")
}

internal data class FamilyMonthlyDiscount(val won: Long, val scope: FamilyDiscountScope)

internal data class FamilyDiscountSelection(
    val bundle: FamilyBundle = FamilyBundle.UNKNOWN,
    val phones: Int? = null,
    val option: FamilyDiscountOption? = null,
    val ktTotal: KtFamilyTotal? = null
) {
    fun forCarrier(carrier: MobileCarrier): FamilyDiscountSelection {
        if (bundle !in FamilyBundle.choices(carrier)) return FamilyDiscountSelection()
        return copy(
            phones = phones?.takeIf {
                (bundle == FamilyBundle.SKT_FAMILY && it in 1..5) ||
                    (bundle == FamilyBundle.LGU_EASY && it in 1..10)
            },
            option = option?.takeIf { it.bundle == bundle },
            ktTotal = ktTotal.takeIf { bundle == FamilyBundle.KT_TOTAL }
        )
    }

    fun monthlyDiscount(): FamilyMonthlyDiscount? = when (bundle) {
        FamilyBundle.SKT_FAMILY -> {
            val amounts = when (option) {
                FamilyDiscountOption.SKT_PHONES_ONLY -> listOf(null, 6_000L, 15_000L, 20_000L, 24_000L)
                FamilyDiscountOption.SKT_BASIC_INTERNET -> listOf(3_500L, 7_000L, 18_000L, 18_000L, 18_000L)
                FamilyDiscountOption.SKT_FAST_INTERNET -> listOf(3_500L, 7_000L, 18_000L, 24_000L, 24_000L)
                else -> emptyList()
            }
            phones?.let { amounts.getOrNull(it - 1) }?.let { FamilyMonthlyDiscount(it, FamilyDiscountScope.FAMILY_PHONES) }
        }
        FamilyBundle.KT_TOTAL -> ktTotal?.discount(option)?.let { FamilyMonthlyDiscount(it, FamilyDiscountScope.HOUSEHOLD) }
        FamilyBundle.LGU_EASY -> {
            val amounts = when (phones) {
                2 -> listOf(2_200L, 3_300L, 4_400L)
                3 -> listOf(3_300L, 5_500L, 6_600L)
                in 4..10 -> listOf(4_400L, 6_600L, 8_800L)
                else -> emptyList()
            }
            val won = if (phones == 1) 0L else when (option) {
                FamilyDiscountOption.LGU_BELOW_69_000 -> amounts.getOrNull(0)
                FamilyDiscountOption.LGU_FROM_69_000 -> amounts.getOrNull(1)
                FamilyDiscountOption.LGU_FROM_88_000 -> amounts.getOrNull(2)
                else -> null
            }
            won?.let { FamilyMonthlyDiscount(it, FamilyDiscountScope.OWN_PHONE) }
        }
        else -> null
    }
}

internal enum class KtComparisonPlan(val label: String, val monthlyWon: Long) {
    BASIC_110("베이직110GB", 69_000L),
    BASIC_80("베이직80", 80_000L),
    BASIC_100("베이직100", 100_000L),
    CHOICE_DOUBLE("초이스 더블 유튜브 프리미엄+넷플릭스", 120_000L)
}

internal data class KtPlanCostChange(val baseIncreaseWon: Long, val familyDiscountIncreaseWon: Long)

internal fun ktChoiceDoubleCostChange(
    currentPlan: KtComparisonPlan?,
    familyDiscount: FamilyDiscountSelection,
    choiceDoubleMonthlyWon: Long = KtComparisonPlan.CHOICE_DOUBLE.monthlyWon
): KtPlanCostChange? {
    val current = currentPlan ?: return null
    if (current == KtComparisonPlan.CHOICE_DOUBLE) return KtPlanCostChange(0L, 0L)
    val baseIncrease = choiceDoubleMonthlyWon - current.monthlyWon
    if (familyDiscount.bundle == FamilyBundle.NONE) return KtPlanCostChange(baseIncrease, 0L)
    if (familyDiscount.bundle != FamilyBundle.KT_TOTAL) return null
    val activeBand = familyDiscount.ktTotal ?: return null
    val currentDiscount = activeBand.discount(familyDiscount.option) ?: return null
    val lastInBand = KtFamilyTotal.entries.getOrNull(activeBand.ordinal + 1)?.minimumWon?.minus(1L)
    val firstInBand = maxOf(activeBand.minimumWon, current.monthlyWon)
    if (lastInBand != null && firstInBand > lastInBand) return null
    // A selected bracket gives a range, not an exact total. Every possible total must give the same new discount.
    val firstNewBand = KtFamilyTotal.entries.last { it.minimumWon <= firstInBand + baseIncrease }
    val lastNewBand = lastInBand?.let { limit ->
        KtFamilyTotal.entries.last { it.minimumWon <= limit + baseIncrease }
    } ?: KtFamilyTotal.entries.last()
    if (firstNewBand != lastNewBand) return null
    val newDiscount = firstNewBand.discount(familyDiscount.option) ?: return null
    return KtPlanCostChange(baseIncrease, newDiscount - currentDiscount)
}
