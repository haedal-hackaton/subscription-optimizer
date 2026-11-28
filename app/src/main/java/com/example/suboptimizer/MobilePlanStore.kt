package com.example.suboptimizer

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.mobilePlanDataStore by preferencesDataStore(name = "mobile_plan")

internal class MobilePlanStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.mobilePlanDataStore)

    private object Keys {
        val carrier = stringPreferencesKey("carrier")
        val planName = stringPreferencesKey("plan_name")
        val monthlyBillWon = longPreferencesKey("monthly_bill_won")
        val operatorName = stringPreferencesKey("operator_name")
        val network = stringPreferencesKey("network")
        val familyBundle = stringPreferencesKey("family_bundle")
        val familyPhones = intPreferencesKey("family_phones")
        val familyOption = stringPreferencesKey("family_option")
        val ktFamilyTotal = stringPreferencesKey("kt_family_total")
        val ktComparisonPlan = stringPreferencesKey("kt_comparison_plan")
    }

    val plan: Flow<MobilePlan> = dataStore.data.map(::decode)

    // Wait behind any write queued by the previous screen before restoring its form.
    suspend fun readAfterPendingWrites(): MobilePlan = decode(dataStore.updateData { it })

    private fun decode(preferences: Preferences): MobilePlan {
        val carrier = MobileCarrier.entries.firstOrNull { it.name == preferences[Keys.carrier] }
            ?: MobileCarrier.UNSPECIFIED
        val isMvno = carrier == MobileCarrier.MVNO
        val network = if (isMvno) {
            MobileNetwork.entries.firstOrNull { it.name == preferences[Keys.network] }
        } else {
            null
        }
        return MobilePlan(
            carrier = carrier,
            planName = preferences[Keys.planName],
            monthlyBillWon = preferences[Keys.monthlyBillWon],
            operatorName = if (isMvno) preferences[Keys.operatorName] else null,
            network = network ?: MobileNetwork.UNKNOWN,
            familyDiscount = FamilyDiscountSelection(
                bundle = FamilyBundle.entries.firstOrNull { it.name == preferences[Keys.familyBundle] } ?: FamilyBundle.UNKNOWN,
                phones = preferences[Keys.familyPhones],
                option = FamilyDiscountOption.entries.firstOrNull { it.name == preferences[Keys.familyOption] },
                ktTotal = KtFamilyTotal.entries.firstOrNull { it.name == preferences[Keys.ktFamilyTotal] }
            ).forCarrier(carrier),
            ktComparisonPlan = if (carrier == MobileCarrier.KT) {
                KtComparisonPlan.entries.firstOrNull { it.name == preferences[Keys.ktComparisonPlan] }
            } else null
        )
    }

    suspend fun save(plan: MobilePlan) {
        dataStore.edit { preferences ->
            if (plan.carrier == MobileCarrier.UNSPECIFIED) preferences.remove(Keys.carrier)
            else preferences[Keys.carrier] = plan.carrier.name

            plan.planName?.let { preferences[Keys.planName] = it } ?: preferences.remove(Keys.planName)
            plan.monthlyBillWon?.let { preferences[Keys.monthlyBillWon] = it }
                ?: preferences.remove(Keys.monthlyBillWon)
            plan.operatorName?.let { preferences[Keys.operatorName] = it }
                ?: preferences.remove(Keys.operatorName)

            if (plan.network == MobileNetwork.UNKNOWN) preferences.remove(Keys.network)
            else preferences[Keys.network] = plan.network.name

            val family = plan.familyDiscount.forCarrier(plan.carrier)
            if (family.bundle == FamilyBundle.UNKNOWN) preferences.remove(Keys.familyBundle)
            else preferences[Keys.familyBundle] = family.bundle.name
            family.phones?.let { preferences[Keys.familyPhones] = it } ?: preferences.remove(Keys.familyPhones)
            family.option?.let { preferences[Keys.familyOption] = it.name } ?: preferences.remove(Keys.familyOption)
            family.ktTotal?.let { preferences[Keys.ktFamilyTotal] = it.name } ?: preferences.remove(Keys.ktFamilyTotal)
            plan.ktComparisonPlan?.takeIf { plan.carrier == MobileCarrier.KT }
                ?.let { preferences[Keys.ktComparisonPlan] = it.name } ?: preferences.remove(Keys.ktComparisonPlan)
        }
    }

    suspend fun reset() {
        dataStore.edit { it.clear() }
    }
}
