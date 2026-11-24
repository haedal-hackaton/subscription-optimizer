package com.example.suboptimizer

import java.text.Normalizer
import java.time.DateTimeException
import java.time.LocalDate

internal data class WowBenefitCapture(val amountWon: Long, val period: ClosedRange<LocalDate>?)

private val wowHeading = Regex("와우|\\bWOW\\b", RegexOption.IGNORE_CASE)
private const val TOTAL_LABEL = """(?:와우\s*(?:멤버십\s*으로\s*절약\s*한\s*금액|혜택\s*(?:합계|총액))|총\s*절약\s*금액)"""
private const val WON_DIGITS = """[0-9]{1,3}(?:[ \t]*,[ \t]*[0-9]{3})+|[0-9]+"""
private val wowTotal = Regex(
    """^[ \t]*(?:WOW[ \t]+)?$TOTAL_LABEL\s*:?\s*(?:총\s*)?($WON_DIGITS)\s*원[ \t]*$""",
    setOf(RegexOption.MULTILINE, RegexOption.IGNORE_CASE)
)
private const val NUMERIC_DATE = """[0-9]{4}[ \t]*[./-][ \t]*[0-9]{1,2}[ \t]*[./-][ \t]*[0-9]{1,2}\.?"""
private const val KOREAN_DATE = """[0-9]{4}[ \t]*년[ \t]*[0-9]{1,2}[ \t]*월[ \t]*[0-9]{1,2}[ \t]*일"""
private const val PERIOD_LABEL = """(?:와우[ \t]*)?(?:혜택[ \t]*기간|집계[ \t]*기간|이용[ \t]*기간|기간)"""
private val benefitPeriod = Regex(
    """^[ \t]*($PERIOD_LABEL[ \t]*:?[ \t]*)?($NUMERIC_DATE|$KOREAN_DATE)[ \t]*[~∼～–—-][ \t]*($NUMERIC_DATE|$KOREAN_DATE)[ \t]*$""",
    RegexOption.MULTILINE
)
private val dateNumbers = Regex("[0-9]+")

internal fun parseWowBenefitCapture(recognizedText: String, today: LocalDate): WowBenefitCapture? {
    val text = Normalizer.normalize(recognizedText, Normalizer.Form.NFKC)
    if (!wowHeading.containsMatchIn(text)) return null
    val totalMatches = wowTotal.findAll(text).toList()
    val amount = totalMatches.map { total ->
        total.groupValues[1].filter { it in '0'..'9' }.toLongOrNull()
    }.distinct().singleOrNull() ?: return null

    // An unlabelled date range must be near the savings total to avoid capturing another section.
    val period = benefitPeriod.findAll(text).filter { candidate ->
        candidate.groupValues[1].isNotEmpty() || totalMatches.any { total ->
            val first = minOf(candidate.range.last, total.range.last)
            val last = maxOf(candidate.range.first, total.range.first)
            first < last && text.substring(first + 1, last).count { it == '\n' } <= 2
        }
    }.mapNotNull { candidate ->
        val start = captureDate(candidate.groupValues[2]) ?: return@mapNotNull null
        val end = captureDate(candidate.groupValues[3]) ?: return@mapNotNull null
        (start..end).takeIf { start <= today && !it.isEmpty() }
    }.distinct().singleOrNull()
    return WowBenefitCapture(amount, period)
}

private fun captureDate(text: String): LocalDate? {
    val (year, month, day) = dateNumbers.findAll(text).map { it.value.toInt() }.toList()
    return try {
        LocalDate.of(year, month, day)
    } catch (_: DateTimeException) {
        null
    }
}
