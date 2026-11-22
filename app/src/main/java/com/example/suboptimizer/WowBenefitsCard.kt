package com.example.suboptimizer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private data class WowBenefitEditor(val existing: WowBenefit?, val date: String, val amount: String)

@Composable
internal fun rememberWowBenefitItems(
    subscription: Subscription,
    store: SubscriptionStore,
    onWriteInProgressChanged: (Boolean) -> Unit
): LazyListScope.() -> Unit {
    val colors = dashboardColors()
    val scope = rememberCoroutineScope()
    val money = remember { NumberFormat.getIntegerInstance(Locale.KOREA) }
    val period = remember(subscription) { wowBenefitPeriod(subscription) }
    var records by remember { mutableStateOf<List<WowBenefit>?>(null) }
    var loadError by remember { mutableStateOf(false) }
    var loadAttempt by remember { mutableIntStateOf(0) }
    var editor by remember { mutableStateOf<WowBenefitEditor?>(null) }
    var deleteTarget by remember { mutableStateOf<WowBenefit?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(store, subscription.id, loadAttempt) {
        loadError = false
        records = null
        try {
            store.wowBenefits(subscription.id).collect { entries ->
                records = entries.sortedByDescending { it.date }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            loadError = true
        }
    }

    fun saveChange(write: suspend () -> Unit) {
        if (saving) return
        saving = true
        onWriteInProgressChanged(true)
        error = null
        scope.launch {
            try {
                write()
                editor = null
                deleteTarget = null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "혜택 기록을 저장하지 못했어요. 다시 시도해 주세요."
            } finally {
                saving = false
                onWriteInProgressChanged(false)
            }
        }
    }

    editor?.let { draft ->
        AlertDialog(
            onDismissRequest = { if (!saving) editor = null },
            title = { Text(if (draft.existing == null) "와우 혜택 기록" else "와우 혜택 수정") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = draft.date,
                        onValueChange = {
                            editor = draft.copy(date = it)
                            error = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !saving,
                        label = { Text("혜택 날짜 (YYYY-MM-DD)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = draft.amount,
                        onValueChange = {
                            editor = draft.copy(amount = it)
                            error = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !saving,
                        label = { Text("와우 회원 할인액 (원)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    error?.let { Text(it, color = colors.urgent) }
                }
            },
            confirmButton = {
                TextButton(enabled = !saving, onClick = {
                    val benefit = try {
                        parseWowBenefit(draft.date, draft.amount, LocalDate.now(), draft.existing?.id)
                    } catch (invalid: IllegalArgumentException) {
                        error = invalid.message
                        return@TextButton
                    }
                    saveChange { store.saveWowBenefit(subscription.id, benefit, isEdit = draft.existing != null) }
                }) { Text("저장") }
            },
            dismissButton = {
                TextButton(enabled = !saving, onClick = { editor = null }) { Text("취소") }
            }
        )
    }

    deleteTarget?.let { record ->
        AlertDialog(
            onDismissRequest = { if (!saving) deleteTarget = null },
            title = { Text("혜택 기록 삭제") },
            text = {
                Column {
                    Text("${record.date}에 기록한 ${money.format(record.amountWon)}원 할인을 지울까요?")
                    error?.let { Text(it, color = colors.urgent) }
                }
            },
            confirmButton = {
                TextButton(enabled = !saving, onClick = {
                    saveChange { store.deleteWowBenefit(subscription.id, record.id) }
                }) { Text("삭제") }
            },
            dismissButton = {
                TextButton(enabled = !saving, onClick = { deleteTarget = null }) { Text("취소") }
            }
        )
    }

    val saved = records
    return {
        item(key = "wow-benefits") {
            DashboardCard {
                Text("쿠팡 와우 혜택", style = MaterialTheme.typography.titleLarge)
                Text("주문에서 확인한 와우 회원 할인액만 기록해 주세요.", color = colors.muted)
                when {
                    loadError -> {
                        Text("혜택 기록을 불러오지 못했어요.", color = colors.urgent)
                        TextButton(onClick = { loadAttempt++ }) { Text("다시 불러오기") }
                    }
                    saved == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    else -> {
                        DashboardCard(containerColor = colors.tile) {
                            Text("등록한 결제 주기 기준", color = colors.muted, style = MaterialTheme.typography.labelLarge)
                            Text(
                                "${period.start}부터 ${period.endExclusive} 전까지",
                                style = MaterialTheme.typography.bodySmall
                            )
                            BenefitAmount("등록 구독료", "${money.format(subscription.amountWon)}원")
                            val total = period.totalWon(saved)
                            BenefitAmount(
                                "입력한 혜택 합계",
                                total?.let { "${money.format(it)}원" } ?: "혜택 기록 없음"
                            )
                        }
                        FilledTonalButton(onClick = {
                            error = null
                            editor = WowBenefitEditor(null, LocalDate.now().toString(), "")
                        }, enabled = !saving) { Text("혜택 기록 추가") }
                    }
                }
            }
        }
        if (saved != null) {
            if (saved.isNotEmpty()) {
                item(key = "wow-benefits-history") {
                    Text("전체 혜택 기록", style = MaterialTheme.typography.titleLarge, color = colors.text)
                }
            }
            items(saved, key = { "wow-benefit:${it.id}" }) { record ->
                DashboardCard {
                    Text(
                        "${record.date} · ${money.format(record.amountWon)}원",
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (record.date !in period) {
                        Text("기준 기간 외", color = colors.muted, style = MaterialTheme.typography.labelMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(enabled = !saving, onClick = {
                            error = null
                            editor = WowBenefitEditor(record, record.date.toString(), record.amountWon.toString())
                        }) { Text("수정") }
                        TextButton(enabled = !saving, onClick = {
                            error = null
                            deleteTarget = record
                        }) { Text("삭제", color = colors.urgent) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BenefitAmount(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}
