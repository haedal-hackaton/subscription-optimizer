package com.example.suboptimizer

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal val subscriptionPaymentSources = mapOf(
    "com.android.vending" to "Google Play",
    "com.kbcard.cxh.appcard" to "KB Pay",
    "com.shcard.smartpay" to "신한 SOL페이",
    "net.ib.android.smcard" to "모니모"
)

private val paymentServiceAliases = mapOf(
    CatalogService.NETFLIX to listOf("Netflix", "넷플릭스"),
    CatalogService.YOUTUBE_PREMIUM to listOf("YouTube Premium", "유튜브 프리미엄", "유튜브프리미엄"),
    CatalogService.TVING to listOf("TVING", "티빙"),
    CatalogService.SPOTIFY to listOf("Spotify", "Spotify Premium", "스포티파이", "스포티파이 프리미엄"),
    CatalogService.COUPANG_WOW to listOf("쿠팡 와우", "쿠팡와우", "와우 멤버십"),
    CatalogService.NAVER_PLUS to listOf("네이버플러스", "네이버 플러스"),
    CatalogService.CHATGPT to listOf("ChatGPT Plus", "챗GPT 플러스"),
    CatalogService.MILLIE to listOf("밀리의서재", "밀리의 서재"),
    CatalogService.NAVER_MYBOX to listOf("MYBOX+", "MYBOX 플러스", "네이버 마이박스 플러스")
)

private val paymentServicePatterns = paymentServiceAliases.mapValues { (_, aliases) ->
    val names = aliases.joinToString("|") { Regex.escape(it) }
    Regex("""(?<![\p{L}\p{N}])(?:$names)(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)
}
private val recurringPayment = Regex(
    """정기\s*(?:결제|구독)|구독\s*(?:갱신|결제)|자동\s*갱신|\b(?:recurring payment|subscription (?:payment|renewal|renewed))\b""",
    RegexOption.IGNORE_CASE
)
private val completedPayment = Regex(
    """승인|결제\s*(?:완료|성공|됐|되었|되었습니다)|\b(?:approved|paid|payment (?:complete[d]?|successful))\b""",
    RegexOption.IGNORE_CASE
)
private val unsupportedNotice = Regex(
    """예정|취소|환불|실패|거절|거부|보류|미승인|미결제|승인\s*(?:요청|설정)|무료\s*체험|한도|잔액|누적|할인\s*(?:금액|예정)|적립\s*(?:금액|예정)|유튜브\s*프리미엄\s*라이트|\b(?:pending|scheduled|request(?:ed)?|cancel(?:led|ed|lation)?|refund(?:ed)?|failed|declined|denied|trial|balance|lite|downgrade)\b""",
    RegexOption.IGNORE_CASE
)
private val wonAmount = Regex("""(?<![\d,.])([+−-]\s*)?([\d,.]+)\s*원""")
private val validWonNumber = Regex("""\d{1,3}(?:,\d{3})+|\d+""")

internal data class DetectedSubscriptionPayment(val service: CatalogService, val amountWon: Long)

internal fun parseSubscriptionPayment(
    sourcePackage: String,
    title: String,
    body: String,
    expandedBody: String
): DetectedSubscriptionPayment? {
    if (sourcePackage !in subscriptionPaymentSources) return null
    val text = Normalizer.normalize(listOf(title, body, expandedBody).joinToString("\n"), Normalizer.Form.NFKC)
    if (unsupportedNotice.containsMatchIn(text) ||
        !recurringPayment.containsMatchIn(text) || !completedPayment.containsMatchIn(text)
    ) return null

    val service = paymentServicePatterns.filterValues { it.containsMatchIn(text) }.keys.singleOrNull() ?: return null
    val amounts = mutableSetOf<Long>()
    for (match in wonAmount.findAll(text)) {
        val (sign, number) = match.destructured
        if (sign.isNotEmpty() || !validWonNumber.matches(number)) return null
        val amount = number.replace(",", "").toLongOrNull()?.takeIf { it > 0 } ?: return null
        amounts.add(amount)
    }
    return DetectedSubscriptionPayment(service, amounts.singleOrNull() ?: return null)
}

internal fun CatalogService.isRegisteredIn(subscriptions: List<Subscription>): Boolean {
    val names = (paymentServiceAliases[this].orEmpty() + displayName).map(::normalizedServiceName)
    return subscriptions.any { existing ->
        val registeredService = CatalogService.fromId(existing.catalogServiceId)
        if (registeredService != null) registeredService == this
        else normalizedServiceName(existing.serviceName) in names
    }
}

private fun normalizedServiceName(value: String): String =
    Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase(Locale.ROOT).filterNot(Char::isWhitespace)

internal data class DetectedSubscriptionCharge(
    val payment: DetectedSubscriptionPayment,
    val observedAtMillis: Long,
    val dismissed: Boolean = false,
    val snoozedUntilMillis: Long? = null
) {
    val expiresAtMillis: Long get() = observedAtMillis + TimeUnit.DAYS.toMillis(30)

    fun isSnoozedAt(nowMillis: Long): Boolean = snoozedUntilMillis?.let { nowMillis < it } == true
}

internal data class SubscriptionDiscoverySnapshot(
    val enabledSince: Long?,
    val charges: List<DetectedSubscriptionCharge>
) {
    fun available(subscriptions: List<Subscription>, nowMillis: Long): List<DetectedSubscriptionCharge> =
        reviewable(subscriptions, nowMillis).filter { !it.dismissed && !it.isSnoozedAt(nowMillis) }

    fun reviewable(subscriptions: List<Subscription>, nowMillis: Long): List<DetectedSubscriptionCharge> {
        if (enabledSince == null) return emptyList()
        return charges.filter { charge ->
            nowMillis in charge.observedAtMillis until charge.expiresAtMillis &&
                !charge.payment.service.isRegisteredIn(subscriptions)
        }.sortedByDescending { it.observedAtMillis }
    }
}

private val Context.subscriptionDiscoveryDataStore by preferencesDataStore("subscription_discovery")

internal class SubscriptionDiscoveryStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.subscriptionDiscoveryDataStore)

    private val enabledKey = longPreferencesKey("enabled_since")
    private val chargesKey = stringSetPreferencesKey("charges")

    val snapshot = dataStore.data.map { preferences ->
        SubscriptionDiscoverySnapshot(preferences[enabledKey], decode(preferences[chargesKey]))
    }.distinctUntilChanged()

    suspend fun setEnabled(enabled: Boolean, nowMillis: Long = System.currentTimeMillis()) {
        dataStore.edit { preferences ->
            if (enabled) {
                if (preferences[enabledKey] == null) preferences[enabledKey] = nowMillis
            } else {
                preferences.remove(enabledKey)
                preferences.remove(chargesKey)
            }
        }
    }

    suspend fun record(payment: DetectedSubscriptionPayment, postedAtMillis: Long) {
        dataStore.edit { preferences ->
            val enabledSince = preferences[enabledKey] ?: return@edit
            if (postedAtMillis < enabledSince) return@edit
            val entries = decode(preferences[chargesKey]).filter { it.expiresAtMillis > postedAtMillis }
            val previous = entries.firstOrNull { it.payment.service == payment.service }
            if (previous != null) {
                val elapsed = postedAtMillis - previous.observedAtMillis
                if (elapsed <= 0 || (previous.payment == payment && elapsed < TimeUnit.DAYS.toMillis(1))) {
                    return@edit
                }
            }
            preferences[chargesKey] = encode(
                entries.filterNot { it.payment.service == payment.service } +
                    DetectedSubscriptionCharge(payment, postedAtMillis)
            )
        }
    }

    suspend fun clearHistory(nowMillis: Long = System.currentTimeMillis()) {
        dataStore.edit { preferences ->
            preferences[enabledKey]?.let { enabledSince ->
                preferences[enabledKey] = maxOf(enabledSince, nowMillis)
            }
            preferences.remove(chargesKey)
        }
    }

    suspend fun dismiss(charge: DetectedSubscriptionCharge) =
        updateCharge(charge) { it.copy(dismissed = true, snoozedUntilMillis = null) }

    suspend fun snooze(charge: DetectedSubscriptionCharge, nowMillis: Long = System.currentTimeMillis()) =
        updateCharge(charge) { it.copy(snoozedUntilMillis = nowMillis + TimeUnit.DAYS.toMillis(1)) }

    private suspend fun updateCharge(
        charge: DetectedSubscriptionCharge,
        transform: (DetectedSubscriptionCharge) -> DetectedSubscriptionCharge
    ) {
        dataStore.edit { preferences ->
            val entries = decode(preferences[chargesKey])
            val updated = entries.map { current ->
                if (!current.dismissed && current.payment == charge.payment && current.observedAtMillis == charge.observedAtMillis) {
                    transform(current)
                } else current
            }
            if (updated != entries) preferences[chargesKey] = encode(updated)
        }
    }

    private fun encode(charges: List<DetectedSubscriptionCharge>): Set<String> =
        charges.mapTo(mutableSetOf()) {
            val base = "${it.payment.service.id}|${it.payment.amountWon}|${it.observedAtMillis}|${it.dismissed}"
            it.snoozedUntilMillis?.let { until -> "$base|$until" } ?: base
        }

    private fun decode(values: Set<String>?): List<DetectedSubscriptionCharge> = values.orEmpty().mapNotNull { entry ->
        val fields = entry.split('|', limit = 5)
        val service = CatalogService.fromId(fields.getOrNull(0)) ?: return@mapNotNull null
        val amount = fields.getOrNull(1)?.toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
        val observedAt = fields.getOrNull(2)?.toLongOrNull() ?: return@mapNotNull null
        val dismissed = fields.getOrNull(3)?.toBooleanStrictOrNull() ?: return@mapNotNull null
        val snoozedUntil = fields.getOrNull(4)?.toLongOrNull()
        DetectedSubscriptionCharge(DetectedSubscriptionPayment(service, amount), observedAt, dismissed, snoozedUntil)
    }
}
