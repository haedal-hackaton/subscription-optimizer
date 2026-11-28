package com.example.suboptimizer

import java.security.MessageDigest

internal const val NAVER_APP_PACKAGE = "com.nhn.android.search"
internal val NAVER_REWARD_PACKAGES = setOf(NAVER_APP_PACKAGE, "com.naverfin.payapp")

internal data class NaverRewardNotice(val points: Long, val referenceKey: String?)

private const val LABEL = """네이버\s*플러스\s*멤버십\s*추가\s*적립(?:\s*포인트|금)?"""
private const val PREFIX = """(?:\[(?:Npay|네이버페이)\]\s*)?"""
private const val POINTS = """([0-9]{1,3}(?:,[0-9]{3})+|[0-9]+)\s*(?:P|포인트|원)(?:이|가)?"""
private const val CONFIRMED = """\s*(?:(?:적립|지급)\s*(?:완료|(?:되었|됐)습니다)|확정(?:\s*(?:되었|됐)습니다)?)[.!]?"""
private val fullCredit = Regex("""^$PREFIX$LABEL\s*[:：]?\s*$POINTS$CONFIRMED$""", RegexOption.IGNORE_CASE)
private val creditLabel = Regex("""^$PREFIX$LABEL\s*[:：]?$""", RegexOption.IGNORE_CASE)
private val labelledAmount = Regex("""^$POINTS$CONFIRMED$""", RegexOption.IGNORE_CASE)
private val excluded = Regex("""예정|회수|취소|환불""")
private val reference = Regex("""^적립\s*(?:내역\s*)?번호\s*[:：#]?\s*([0-9A-Za-z_-]{6,64})$""")

internal fun parseNaverRewardNotice(packageName: String, title: String, body: String, expanded: String): NaverRewardNotice? {
    if (packageName !in NAVER_REWARD_PACKAGES) return null
    val lines = listOf(title, body, expanded).flatMap { it.lineSequence().map(String::trim).toList() }
    if (lines.any(excluded::containsMatchIn)) return null
    val hasLabel = creditLabel.matches(title.trim())
    val amounts = lines.mapNotNull { line ->
        (fullCredit.matchEntire(line) ?: labelledAmount.matchEntire(line)?.takeIf { hasLabel })
            ?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull()
    }.distinct()
    val points = amounts.singleOrNull()?.takeIf { it > 0L } ?: return null
    val references = lines.mapNotNull { reference.matchEntire(it)?.groupValues?.get(1) }.distinct()
    val key = references.singleOrNull()?.let { id ->
        MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
    }
    return NaverRewardNotice(points, key)
}
