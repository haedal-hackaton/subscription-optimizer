package com.example.suboptimizer

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class CoupangMonitoring(
    val snapshot: CoupangOrderSnapshot?,
    val accessGranted: Boolean,
    val listenerConnected: Boolean,
    val today: LocalDate,
    val zone: ZoneId
) {
    val activeSince: Long?
        get() = snapshot?.startedAtMillis?.takeIf {
            snapshot.enabled && accessGranted && listenerConnected
        }
}

@Composable
internal fun CoupangOrderSettingsCard(
    monitoring: CoupangMonitoring,
    message: String?,
    writing: Boolean,
    onSetEnabled: (Boolean) -> Unit,
    onOpenAccess: () -> Unit,
    onClearHistory: () -> Unit
) {
    val colors = dashboardColors()
    var confirmClear by remember { mutableStateOf(false) }
    val snapshot = monitoring.snapshot

    DashboardCard {
        Text("쿠팡 주문 알림 집계", style = MaterialTheme.typography.titleLarge)
        Text(
            "알림 접근을 허용하면 쿠팡 앱의 주문 결제 완료·취소 알림에서만 기록을 집계해요. " +
                "알림 원문과 결제 금액은 저장하지 않고, 중복 확인용 식별값과 받은 시각·상태만 이 기기에 보관해요.",
            color = colors.muted,
            style = MaterialTheme.typography.bodyMedium
        )
        when {
            snapshot == null && message == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            snapshot == null -> Unit
            !snapshot.enabled -> {
                Button(enabled = !writing, onClick = { onSetEnabled(true) }) {
                    Text("자동 집계 켜기")
                }
            }
            else -> {
                val status = when {
                    !monitoring.accessGranted -> "기기에서 알림 접근을 허용해 주세요."
                    monitoring.activeSince == null -> "알림 연결을 기다리고 있어요."
                    else -> "쿠팡 주문 알림을 집계하고 있어요."
                }
                Text(status, color = colors.muted)
                OutlinedButton(onClick = onOpenAccess, enabled = !writing) { Text("알림 접근 설정") }
                TextButton(enabled = !writing, onClick = { onSetEnabled(false) }) {
                    Text("자동 집계 끄기")
                }
            }
        }
        if (!snapshot?.orders.isNullOrEmpty()) {
            TextButton(enabled = !writing, onClick = { confirmClear = true }) {
                Text("주문 알림 집계 지우기", color = colors.urgent)
            }
        }
        message?.let { Text(it, color = colors.urgent) }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("주문 알림 집계 지우기") },
            text = { Text("이 앱에 저장된 쿠팡 주문 알림 집계를 지울까요? 직접 입력한 와우 혜택 기록은 유지돼요.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClearHistory()
                }) { Text("지우기") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("취소") }
            }
        )
    }
}

@Composable
internal fun CoupangOrderActivityCard(monitoring: CoupangMonitoring, onOpenSettings: () -> Unit) {
    val colors = dashboardColors()
    val snapshot = monitoring.snapshot
    val periods = remember(snapshot, monitoring.today, monitoring.zone) {
        coupangOrderPeriods(snapshot?.orders.orEmpty(), monitoring.today, monitoring.zone)
    }
    val startedAt = monitoring.activeSince
    val fullWindowStart = periods.first().start.atStartOfDay(monitoring.zone).toInstant().toEpochMilli()
    val latest = periods.last()
    val todayCount = remember(snapshot, monitoring.today, monitoring.zone) {
        snapshot?.orders.orEmpty().count {
            it.status == CoupangOrderStatus.PAID &&
                Instant.ofEpochMilli(it.observedAtMillis).atZone(monitoring.zone).toLocalDate() == monitoring.today
        }
    }
    DashboardCard {
        Text("쿠팡 주문 빈도", style = MaterialTheme.typography.titleLarge)
        Text(
            "이 기기에서 받은 알림으로 확인한 주문만 집계해요. 누락된 알림이 있을 수 있어요.",
            color = colors.muted
        )
        if (startedAt == null || startedAt > fullWindowStart) {
            val text = when {
                snapshot == null -> "주문 집계 상태를 확인하고 있어요."
                !snapshot.enabled -> "설정에서 주문 알림 자동 집계를 켤 수 있어요."
                startedAt == null -> "현재 알림을 집계할 수 없어요. 알림 접근 설정을 확인해 주세요."
                else -> "28일 구간 3개를 비교할 수 있도록 알림을 모으고 있어요."
            }
            Text(text, color = colors.muted)
            Text(
                "어제까지 28일에 확인한 주문 · " + if (latest.count > 0) "${latest.count}건" else "확인 기록 없음",
                style = MaterialTheme.typography.titleMedium
            )
            if (startedAt == null) {
                TextButton(onClick = onOpenSettings) { Text("주문 알림 설정 열기") }
            }
        } else {
            for (period in periods) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "${period.start} ~ ${period.endInclusive}",
                        modifier = Modifier.weight(1f),
                        color = colors.muted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(if (period.count > 0) "${period.count}건" else "확인 기록 없음")
                }
            }
        }
        if (snapshot != null) {
            Text(
                "오늘 확인한 주문 · " + if (todayCount > 0) "${todayCount}건" else "확인 기록 없음",
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted
            )
        }
    }
}

@Composable
internal fun CoupangOrderInsightCard(decline: CoupangOrderDecline, onReceiptGuide: () -> Unit) {
    val background = Color(0xFF192A48)
    val foreground = Color(0xFFF2F5FC)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = background,
        contentColor = foreground
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text("절약 인사이트", color = Color(0xFFC4D2F4), fontWeight = FontWeight.SemiBold)
            Text("쿠팡 와우 구독을 점검해 보세요", style = MaterialTheme.typography.titleLarge)
            Text(
                "쿠팡 알림에서 확인한 주문이 28일 구간별로 ${decline.counts.joinToString(" → ") { "${it}건" }}으로 줄었어요.",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                "구독료와 실제 혜택을 비교하려면 쿠팡 영수증과 주문 상세에서 와우 할인·배송 혜택을 확인해 보세요.",
                color = Color(0xFFC4D2F4),
                style = MaterialTheme.typography.bodySmall
            )
            TextButton(onClick = onReceiptGuide, colors = ButtonDefaults.textButtonColors(contentColor = foreground)) {
                Text("영수증 확인 방법 ›")
            }
        }
    }
}
