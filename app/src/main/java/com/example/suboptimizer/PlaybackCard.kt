package com.example.suboptimizer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable
internal fun PlaybackCard(
    store: PlaybackStore,
    accessGranted: Boolean,
    today: LocalDate,
    onOpenAccess: () -> Unit
) {
    val colors = dashboardColors()
    val scope = rememberCoroutineScope()
    val service = store.service
    val name = store.playbackApp.displayName
    val status by remember(service) { PlaybackMonitor.statusFor(service) }.collectAsState()
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var selectedPeriod by rememberSaveable { mutableStateOf(UsagePeriod.WEEK) }
    var showMonthDays by rememberSaveable { mutableStateOf(false) }
    val result by produceState<Result<PlaybackSnapshot>?>(null, store) {
        try {
            store.snapshot.collect { value = Result.success(it) }
        } catch (error: IOException) {
            value = Result.failure(error)
        }
    }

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
        Text("$name 재생 시간", style = MaterialTheme.typography.titleLarge)
        Text(
            "재생 감지를 켠 뒤 이 기기에서 관측된 재생 시간이에요. 화면을 끄고 들은 시간도 감지할 수 있어요. " +
                "감지가 중단된 구간은 빠질 수 있어요. 날짜별 시간만 이 기기에 저장해요.",
            color = colors.muted,
            style = MaterialTheme.typography.bodySmall
        )
        if (service == CatalogService.MILLIE) {
            Text(
                "오디오북과 TTS 등 밀리의서재가 Android에 알린 재생이 함께 집계될 수 있어요.",
                color = colors.muted,
                style = MaterialTheme.typography.bodySmall
            )
        }
        val snapshot = result?.getOrNull()
        if (snapshot == null) {
            Text(
                if (result == null) "재생 감지 설정을 불러오고 있어요." else "재생 기록을 불러오지 못했어요.",
                color = colors.muted
            )
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("재생 감지", Modifier.weight(1f))
                Switch(
                    checked = snapshot.settings.enabled,
                    onCheckedChange = { enabled -> update { store.setEnabled(enabled) } },
                    enabled = !saving
                )
            }
            if (snapshot.settings.enabled) {
                Text(
                    when {
                        !accessGranted -> "기기 설정에서 ${stringResource(R.string.app_name)}에 알림 접근을 허용해 주세요."
                        status == PlaybackStatus.PLAYING -> "이 기기에서 $name 재생을 감지하고 있어요."
                        status == PlaybackStatus.READY -> "$name 재생을 기다리고 있어요."
                        status == PlaybackStatus.UNAVAILABLE -> "현재 재생 상태를 읽거나 저장할 수 없어요."
                        else -> "재생 감지 연결을 기다리고 있어요."
                    },
                    color = colors.muted
                )
                if (!accessGranted || status == PlaybackStatus.WAITING) {
                    OutlinedButton(onClick = onOpenAccess) { Text("알림 접근 설정") }
                }
            }

            val hasMonthView = store.historyPeriod == UsagePeriod.MONTH
            val period = if (hasMonthView) selectedPeriod else UsagePeriod.WEEK
            if (hasMonthView) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (option in UsagePeriod.entries) {
                        FilterChip(
                            selected = period == option,
                            onClick = { selectedPeriod = option },
                            label = { Text("${option.days}일") }
                        )
                    }
                }
            }
            val summary = remember(snapshot.dailyMillis, today, period) {
                observedPlaybackPeriod(snapshot.dailyMillis, today, period)
            }
            Text(
                "최근 ${period.days}일 · " + (summary.totalMillis?.let(::formatUsageDuration) ?: "관측 기록 없음"),
                style = MaterialTheme.typography.titleMedium
            )
            if (period == UsagePeriod.MONTH) {
                Text("관측 기록 ${summary.observedDays}/${period.days}일", color = colors.muted)
                TextButton(onClick = { showMonthDays = !showMonthDays }) {
                    Text(if (showMonthDays) "일별 기록 접기" else "일별 기록 보기")
                }
            }
            if (period == UsagePeriod.WEEK || showMonthDays) {
                for ((date, millis) in summary.dailyMillis.entries.reversed()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(if (date == today) "오늘" else date.toString(), color = colors.muted)
                        Text(millis?.let(::formatUsageDuration) ?: "관측 기록 없음")
                    }
                }
            }
            if (snapshot.dailyMillis.isNotEmpty()) {
                TextButton(enabled = !saving, onClick = { confirmClear = true }) { Text("재생 기록 지우기") }
            }
        }
        if (saveError) Text("변경사항을 저장하지 못했어요.", color = colors.urgent)
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("$name 재생 기록 지우기") },
            text = { Text("이 기기에 저장된 $name 재생 시간을 지울까요?") },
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
