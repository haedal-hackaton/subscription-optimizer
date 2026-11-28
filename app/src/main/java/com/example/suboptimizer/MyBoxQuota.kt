package com.example.suboptimizer

import java.math.RoundingMode

internal const val BYTES_PER_GB = 1_073_741_824L
private val capacityInput = Regex("""[0-9]{1,10}(?:\.[0-9]{1,2})?""")
private val personalToken = Regex("""mbx_pat_[A-Za-z0-9._~+/-]+={0,2}""")

internal data class MyBoxQuota(val usedBytes: Long, val quotaBytes: Long) {
    init {
        require(usedBytes >= 0 && quotaBytes > 0)
    }
}

internal fun parseMyBoxQuota(usageText: String, quotaText: String): MyBoxQuota {
    fun bytes(text: String): Long {
        val input = text.trim()
        require(capacityInput.matches(input)) { "용량을 GB 단위로 입력해 주세요. 소수점 아래 두 자리까지 입력할 수 있어요." }
        return try {
            input.toBigDecimal().multiply(BYTES_PER_GB.toBigDecimal())
                .setScale(0, RoundingMode.HALF_UP).longValueExact()
        } catch (_: ArithmeticException) {
            throw IllegalArgumentException("입력한 용량이 너무 커요.")
        }
    }
    val usedBytes = bytes(usageText)
    val quotaBytes = bytes(quotaText)
    require(quotaBytes > 0) { "전체 용량은 0GB보다 커야 해요." }
    return MyBoxQuota(usedBytes, quotaBytes)
}

internal fun formatMyBoxGb(bytes: Long): String =
    bytes.toBigDecimal().divide(BYTES_PER_GB.toBigDecimal(), 2, RoundingMode.HALF_UP)
        .stripTrailingZeros().toPlainString()

internal fun cleanMyBoxToken(value: String): String? =
    value.trim().takeIf { it.length <= 4096 && personalToken.matches(it) }

internal enum class MyBoxError { AUTH, ACCESS, OVER_QUOTA, RATE_LIMIT, UNAVAILABLE }

internal fun myBoxHttpError(status: Int): MyBoxError = when (status) {
    401 -> MyBoxError.AUTH
    403 -> MyBoxError.ACCESS
    429 -> MyBoxError.RATE_LIMIT
    507 -> MyBoxError.OVER_QUOTA
    else -> MyBoxError.UNAVAILABLE
}
