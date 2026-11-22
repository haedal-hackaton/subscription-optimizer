package com.example.suboptimizer

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.time.Duration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.coupangOrderDataStore by preferencesDataStore(name = "coupang_orders")

internal data class CoupangOrderSnapshot(
    val enabled: Boolean,
    val startedAtMillis: Long?,
    val orders: List<CoupangObservedOrder>
)

internal class CoupangOrderStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.coupangOrderDataStore)

    private val enabledKey = booleanPreferencesKey("enabled")
    private val startedAtKey = longPreferencesKey("observation_started_at")
    private val ordersKey = stringSetPreferencesKey("orders")

    val snapshot: Flow<CoupangOrderSnapshot> = dataStore.data.map { preferences ->
        CoupangOrderSnapshot(
            enabled = preferences[enabledKey] == true,
            startedAtMillis = preferences[startedAtKey],
            orders = decode(preferences)
        )
    }

    suspend fun setEnabled(enabled: Boolean, connectedAt: Long?) {
        dataStore.edit { preferences ->
            if (preferences[enabledKey] == enabled) return@edit
            preferences[enabledKey] = enabled
            preferences.remove(startedAtKey)
            if (enabled && connectedAt != null) preferences[startedAtKey] = connectedAt
        }
    }

    suspend fun listenerChanged(connectedAt: Long?) {
        dataStore.edit { preferences ->
            preferences.remove(startedAtKey)
            if (preferences[enabledKey] == true && connectedAt != null) {
                preferences[startedAtKey] = connectedAt
            }
        }
    }

    suspend fun clearHistory(connectedAt: Long?) {
        dataStore.edit { preferences ->
            preferences.remove(ordersKey)
            preferences.remove(startedAtKey)
            if (preferences[enabledKey] == true && connectedAt != null) {
                preferences[startedAtKey] = connectedAt
            }
        }
    }

    suspend fun record(notice: CoupangOrderNotice, observedAtMillis: Long) {
        dataStore.edit { preferences ->
            if (preferences[enabledKey] != true) return@edit
            val start = preferences[startedAtKey] ?: return@edit
            if (observedAtMillis < start) return@edit

            val cutoff = observedAtMillis - Duration.ofDays(120).toMillis()
            val orders = decode(preferences).filter { it.observedAtMillis >= cutoff }
                .associateByTo(mutableMapOf()) { it.orderKey }
            orders[notice.orderKey] = updateCoupangOrder(orders[notice.orderKey], notice, observedAtMillis)
            preferences[ordersKey] = orders.values.mapTo(mutableSetOf()) {
                "${it.orderKey}|${it.observedAtMillis}|${it.status.name}"
            }
        }
    }

    private fun decode(preferences: Preferences): List<CoupangObservedOrder> =
        preferences[ordersKey].orEmpty().map { value ->
            val (key, timestamp, status) = value.split('|', limit = 3)
            CoupangObservedOrder(key, timestamp.toLong(), CoupangOrderStatus.valueOf(status))
        }
}
