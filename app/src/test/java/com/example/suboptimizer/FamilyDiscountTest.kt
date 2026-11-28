package com.example.suboptimizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FamilyDiscountTest {
    @Test
    fun sktUsesTheRecordedNumberOfPhonesAndInternetType() {
        val selection = FamilyDiscountSelection(FamilyBundle.SKT_FAMILY, phones = 3)
        assertNull(selection.monthlyDiscount())
        assertEquals(
            FamilyMonthlyDiscount(15_000, FamilyDiscountScope.FAMILY_PHONES),
            selection.copy(option = FamilyDiscountOption.SKT_PHONES_ONLY).monthlyDiscount()
        )
        assertEquals(
            FamilyMonthlyDiscount(18_000, FamilyDiscountScope.FAMILY_PHONES),
            selection.copy(option = FamilyDiscountOption.SKT_FAST_INTERNET).monthlyDiscount()
        )
        assertNull(selection.copy(phones = 1, option = FamilyDiscountOption.SKT_PHONES_ONLY).monthlyDiscount())
    }

    @Test
    fun ktUsesTheInternetTypeAndFamilyPriceBracket() {
        val selection = FamilyDiscountSelection(
            FamilyBundle.KT_TOTAL, option = FamilyDiscountOption.KT_BASIC, ktTotal = KtFamilyTotal.FROM_64_900
        )
        assertEquals(FamilyMonthlyDiscount(11_000, FamilyDiscountScope.HOUSEHOLD), selection.monthlyDiscount())
        assertEquals(8_800L, selection.copy(option = FamilyDiscountOption.KT_SLIM).monthlyDiscount()?.won)
        assertEquals(5_500L, selection.copy(option = FamilyDiscountOption.KT_SINGLE_BASIC).monthlyDiscount()?.won)
        assertNull(selection.copy(ktTotal = null).monthlyDiscount())
    }

    @Test
    fun lguShowsOnlyTheStandardDiscountForOnePhone() {
        val selection = FamilyDiscountSelection(
            FamilyBundle.LGU_EASY, phones = 4, option = FamilyDiscountOption.LGU_FROM_88_000
        )
        assertEquals(FamilyMonthlyDiscount(8_800, FamilyDiscountScope.OWN_PHONE), selection.monthlyDiscount())
        assertEquals(0L, selection.copy(phones = 1).monthlyDiscount()?.won)
        assertNull(selection.copy(option = null).monthlyDiscount())
    }

    @Test
    fun ktChangeUsesAnExactDiscountOnlyWhenTheNewBracketIsKnown() {
        val selection = FamilyDiscountSelection(
            FamilyBundle.KT_TOTAL, option = FamilyDiscountOption.KT_BASIC, ktTotal = KtFamilyTotal.FROM_141_900
        )
        assertEquals(KtPlanCostChange(51_000, 5_500), ktChoiceDoubleCostChange(KtComparisonPlan.BASIC_110, selection))
        assertNull(ktChoiceDoubleCostChange(KtComparisonPlan.BASIC_110, selection.copy(ktTotal = KtFamilyTotal.FROM_64_900)))
        assertNull(ktChoiceDoubleCostChange(KtComparisonPlan.BASIC_110, selection.copy(ktTotal = KtFamilyTotal.BELOW_22_000)))
        assertNull(ktChoiceDoubleCostChange(KtComparisonPlan.BASIC_110, FamilyDiscountSelection()))
        assertEquals(KtPlanCostChange(0, 0), ktChoiceDoubleCostChange(KtComparisonPlan.CHOICE_DOUBLE, FamilyDiscountSelection()))
        assertEquals(KtPlanCostChange(51_000, 0), ktChoiceDoubleCostChange(KtComparisonPlan.BASIC_110, FamilyDiscountSelection(FamilyBundle.NONE)))
    }
}
