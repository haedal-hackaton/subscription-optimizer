package com.example.suboptimizer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId

internal val discoveryChargeSaver = listSaver<DetectedSubscriptionCharge?, Any>(
    save = { charge -> charge?.let { listOf(it.payment.service.id, it.payment.amountWon, it.observedAtMillis) }.orEmpty() },
    restore = { values ->
        val service = CatalogService.fromId(values[0] as String) ?: return@listSaver null
        DetectedSubscriptionCharge(DetectedSubscriptionPayment(service, values[1] as Long), values[2] as Long)
    }
)

@Composable
internal fun SubscriptionDiscoverySettingsCard(
    snapshot: SubscriptionDiscoverySnapshot?,
    loadFailed: Boolean,
    hasAccess: Boolean,
    listenerActive: Boolean,
    writing: Boolean,
    onSetEnabled: (Boolean) -> Unit,
    onOpenAccess: () -> Unit
) {
    val colors = dashboardColors()
    val enabled = snapshot?.enabledSince != null
    val featureName = "등록 안 된 구독 결제 찾기"
    DashboardCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(featureName, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Switch(
                checked = enabled,
                onCheckedChange = onSetEnabled,
                enabled = snapshot != null && !writing,
                modifier = Modifier.semantics { contentDescription = featureName }
            )
        }
        Text(
            "켜면 ${subscriptionPaymentSources.values.joinToString("·")}에서 새로 받은 알림을 확인해요. " +
                "서비스명과 원화 금액, 정기결제 완료가 모두 표시된 알림만 홈에 보여줘요.",
            color = colors.muted
        )
        Text(
            "서비스명·금액·알림 시각만 기기에 저장해요. 후보는 30일 동안 볼 수 있고, 기능을 끄면 기록이 삭제돼요.",
            color = colors.muted,
            style = MaterialTheme.typography.bodyMedium
        )
        when {
            loadFailed -> Text("구독 결제 찾기 설정을 불러오지 못했어요.", color = colors.urgent)
            snapshot == null -> Text("설정을 불러오는 중이에요.", color = colors.muted)
            enabled && !hasAccess -> {
                Text("새 결제 알림을 확인하려면 Android 알림 접근을 허용해 주세요.", color = colors.muted)
                FilledTonalButton(onClick = onOpenAccess, modifier = Modifier.fillMaxWidth()) {
                    Text("알림 접근 설정")
                }
            }
            enabled && !listenerActive -> Text("기기의 알림 접근 연결을 기다리고 있어요.", color = colors.muted)
        }
    }
}

@Composable
internal fun SubscriptionDiscoveryHomeCard(
    charge: DetectedSubscriptionCharge,
    formattedAmount: String,
    writing: Boolean,
    onRegister: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = dashboardColors()
    val date = Instant.ofEpochMilli(charge.observedAtMillis).atZone(ZoneId.systemDefault()).toLocalDate()
    DashboardCard {
        Text("등록하지 않은 구독 결제가 있어요", style = MaterialTheme.typography.titleMedium)
        Text("${charge.payment.service.displayName} · ${formattedAmount}원", style = MaterialTheme.typography.titleLarge)
        Text("${date.monthValue}월 ${date.dayOfMonth}일 결제 알림", color = colors.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onRegister, enabled = !writing) { Text("등록 확인") }
            TextButton(onClick = onDismiss, enabled = !writing) { Text("숨기기") }
        }
    }
}
