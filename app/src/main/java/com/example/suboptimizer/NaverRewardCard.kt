package com.example.suboptimizer

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import java.io.IOException
import java.math.BigInteger
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
internal fun NaverRewardCard(
    store: NaverRewardStore,
    accessGranted: Boolean,
    today: LocalDate,
    zone: ZoneId,
    onOpenAccess: () -> Unit
) {
    val colors = dashboardColors()
    val scope = rememberCoroutineScope()
    val formatter = remember { NumberFormat.getIntegerInstance(Locale.KOREA) }
    val listenerActive by CoupangNotificationListener.listenerActive.collectAsState()
    val result by produceState<Result<NaverRewardSnapshot>?>(null, store) {
        try {
            store.snapshot.collect { value = Result.success(it) }
        } catch (error: IOException) {
            value = Result.failure(error)
        }
    }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    fun update(action: suspend () -> Unit) {
        if (saving) return
        saving = true
        saveError = false
        scope.launch {
            try {
                action()
            } catch (_: IOException) {
                saveError = true
            } finally {
                saving = false
            }
        }
    }

    DashboardCard {
        Text("네이버플러스 적립 알림", style = MaterialTheme.typography.titleLarge)
        Text(
            "감지를 켠 뒤 이 기기에 도착한 네이버·Npay 알림 중 멤버십 추가 적립이 명시된 알림만 확인해요. " +
                "알림 설정이나 문구에 따라 기록이 빠질 수 있어요. 공식 적립 합계는 Npay에서 확인할 수 있어요.",
            color = colors.muted,
            style = MaterialTheme.typography.bodySmall
        )
        val snapshot = result?.getOrNull()
        if (snapshot == null) {
            Text(
                if (result == null) "적립 알림 설정을 불러오고 있어요." else "적립 알림 기록을 불러오지 못했어요.",
                color = colors.muted
            )
        } else {
            val enabled = snapshot.enabledSince != null
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("적립 알림 감지", Modifier.weight(1f))
                Switch(
                    checked = enabled,
                    onCheckedChange = { checked -> update { store.setEnabled(checked) } },
                    enabled = !saving
                )
            }
            if (enabled) {
                Text(
                    when {
                        !accessGranted -> "기기 설정에서 ${stringResource(R.string.app_name)}의 알림 접근을 허용해 주세요."
                        !listenerActive -> "알림 접근 연결을 기다리고 있어요."
                        else -> "네이버·Npay 적립 알림을 기다리고 있어요."
                    },
                    color = colors.muted
                )
                if (!accessGranted) OutlinedButton(onClick = onOpenAccess) { Text("알림 접근 설정") }
            }

            val firstDate = today.minusDays(29)
            val recent = snapshot.credited.filter { event ->
                Instant.ofEpochMilli(event.atMillis).atZone(zone).toLocalDate() in firstDate..today
            }
            Text("최근 30일 알림에서 확인한 적립", style = MaterialTheme.typography.titleMedium)
            if (recent.isEmpty()) {
                Text("적립 번호가 확인된 알림 기록 없음", color = colors.muted)
            } else {
                val total = recent.fold(BigInteger.ZERO) { sum, event -> sum + BigInteger.valueOf(event.points) }
                Text("${formatter.format(total)}P · ${recent.size}건")
            }
            snapshot.latestWithoutReference?.let { event ->
                val date = Instant.ofEpochMilli(event.atMillis).atZone(zone).toLocalDate()
                Text("적립 번호가 없는 마지막 알림 · $date · ${formatter.format(event.points)}P", color = colors.muted)
                Text("중복 확인이 가능한 기록만 위 합계에 포함돼요.", color = colors.muted)
            }
            if (snapshot.credited.isNotEmpty() || snapshot.latestWithoutReference != null) {
                TextButton(enabled = !saving, onClick = { confirmClear = true }) { Text("적립 알림 기록 지우기") }
            }
        }
        if (saveError) Text("변경사항을 저장하지 못했어요.", color = colors.urgent)
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("적립 알림 기록 지우기") },
            text = { Text("이 기기에 관측된 네이버플러스 적립 알림 기록을 지울까요?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    update { store.clearHistory() }
                }) { Text("지우기") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("취소") } }
        )
    }
}
