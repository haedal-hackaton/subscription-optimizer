package com.example.suboptimizer

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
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
            network = network ?: MobileNetwork.UNKNOWN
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
        }
    }

    suspend fun reset() {
        dataStore.edit { it.clear() }
    }
}
