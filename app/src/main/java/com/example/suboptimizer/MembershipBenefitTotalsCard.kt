package com.example.suboptimizer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.io.IOException
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
internal fun MembershipBenefitTotalsCard(
    subscriptionId: String,
    service: CatalogService,
    store: SubscriptionStore,
    onWriteInProgressChanged: (Boolean) -> Unit
) {
    val colors = dashboardColors()
    val formatter = remember { NumberFormat.getIntegerInstance(Locale.KOREA) }
    val isNaver = service == CatalogService.NAVER_PLUS
    val amountLabel = if (isNaver) "확정 멤버십 추가 적립" else "확인한 와우 혜택"
    val unit = if (isNaver) "P" else "원"
    val scope = rememberCoroutineScope()
    val result by produceState<Result<List<MembershipBenefitTotal>>?>(null, store, subscriptionId) {
        try {
            store.membershipBenefitTotals(subscriptionId).collect { value = Result.success(it) }
        } catch (error: IOException) {
            value = Result.failure(error)
        }
    }
    var showEditor by remember(subscriptionId) { mutableStateOf(false) }
    var editing by remember(subscriptionId) { mutableStateOf<MembershipBenefitTotal?>(null) }
    var deleting by remember(subscriptionId) { mutableStateOf<MembershipBenefitTotal?>(null) }
    var writing by remember(subscriptionId) { mutableStateOf(false) }
    var error by remember(subscriptionId) { mutableStateOf<String?>(null) }

    fun write(action: suspend () -> Unit) {
        if (writing) return
        writing = true
        onWriteInProgressChanged(true)
        error = null
        scope.launch {
            try {
                action()
                showEditor = false
                deleting = null
            } catch (failure: IllegalArgumentException) {
                error = failure.message ?: "기록을 저장하지 못했어요."
            } catch (_: IOException) {
                error = "기록을 저장하지 못했어요. 다시 시도해 주세요."
            } finally {
                writing = false
                onWriteInProgressChanged(false)
            }
        }
    }

    DashboardCard {
        Text("이용 기간별 혜택 합계", style = MaterialTheme.typography.titleLarge)
        Text(
            "알림을 꺼두었거나 받지 못했다면 이용 기간마다 공식 내역에서 확인한 합계를 한 번만 입력하면 돼요.",
            color = colors.muted
        )
        Text(
            if (isNaver) {
                "Npay에서 확정된 네이버플러스 멤버십 추가 적립만 확인해 주세요. 알림에서 본 포인트와는 별도로 표시해요."
            } else {
                "쿠팡에서 확인한 와우 회원 할인 등 금액이 확인되는 혜택만 입력해 주세요. 개별 할인 기록과는 별도로 표시해요."
            },
            color = colors.muted,
            style = MaterialTheme.typography.bodySmall
        )
        val totals = result?.getOrNull()
        when {
            result == null -> Text("혜택 기록을 불러오고 있어요.", color = colors.muted)
            totals == null -> Text("혜택 기록을 불러오지 못했어요.", color = colors.urgent)
            totals.isEmpty() -> Text("기록 없음", color = colors.muted)
        }
        if (totals != null) {
            OutlinedButton(enabled = !writing, onClick = {
                error = null
                editing = null
                showEditor = true
            }) { Text("기간 합계 입력") }
            for (total in totals) {
                HorizontalDivider(color = colors.tile)
                Text("${total.start} ~ ${total.end}", color = colors.muted)
                Text("$amountLabel ${formatter.format(total.amount)}$unit", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(enabled = !writing, onClick = {
                        error = null
                        editing = total
                        showEditor = true
                    }) { Text("합계 수정") }
                    TextButton(enabled = !writing, onClick = {
                        error = null
                        deleting = total
                    }) { Text("합계 삭제") }
                }
            }
        }
    }

    if (showEditor) {
        val current = editing
        var start by remember { mutableStateOf(current?.start?.toString().orEmpty()) }
        var end by remember { mutableStateOf(current?.end?.toString().orEmpty()) }
        var amount by remember { mutableStateOf(current?.amount?.toString().orEmpty()) }
        AlertDialog(
            onDismissRequest = { if (!writing) showEditor = false },
            title = { Text(if (current == null) "기간 합계 입력" else "기간 합계 수정") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("공식 내역에서 확인한 이용 기간의 시작일과 마지막 날을 입력해 주세요.")
                    OutlinedTextField(
                        value = start, onValueChange = { start = it }, label = { Text("시작일 (YYYY-MM-DD)") },
                        singleLine = true, readOnly = current != null, enabled = !writing, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = end, onValueChange = { end = it }, label = { Text("마지막 날 (YYYY-MM-DD)") },
                        singleLine = true, readOnly = current != null, enabled = !writing, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = amount, onValueChange = { amount = it }, label = { Text("$amountLabel ($unit)") },
                        singleLine = true, enabled = !writing, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    error?.let { Text(it, color = colors.urgent) }
                }
            },
            confirmButton = {
                TextButton(enabled = !writing, onClick = {
                    write {
                        val total = parseMembershipBenefitTotal(start, end, amount, LocalDate.now())
                        store.saveMembershipBenefitTotal(subscriptionId, total)
                    }
                }) { Text("저장") }
            },
            dismissButton = { TextButton(enabled = !writing, onClick = { showEditor = false }) { Text("취소") } }
        )
    }

    deleting?.let { total ->
        AlertDialog(
            onDismissRequest = { if (!writing) deleting = null },
            title = { Text("기간 합계 삭제") },
            text = { Text(error ?: "${total.start} ~ ${total.end} 기간의 기록을 지울까요?") },
            confirmButton = {
                TextButton(enabled = !writing, onClick = {
                    write { store.deleteMembershipBenefitTotal(subscriptionId, total) }
                }) { Text("삭제") }
            },
            dismissButton = { TextButton(enabled = !writing, onClick = { deleting = null }) { Text("취소") } }
        )
    }
}
