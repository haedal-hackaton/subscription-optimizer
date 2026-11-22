package com.example.suboptimizer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
internal fun MobilePlanScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { MobilePlanStore(context) }
    val scope = rememberCoroutineScope()

    var carrier by rememberSaveable { mutableStateOf(MobileCarrier.UNSPECIFIED) }
    var planName by rememberSaveable { mutableStateOf("") }
    var monthlyBill by rememberSaveable { mutableStateOf("") }
    var operatorName by rememberSaveable { mutableStateOf("") }
    var network by rememberSaveable { mutableStateOf(MobileNetwork.UNKNOWN) }
    var loaded by rememberSaveable { mutableStateOf(false) }
    var writePending by rememberSaveable { mutableStateOf(false) }
    var loadAttempt by remember { mutableIntStateOf(0) }
    var loadFailed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var amountError by remember { mutableStateOf<String?>(null) }
    var writeError by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun fillForm(plan: MobilePlan) {
        carrier = plan.carrier
        planName = plan.planName.orEmpty()
        monthlyBill = plan.monthlyBillWon?.toString().orEmpty()
        operatorName = plan.operatorName.orEmpty()
        network = plan.network
        amountError = null
    }

    LaunchedEffect(store, loadAttempt) {
        if (loaded && !writePending) return@LaunchedEffect
        loaded = false
        loadFailed = false
        try {
            val plan = if (writePending) store.readAfterPendingWrites() else store.plan.first()
            fillForm(plan)
            writePending = false
            loaded = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            loadFailed = true
        }
    }

    fun persist(successMessage: String, write: suspend () -> MobilePlan) {
        saving = true
        writePending = true
        writeError = false
        message = null
        scope.launch {
            try {
                fillForm(write())
                message = successMessage
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                writeError = true
            } finally {
                saving = false
            }
            writePending = false
        }
    }

    BackHandler { if (!saving) onBack() }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("통신사·요금제 정보 초기화") },
            text = { Text("저장된 통신사, 요금제, 통신요금 정보를 지울까요?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    persist("통신사·요금제 정보를 초기화했습니다.") {
                        store.reset()
                        MobilePlan()
                    }
                }) { Text("초기화") }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text("취소") }
            }
        )
    }

    Scaffold(containerColor = Color.Transparent) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DashboardPageHeader("통신사·요금제", onBack = onBack, backEnabled = !saving)
            when {
                loadFailed -> {
                    Text("저장된 정보를 불러오지 못했습니다.", color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = { loadAttempt++ }) { Text("다시 불러오기") }
                }
                !loaded || (writePending && !saving) ->
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                else -> {
                    val enabled = !saving
                    DashboardCard {
                        PlanOption(
                            "통신사", carrier, MobileCarrier.entries, { it.label }, enabled,
                            onSelected = {
                                carrier = it
                                message = null
                            }
                        )
                        OutlinedTextField(
                            value = planName,
                            onValueChange = {
                                planName = it
                                message = null
                            },
                            label = { Text("요금제명 (선택)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            enabled = enabled
                        )
                        OutlinedTextField(
                            value = monthlyBill,
                            onValueChange = {
                                monthlyBill = it
                                amountError = null
                                message = null
                            },
                            label = { Text("실제 월 통신요금 (원, 선택)") },
                            supportingText = { Text(amountError ?: "비워 두면 미입력으로 저장됩니다.") },
                            isError = amountError != null,
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            enabled = enabled
                        )
                        if (carrier == MobileCarrier.MVNO) {
                            OutlinedTextField(
                                value = operatorName,
                                onValueChange = {
                                    operatorName = it
                                    message = null
                                },
                                label = { Text("알뜰폰 사업자명 (선택)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                enabled = enabled
                            )
                            PlanOption(
                                "이용망", network, MobileNetwork.entries, { it.label }, enabled,
                                onSelected = {
                                    network = it
                                    message = null
                                }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            enabled = enabled,
                            onClick = {
                                message = null
                                writeError = false
                                val plan = try {
                                    MobilePlan.fromInput(carrier, planName, monthlyBill, operatorName, network)
                                } catch (error: IllegalArgumentException) {
                                    amountError = error.message
                                    return@Button
                                }
                                persist("통신사·요금제 정보를 저장했습니다.") {
                                    store.save(plan)
                                    plan
                                }
                            }
                        ) { Text("저장") }
                        OutlinedButton(
                            onClick = { confirmReset = true },
                            enabled = enabled
                        ) { Text("초기화") }
                    }
                    if (saving) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    if (writeError) {
                        Text("변경 사항을 저장하지 못했습니다. 다시 시도해 주세요.", color = MaterialTheme.colorScheme.error)
                    }
                    message?.let { Text(it) }
                }
            }
        }
    }
}

@Composable
private fun <T> PlanOption(
    label: String,
    selection: T,
    options: List<T>,
    optionLabel: (T) -> String,
    enabled: Boolean,
    onSelected: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled) {
            Text("$label · ${optionLabel(selection)}")
        }
        DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            for (option in options) {
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    onClick = {
                        expanded = false
                        onSelected(option)
                    }
                )
            }
        }
    }
}
