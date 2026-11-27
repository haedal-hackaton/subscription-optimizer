package com.example.suboptimizer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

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
    onOpenAccess: () -> Unit,
    onClearHistory: () -> Unit
) {
    val colors = dashboardColors()
    val enabled = snapshot?.enabledSince != null
    val switchLabel = "결제 알림에서 후보 찾기"
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    DashboardCard {
        Text("미등록 구독 자동 발견", style = MaterialTheme.typography.titleLarge)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(switchLabel, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(
                checked = enabled,
                onCheckedChange = onSetEnabled,
                enabled = snapshot != null && !writing,
                modifier = Modifier.semantics { contentDescription = switchLabel }
            )
        }
        Text(
            "켜면 ${subscriptionPaymentSources.values.joinToString("·")}에서 새로 받은 알림을 확인해요. " +
                "서비스명과 원화 금액, 정기결제 완료가 모두 표시된 알림에서 후보를 찾아요.",
            color = colors.muted
        )
        Text(
            "서비스명·금액·알림 시각만 기기에 저장해요. 후보는 내 구독에서 30일 동안 볼 수 있고, 기능을 끄면 발견 기록이 삭제돼요.",
            color = colors.muted,
            style = MaterialTheme.typography.bodyMedium
        )
        when {
            loadFailed -> Text("구독 결제 찾기 설정을 불러오지 못했어요.", color = colors.urgent)
            snapshot == null -> Text("설정을 불러오는 중이에요.", color = colors.muted)
            enabled && !hasAccess -> Text("새 결제 알림을 확인하려면 알림 접근을 허용해 주세요.", color = colors.muted)
            enabled && !listenerActive -> Text("기기의 알림 접근 연결을 기다리고 있어요.", color = colors.muted)
        }
        FilledTonalButton(onClick = onOpenAccess, modifier = Modifier.fillMaxWidth()) {
            Text(if (hasAccess) "Android 알림 접근 · 허용됨" else "Android 알림 접근 · 허용 필요")
        }
        TextButton(onClick = { confirmClear = true }, enabled = !writing && snapshot?.charges.orEmpty().isNotEmpty()) {
            Text("발견 기록 모두 삭제")
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("발견 기록 삭제") },
            text = { Text("보관 중인 후보와 무시 기록을 모두 삭제할까요?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        onClearHistory()
                    },
                    enabled = !writing
                ) { Text("삭제") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("취소") } }
        )
    }
}

@Composable
internal fun SubscriptionDiscoveryReceipts(
    charges: List<DetectedSubscriptionCharge>,
    writing: Boolean,
    formattedAmount: (Long) -> String,
    onRegister: (DetectedSubscriptionCharge) -> Unit,
    onDismiss: (DetectedSubscriptionCharge) -> Unit,
    onSnooze: (DetectedSubscriptionCharge) -> Unit,
    reviewTimeMillis: Long? = null
) {
    if (charges.isEmpty()) return
    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }
    val index = selectedIndex.coerceAtMost(charges.lastIndex)
    val charge = charges[index]
    val snoozed = reviewTimeMillis != null && charge.isSnoozedAt(reviewTimeMillis)
    val status = when {
        charge.dismissed -> "무시한 후보"
        snoozed -> "나중에 보기로 한 후보"
        else -> null
    }
    SubscriptionDiscoveryReceiptCard(
        charge = charge,
        formattedAmount = formattedAmount(charge.payment.amountWon),
        status = status,
        writing = writing,
        onRegister = { onRegister(charge) },
        onDismiss = if (charge.dismissed) null else ({ onDismiss(charge) }),
        onSnooze = if (charge.dismissed || snoozed) null else ({ onSnooze(charge) }),
        nextLabel = if (charges.size > 1) "${index + 1} / ${charges.size} · 다음 후보 ›" else null,
        onNext = { selectedIndex = (index + 1) % charges.size }
    )
}

@Composable
private fun SubscriptionDiscoveryReceiptCard(
    charge: DetectedSubscriptionCharge,
    formattedAmount: String,
    status: String?,
    writing: Boolean,
    onRegister: () -> Unit,
    onDismiss: (() -> Unit)?,
    onSnooze: (() -> Unit)?,
    nextLabel: String?,
    onNext: () -> Unit
) {
    val colors = dashboardColors()
    val received = Instant.ofEpochMilli(charge.observedAtMillis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("M월 d일 HH:mm", Locale.KOREA))
    val headerColor = Color(0xFF263E6B)
    Surface(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surface) {
        Column {
            Surface(color = headerColor, contentColor = Color.White) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DashboardIcon(DashboardGlyph.CARD, Color(0xFFD8E4FF))
                    Text("구독으로 추정되는 결제", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    WalletMascot(Modifier.size(44.dp))
                }
            }
            Surface(color = colors.tile, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(charge.payment.service.displayName, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text("${formattedAmount}원", style = MaterialTheme.typography.titleLarge)
                    }
                    Text("알림 수신 · $received", color = colors.muted, style = MaterialTheme.typography.bodySmall)
                    status?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodySmall) }
                }
            }
            Canvas(Modifier.fillMaxWidth().height(1.dp)) {
                drawLine(
                    colors.muted.copy(alpha = 0.55f), Offset(0f, center.y), Offset(size.width, center.y),
                    strokeWidth = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
                )
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
                if (nextLabel != null) {
                    TextButton(onClick = onNext, enabled = !writing, modifier = Modifier.align(Alignment.End)) { Text(nextLabel) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    onSnooze?.let { TextButton(onClick = it, enabled = !writing) { Text("나중에") } }
                    onDismiss?.let { TextButton(onClick = it, enabled = !writing) { Text("무시") } }
                    Button(onClick = onRegister, enabled = !writing) { Text("등록하기") }
                }
            }
        }
    }
}
