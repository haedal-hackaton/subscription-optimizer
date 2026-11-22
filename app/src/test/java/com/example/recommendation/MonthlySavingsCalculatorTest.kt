package com.example.suboptimizer.recommendation

import org.junit.Assert.*
import org.junit.Test

internal class MonthlySavingsCalculatorTest {

    // [테스트 1] 정상적인 절감액 계산
    @Test
    fun calculatesMonthlySavings() {

        val result = MonthlySavingsCalculator.calculate(
            currentMonthlyTotalWon = 110000L,
            recommendedMonthlyTotalWon = 95000L
        )

        assertNotNull(result)
        assertEquals(15000L, result!!.monthlySavingsWon)
        assertEquals(13.636, result.savingsRatePercent, 0.01)
    }

    // [테스트 2] 추천 조합이 더 비싼 경우
    @Test
    fun detectsIncreasedSpending() {

        val result = MonthlySavingsCalculator.calculate(
            currentMonthlyTotalWon = 95000L,
            recommendedMonthlyTotalWon = 110000L
        )

        assertNotNull(result)
        assertEquals(-15000L, result!!.monthlySavingsWon)
    }

    // [테스트 3] 요금 정보가 없으면 계산하지 않음
    @Test
    fun returnsNullWhenCostIsMissing() {

        val result = MonthlySavingsCalculator.calculate(
            currentMonthlyTotalWon = 110000L,
            recommendedMonthlyTotalWon = null
        )

        assertNull(result)
    }

    // [테스트 4] 현재 지출이 0원이면 계산하지 않음
    @Test
    fun returnsNullWhenCurrentCostIsZero() {

        val result = MonthlySavingsCalculator.calculate(
            currentMonthlyTotalWon = 0L,
            recommendedMonthlyTotalWon = 50000L
        )

        assertNull(result)
    }
}