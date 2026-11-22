package com.example.suboptimizer.recommendation

// [추가] 월간 절감액 계산 결과
internal data class MonthlySavingsEstimate(

    // 현재 월 총지출
    val currentMonthlyTotalWon: Long,

    // 추천 조합의 월 총지출
    val recommendedMonthlyTotalWon: Long,

    // 절감액 (음수면 오히려 지출 증가)
    val monthlySavingsWon: Long,

    // 절감 비율
    val savingsRatePercent: Double
)

// [추가] 월간 절감액 계산기
internal object MonthlySavingsCalculator {

    fun calculate(
        currentMonthlyTotalWon: Long?,
        recommendedMonthlyTotalWon: Long?
    ): MonthlySavingsEstimate? {

        // [추가] 비용 데이터가 확인되지 않으면 계산하지 않음
        if (
            currentMonthlyTotalWon == null ||
            recommendedMonthlyTotalWon == null
        ) {
            return null
        }

        // [추가] 잘못된 금액 방지
        if (
            currentMonthlyTotalWon < 0L ||
            recommendedMonthlyTotalWon < 0L ||
            currentMonthlyTotalWon == 0L
        ) {
            return null
        }

        // [추가] 절감액 계산
        val savings =
            currentMonthlyTotalWon - recommendedMonthlyTotalWon

        // [추가] 절감 비율 계산
        val savingsRate =
            savings.toDouble() /
                    currentMonthlyTotalWon.toDouble() * 100.0

        return MonthlySavingsEstimate(
            currentMonthlyTotalWon = currentMonthlyTotalWon,
            recommendedMonthlyTotalWon = recommendedMonthlyTotalWon,
            monthlySavingsWon = savings,
            savingsRatePercent = savingsRate
        )
    }
}