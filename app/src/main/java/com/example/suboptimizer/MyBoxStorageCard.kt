package com.example.suboptimizer

import android.content.ClipboardManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.io.IOException
import java.security.GeneralSecurityException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlinx.coroutines.launch

@Composable
internal fun MyBoxStorageCard(store: MyBoxStore, today: LocalDate, refreshOnOpen: Boolean = true) {
    val colors = dashboardColors()
    val scope = rememberCoroutineScope()
    val reading by produceState<Result<MyBoxStorage>?>(null, store) {
        try {
            store.storage.collect { value = Result.success(it) }
        } catch (error: IOException) {
            value = Result.failure(error)
        }
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var dialog by rememberSaveable { mutableStateOf(MyBoxDialog.NONE) }
    val storage = reading?.getOrNull()

    fun update(closeDialog: Boolean = false, action: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                action()
                if (closeDialog) dialog = MyBoxDialog.NONE
            } catch (failure: MyBoxRequestException) {
                error = when (failure.error) {
                    MyBoxError.AUTH -> "토큰이 잘못됐거나 만료됐어요. 새 토큰으로 연결해 주세요."
                    MyBoxError.ACCESS -> "MYBOX에서 조회를 허용하지 않았어요. 토큰과 계정 상태를 확인해 주세요."
                    MyBoxError.OVER_QUOTA -> "MYBOX 용량을 초과해 조회할 수 없어요. 내 이용 현황에서 확인해 주세요."
                    MyBoxError.RATE_LIMIT -> "요청이 많아 잠시 뒤 다시 조회해 주세요."
                    MyBoxError.UNAVAILABLE -> "MYBOX 용량을 조회하지 못했어요. 잠시 뒤 다시 시도해 주세요."
                }
            } catch (_: IOException) {
                error = "연결 상태를 확인한 뒤 다시 시도해 주세요."
            } catch (_: GeneralSecurityException) {
                error = "저장된 연결을 사용할 수 없어요. 새 토큰으로 다시 연결해 주세요."
            } catch (failure: IllegalArgumentException) {
                error = failure.message
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(store, refreshOnOpen) {
        if (refreshOnOpen) update { store.refresh(onlyIfStale = true) }
    }

    fun openDialog(next: MyBoxDialog) {
        error = null
        dialog = next
    }

    DashboardCard {
        Text("MYBOX 저장공간", style = MaterialTheme.typography.titleLarge)
        Text("이 기기에 MYBOX 계정 하나를 연결해 사용량을 확인할 수 있어요.", color = colors.muted)
        when {
            reading == null -> Text("저장공간 기록을 불러오고 있어요.", color = colors.muted)
            storage == null -> Text("저장공간 기록을 불러오지 못했어요.", color = colors.urgent)
            storage.connected -> {
                storage.automatic?.let { MyBoxReadingText("최근 공식 조회", it) }
                OutlinedButton(enabled = !busy, onClick = { update { store.refresh() } }) { Text("용량 새로고침") }
                val recent = remember(storage.officialHistory, today) { recentMyBoxHistory(storage.officialHistory, today) }
                MyBoxHistorySection(recent)
                TextButton(enabled = !busy, onClick = { openDialog(MyBoxDialog.CONNECT) }) { Text("토큰 변경") }
                TextButton(enabled = !busy, onClick = { openDialog(MyBoxDialog.DISCONNECT) }) { Text("연결 해제") }
            }
            else -> OutlinedButton(enabled = !busy, onClick = { openDialog(MyBoxDialog.CONNECT) }) { Text("MYBOX 연결") }
        }
        if (storage != null) {
            storage.manual?.let { MyBoxReadingText("직접 입력한 기록", it) }
            TextButton(enabled = !busy, onClick = { openDialog(MyBoxDialog.MANUAL) }) {
                Text(if (storage.manual == null) "용량 직접 입력" else "직접 입력한 용량 수정")
            }
            if (storage.manual != null) {
                TextButton(enabled = !busy, onClick = { update { store.clearManual() } }) { Text("직접 입력한 기록 삭제") }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (dialog == MyBoxDialog.NONE) error?.let { Text(it, color = colors.urgent) }
    }

    val dismiss = { if (!busy) openDialog(MyBoxDialog.NONE) }
    when (dialog) {
        MyBoxDialog.NONE -> Unit
        MyBoxDialog.CONNECT -> MyBoxConnectionDialog(storage?.connected == true, busy, error, dismiss) { token ->
            update(closeDialog = true) { store.connect(token) }
        }
        MyBoxDialog.MANUAL -> MyBoxManualDialog(storage?.manual?.quota, busy, error, dismiss) { used, quota ->
            update(closeDialog = true) { store.saveManual(parseMyBoxQuota(used, quota)) }
        }
        MyBoxDialog.DISCONNECT -> AlertDialog(
            onDismissRequest = dismiss,
            title = { Text("MYBOX 연결 해제") },
            text = { Text(error ?: "이 기기에서 토큰과 날짜별 공식 조회 기록을 지울까요? 토큰 자체는 MYBOX 웹에서 삭제할 수 있어요.") },
            confirmButton = {
                TextButton(enabled = !busy, onClick = { update(closeDialog = true) { store.disconnect() } }) {
                    Text("연결 해제")
                }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = dismiss) { Text("취소") } }
        )
    }
}

private enum class MyBoxDialog { NONE, CONNECT, MANUAL, DISCONNECT }

@Composable
private fun MyBoxHistorySection(recent: Map<LocalDate, MyBoxReading>) {
    val colors = dashboardColors()
    var expanded by rememberSaveable { mutableStateOf(false) }
    val dateFormat = remember { DateTimeFormatter.ofPattern("M월 d일") }
    Text("최근 30일 용량 추이", style = MaterialTheme.typography.titleMedium)
    val change = myBoxChangeBytes(recent)
    if (change == null) {
        Text(
            if (recent.isEmpty()) "최근 30일에 성공한 공식 조회 기록이 없어요."
            else "조회 기록이 다른 날짜에 한 번 더 쌓이면 용량 변화를 볼 수 있어요.",
            color = colors.muted
        )
    } else {
        val first = recent.entries.first()
        val last = recent.entries.last()
        Text(
            "${first.key.format(dateFormat)} ${formatMyBoxGb(first.value.quota.usedBytes)}GB → " +
                "${last.key.format(dateFormat)} ${formatMyBoxGb(last.value.quota.usedBytes)}GB",
            color = colors.muted
        )
        val amount = formatMyBoxGb(abs(change))
        val difference = if (amount == "0") "0.01GB 미만" else "${amount}GB"
        Text(when {
            change > 0 -> "사용량 $difference 증가"
            change < 0 -> "사용량 $difference 감소"
            else -> "사용량 변화 없음"
        })
    }
    if (recent.isNotEmpty()) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "날짜별 용량 접기" else "날짜별 용량 보기 · ${recent.size}일")
        }
        if (expanded) {
            for ((day, reading) in recent.entries.reversed()) {
                val used = formatMyBoxGb(reading.quota.usedBytes)
                val quota = formatMyBoxGb(reading.quota.quotaBytes)
                Text("${day.format(dateFormat)} · ${used}GB / ${quota}GB")
            }
        }
    }
}

@Composable
private fun MyBoxReadingText(source: String, reading: MyBoxReading) {
    val quota = reading.quota
    val date = Instant.ofEpochMilli(reading.checkedAtMillis).atZone(ZoneId.systemDefault())
    val time = date.format(DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm"))
    Text("$source · $time", color = dashboardColors().muted, style = MaterialTheme.typography.bodySmall)
    Text("${formatMyBoxGb(quota.usedBytes)}GB / ${formatMyBoxGb(quota.quotaBytes)}GB 사용 중", style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun MyBoxConnectionDialog(
    replacing: Boolean,
    busy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConnect: (String) -> Unit
) {
    val context = LocalContext.current
    val links = LocalUriHandler.current
    var token by remember { mutableStateOf("") }
    var linkFailed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (replacing) "MYBOX 토큰 변경" else "MYBOX 연결") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("MYBOX 웹에서 설정 → 계정 및 개인 액세스 토큰 관리 → 토큰 생성을 눌러 복사해 주세요.")
                Text("MYBOX 토큰으로 파일도 관리할 수 있어요. SubOptimizer는 용량만 조회하고 토큰은 이 기기에 암호화해 보관해요.")
                if (replacing) Text("새 연결에 성공하면 공식 조회 기록을 새로 시작해요.")
                TextButton(enabled = !busy, onClick = {
                    linkFailed = runCatching { links.openUri("https://mybox.naver.com/") }.isFailure
                }) { Text("MYBOX 웹 열기") }
                if (linkFailed) Text("브라우저에서 MYBOX 웹을 열어 주세요.", color = dashboardColors().urgent)
                OutlinedTextField(
                    value = token, onValueChange = { token = it }, label = { Text("개인 액세스 토큰") },
                    enabled = !busy, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation()
                )
                error?.let { Text(it, color = dashboardColors().urgent) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                val value = token.ifBlank {
                    context.getSystemService(ClipboardManager::class.java)?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                }
                onConnect(value)
            }) { Text(if (token.isBlank()) "붙여넣고 연결" else "연결") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("취소") } }
    )
}

@Composable
private fun MyBoxManualDialog(
    current: MyBoxQuota?, busy: Boolean, error: String?, onDismiss: () -> Unit, onSave: (String, String) -> Unit
) {
    var used by rememberSaveable { mutableStateOf(current?.usedBytes?.let(::formatMyBoxGb).orEmpty()) }
    var quota by rememberSaveable { mutableStateOf(current?.quotaBytes?.let(::formatMyBoxGb).orEmpty()) }
    val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("MYBOX 용량 직접 입력") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("MYBOX의 내 이용 현황에 표시된 용량을 입력해 주세요.")
                OutlinedTextField(
                    value = used, onValueChange = { used = it }, label = { Text("사용 중인 용량 (GB)") },
                    keyboardOptions = decimal, enabled = !busy, singleLine = true
                )
                OutlinedTextField(
                    value = quota, onValueChange = { quota = it }, label = { Text("전체 용량 (GB)") },
                    keyboardOptions = decimal, enabled = !busy, singleLine = true
                )
                error?.let { Text(it, color = dashboardColors().urgent) }
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = { onSave(used, quota) }) { Text("저장") } },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("취소") } }
    )
}
