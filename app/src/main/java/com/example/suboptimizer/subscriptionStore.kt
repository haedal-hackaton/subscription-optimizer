package com.example.suboptimizer

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.UUID

// 같은 저장소는 앱 안에서 하나의 DataStore 인스턴스를 사용합니다.
private val Context.subscriptionDataStore by preferencesDataStore(
    name = "subscriptions"
)

// Serialize subscription edits with claiming and posting reminders in this process.
private val subscriptionMutationMutex = Mutex()
private const val USAGE_INSIGHT_KEY_PREFIX = "usage_insight:"

enum class BillingCycle {
    MONTHLY,
    YEARLY
}

// amountWon은 선택한 결제 주기 한 번에 실제로 내는 원화 금액입니다.
// 예: 연간 결제라면 1년치 결제액을 저장합니다.
data class Subscription(
    val serviceName: String,
    val amountWon: Long,
    val billingCycle: BillingCycle,
    val nextPaymentDate: LocalDate,
    val id: String = UUID.randomUUID().toString(),
    val appPackageName: String? = null,
    val catalogServiceId: String? = null
) {
    init {
        require(serviceName.isNotBlank()) {
            "서비스명을 입력해 주세요."
        }
        require(amountWon > 0) {
            "결제 금액은 0원보다 커야 합니다."
        }
        require(id.isNotBlank()) {
            "구독 식별자가 없습니다."
        }
    }
}

class SubscriptionStore internal constructor(
    private val dataStore: DataStore<Preferences>
) {
    constructor(context: Context) : this(context.applicationContext.subscriptionDataStore)

    private val subscriptionsKey =
        stringPreferencesKey("subscriptions_json")

    private val deliveredRemindersKey = stringSetPreferencesKey("delivered_payment_reminders")

    // 저장 내용이 바뀌면 새 목록을 전달합니다.
    val subscriptions: Flow<List<Subscription>> =
        dataStore.data
            .map { preferences -> preferences[subscriptionsKey] }
            .distinctUntilChanged()
            .map(::decode)

    internal val usageInsightLearning: Flow<Map<String, UsageInsightLearning>> =
        dataStore.data.map { preferences ->
            preferences.asMap().keys.mapNotNull { key ->
                val id = key.name.takeIf { it.startsWith(USAGE_INSIGHT_KEY_PREFIX) }
                    ?.removePrefix(USAGE_INSIGHT_KEY_PREFIX) ?: return@mapNotNull null
                readUsageInsight(preferences, id)?.let { id to it }
            }.toMap()
        }.distinctUntilChanged()

    internal suspend fun recordUsageInsightShown(expected: Subscription, today: LocalDate) {
        dataStore.edit { preferences ->
            val current = decode(preferences[subscriptionsKey]).firstOrNull { it.id == expected.id } ?: return@edit
            if (current.affectsUsageInsightComparedTo(expected) || current.appPackageName != expected.appPackageName) return@edit
            val previous = readUsageInsight(preferences, current.id) ?: UsageInsightLearning()
            val updated = previous.recordShown(today)
            if (updated != previous) preferences[usageInsightKey(current.id)] = updated.toPreference()
        }
    }

    internal suspend fun advanceUsageInsights(today: LocalDate) {
        dataStore.edit { preferences ->
            val ids = preferences.asMap().keys.filter { it.name.startsWith(USAGE_INSIGHT_KEY_PREFIX) }
                .map { it.name.removePrefix(USAGE_INSIGHT_KEY_PREFIX) }
            for (id in ids) {
                val current = readUsageInsight(preferences, id) ?: continue
                val updated = current.at(today)
                if (current != updated) preferences[usageInsightKey(id)] = updated.toPreference()
            }
        }
    }

    private fun usageInsightKey(id: String) = stringPreferencesKey(USAGE_INSIGHT_KEY_PREFIX + id)

    private fun readUsageInsight(preferences: Preferences, id: String): UsageInsightLearning? {
        val fields = preferences[usageInsightKey(id)]?.split('|', limit = 3) ?: return null
        val threshold = fields.getOrNull(0)?.toIntOrNull()?.takeIf { it in 30..40 } ?: return null
        val day = fields.getOrNull(1)?.toLongOrNull()?.let(LocalDate::ofEpochDay)
        val pending = fields.getOrNull(2)?.toBooleanStrictOrNull() ?: return null
        return UsageInsightLearning(threshold, day, pending)
    }

    private fun UsageInsightLearning.toPreference(): String =
        "${thresholdPercent}|${lastShownOn?.toEpochDay()?.toString().orEmpty()}|${awaitingChange}"

    private fun Subscription.affectsUsageInsightComparedTo(other: Subscription): Boolean =
        amountWon != other.amountWon || billingCycle != other.billingCycle ||
            catalogServiceId != other.catalogServiceId || serviceName != other.serviceName

    suspend fun add(subscription: Subscription) = add(subscription, onlyIfUnregistered = null)

    internal suspend fun add(
        subscription: Subscription,
        onlyIfUnregistered: CatalogService?
    ): Unit = subscriptionMutationMutex.withLock {
        dataStore.edit { preferences ->
            val current = decode(preferences[subscriptionsKey])

            require(current.none { it.id == subscription.id }) {
                "이미 저장된 구독입니다."
            }
            require(onlyIfUnregistered?.isRegisteredIn(current) != true) {
                "이미 등록된 서비스입니다."
            }

            preferences[subscriptionsKey] =
                encode(current + subscription)
        }
    }

    suspend fun update(subscription: Subscription): Unit = subscriptionMutationMutex.withLock {
        dataStore.edit { preferences ->
            val current = decode(preferences[subscriptionsKey])

            val previous = requireNotNull(current.firstOrNull { it.id == subscription.id }) {
                "수정할 구독 정보를 찾을 수 없습니다."
            }
            if (subscription.catalogServiceId != previous.catalogServiceId) {
                require(preferences[membershipTotalsKey(subscription.id)] == null) {
                    "이용 기간 합계가 남아 있어요. 서비스를 바꾸려면 합계 기록을 먼저 정리해 주세요."
                }
            }
            if (previous.catalogServiceId == CatalogService.COUPANG_WOW.id &&
                subscription.catalogServiceId != previous.catalogServiceId
            ) {
                require(preferences[wowBenefitsKey(subscription.id)] == null) {
                    "와우 혜택 기록이 남아 있어 서비스를 바꿀 수 없어요. 별도 구독을 등록하거나 혜택 기록을 먼저 정리해 주세요."
                }
            }

            val updated = current.map { existing ->
                if (existing.id == subscription.id) {
                    subscription
                } else {
                    existing
                }
            }

            preferences[subscriptionsKey] = encode(updated)
            if (subscription.affectsUsageInsightComparedTo(previous)) {
                readUsageInsight(preferences, subscription.id)?.let { learning ->
                    preferences[usageInsightKey(subscription.id)] =
                        learning.onRegistrationChanged(LocalDate.now()).toPreference()
                }
            }
        }
    }

    suspend fun delete(subscriptionId: String): Unit = subscriptionMutationMutex.withLock {
        dataStore.edit { preferences ->
            val current = decode(preferences[subscriptionsKey])

            preferences[subscriptionsKey] = encode(
                current.filterNot { it.id == subscriptionId }
            )
            preferences.remove(wowBenefitsKey(subscriptionId))
            preferences.remove(membershipTotalsKey(subscriptionId))
            preferences.remove(usageInsightKey(subscriptionId))
        }
    }

    internal fun membershipBenefitTotals(subscriptionId: String): Flow<List<MembershipBenefitTotal>> =
        dataStore.data.map { it[membershipTotalsKey(subscriptionId)] }
            .distinctUntilChanged().map(::decodeMembershipTotals)

    internal suspend fun saveMembershipBenefitTotal(subscriptionId: String, total: MembershipBenefitTotal) {
        editMembershipTotals(subscriptionId) { current -> withMembershipBenefitTotal(current, total) }
    }

    internal suspend fun deleteMembershipBenefitTotal(subscriptionId: String, total: MembershipBenefitTotal) {
        editMembershipTotals(subscriptionId) { current ->
            current.filterNot { it.start == total.start && it.end == total.end }
        }
    }

    private suspend fun editMembershipTotals(
        subscriptionId: String,
        editRecords: (List<MembershipBenefitTotal>) -> List<MembershipBenefitTotal>
    ) {
        dataStore.edit { preferences ->
            val subscription = decode(preferences[subscriptionsKey]).firstOrNull { it.id == subscriptionId }
            require(subscription?.let(::membershipBenefitService) != null) { "멤버십 구독을 찾을 수 없어요." }
            val key = membershipTotalsKey(subscriptionId)
            val updated = editRecords(decodeMembershipTotals(preferences[key]))
            if (updated.isEmpty()) preferences.remove(key)
            else preferences[key] = updated.mapTo(mutableSetOf()) { "${it.start}|${it.end}|${it.amount}" }
        }
    }

    private fun membershipTotalsKey(subscriptionId: String) = stringSetPreferencesKey("membership_totals_$subscriptionId")

    private fun decodeMembershipTotals(values: Set<String>?): List<MembershipBenefitTotal> =
        values.orEmpty().map { stored ->
            val (start, end, amount) = stored.split('|', limit = 3)
            MembershipBenefitTotal(LocalDate.parse(start), LocalDate.parse(end), amount.toLong())
        }.sortedByDescending { it.start }

    internal fun wowBenefits(subscriptionId: String): Flow<List<WowBenefit>> =
        dataStore.data
            .map { it[wowBenefitsKey(subscriptionId)] }
            .distinctUntilChanged()
            .map(::decodeWowBenefits)

    internal suspend fun saveWowBenefit(subscriptionId: String, record: WowBenefit, isEdit: Boolean) {
        editWowBenefits(subscriptionId) { records ->
            val exists = records.any { it.id == record.id }
            if (isEdit) {
                require(exists) { "수정할 혜택 기록을 찾을 수 없어요." }
                records.map { if (it.id == record.id) record else it }
            } else {
                require(!exists) { "이미 저장한 혜택 기록이에요." }
                records + record
            }
        }
    }

    internal suspend fun deleteWowBenefit(subscriptionId: String, recordId: String) {
        editWowBenefits(subscriptionId) { records -> records.filterNot { it.id == recordId } }
    }

    private suspend fun editWowBenefits(
        subscriptionId: String,
        editRecords: (List<WowBenefit>) -> List<WowBenefit>
    ) {
        dataStore.edit { preferences ->
            val subscription = decode(preferences[subscriptionsKey]).firstOrNull { it.id == subscriptionId }
            require(subscription?.catalogServiceId == CatalogService.COUPANG_WOW.id) {
                "쿠팡 와우 구독 정보를 찾을 수 없어요."
            }
            val key = wowBenefitsKey(subscriptionId)
            val updated = editRecords(decodeWowBenefits(preferences[key]))
            if (updated.isEmpty()) preferences.remove(key)
            else preferences[key] = encodeWowBenefits(updated)
        }
    }

    private fun wowBenefitsKey(subscriptionId: String) = stringPreferencesKey("wow_benefits_$subscriptionId")

    private fun encodeWowBenefits(records: List<WowBenefit>): String =
        JSONArray().apply {
            for (record in records) {
                put(JSONObject().apply {
                    put("id", record.id)
                    put("date", record.date.toString())
                    put("amountWon", record.amountWon.toString())
                })
            }
        }.toString()

    private fun decodeWowBenefits(raw: String?): List<WowBenefit> {
        if (raw == null) return emptyList()
        val records = JSONArray(raw)
        return List(records.length()) { index ->
            val item = records.getJSONObject(index)
            WowBenefit(
                date = LocalDate.parse(item.getString("date")),
                amountWon = item.getString("amountWon").toLong(),
                id = item.getString("id")
            )
        }
    }

    internal suspend fun deliverDueReminders(
        today: () -> LocalDate = { LocalDate.now() },
        post: (RegisteredPaymentReminder) -> Boolean
    ) = subscriptionMutationMutex.withLock {
        val preferences = dataStore.data.first()
        val subscriptions = decode(preferences[subscriptionsKey])
        val delivered = preferences[deliveredRemindersKey].orEmpty()

        for (subscription in subscriptions) {
            val selectedDate = today()
            val reminder = duePaymentReminder(subscription, selectedDate, delivered) ?: continue

            // Persist before posting so a worker restart cannot send the same alert again.
            dataStore.edit { current ->
                current[deliveredRemindersKey] = current[deliveredRemindersKey].orEmpty() + reminder.key
            }
            if (today() != selectedDate || !post(reminder)) {
                dataStore.edit { current ->
                    current[deliveredRemindersKey] = current[deliveredRemindersKey].orEmpty() - reminder.key
                }
            }
        }
    }

    private fun encode(items: List<Subscription>): String {
        val array = JSONArray()

        items.forEach { subscription ->
            val item = JSONObject().apply {
                put("id", subscription.id)
                put("serviceName", subscription.serviceName)
                subscription.catalogServiceId?.let { put("catalogServiceId", it) }
                subscription.appPackageName?.let { packageName ->
                    put("appPackageName", packageName)
                }
                // 금액은 정수 문자열로 보관해 소수점 변환을 피합니다.
                put("amountWon", subscription.amountWon.toString())

                put("billingCycle", subscription.billingCycle.name)
                put(
                    "nextPaymentDate",
                    subscription.nextPaymentDate.toString()
                )
            }

            array.put(item)
        }

        return JSONObject().apply {
            put("version", 1)
            put("items", array)
        }.toString()
    }

    private fun decode(raw: String?): List<Subscription> {
        // 최초 실행처럼 아직 저장된 값이 없을 때만 빈 목록입니다.
        if (raw == null) return emptyList()

        val root = JSONObject(raw)

        require(root.getInt("version") == 1) {
            "지원하지 않는 구독 저장 형식입니다."
        }

        val array = root.getJSONArray("items")
        val result = mutableListOf<Subscription>()

        for (index in 0 until array.length()) {
            val item = array.getJSONObject(index)

            val amount = item.getString("amountWon").toLongOrNull()
                ?: error("저장된 결제 금액을 읽을 수 없습니다.")

            result += Subscription(
                id = item.getString("id"),
                serviceName = item.getString("serviceName"),
                amountWon = amount,
                billingCycle = BillingCycle.valueOf(
                    item.getString("billingCycle")
                ),
                nextPaymentDate = LocalDate.parse(
                    item.getString("nextPaymentDate")
                ),
                appPackageName = item.optString(
                    "appPackageName",
                    ""
                ).takeIf { it.isNotBlank() },
                catalogServiceId = item.optString("catalogServiceId", "").takeIf { it.isNotBlank() }
            )
        }

        require(result.map { it.id }.distinct().size == result.size) {
            "저장된 구독 식별자가 중복되어 있습니다."
        }

        return result
    }
}
