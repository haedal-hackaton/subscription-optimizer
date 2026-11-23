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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.util.Locale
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
    var familyBundle by rememberSaveable { mutableStateOf(FamilyBundle.UNKNOWN) }
    var familyPhones by rememberSaveable { mutableStateOf<Int?>(null) }
    var familyOption by rememberSaveable { mutableStateOf<FamilyDiscountOption?>(null) }
    var ktFamilyTotal by rememberSaveable { mutableStateOf<KtFamilyTotal?>(null) }
    var ktComparisonPlan by rememberSaveable { mutableStateOf<KtComparisonPlan?>(null) }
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
        familyBundle = plan.familyDiscount.bundle
        familyPhones = plan.familyDiscount.phones
        familyOption = plan.familyDiscount.option
        ktFamilyTotal = plan.familyDiscount.ktTotal
        ktComparisonPlan = plan.ktComparisonPlan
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
            text = { Text("저장된 통신사, 요금제, 통신요금과 결합 할인 정보를 지울까요?") },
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
                                if (carrier != it) {
                                    familyBundle = FamilyBundle.UNKNOWN
                                    familyPhones = null
                                    familyOption = null
                                    ktFamilyTotal = null
                                    ktComparisonPlan = null
                                }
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
                    if (FamilyBundle.choices(carrier).isNotEmpty()) {
                        val selection = FamilyDiscountSelection(familyBundle, familyPhones, familyOption, ktFamilyTotal)
                        FamilyDiscountFields(carrier, selection, ktComparisonPlan, enabled, { updated ->
                            familyBundle = updated.bundle
                            familyPhones = updated.phones
                            familyOption = updated.option
                            ktFamilyTotal = updated.ktTotal
                            message = null
                        }, { updated ->
                            ktComparisonPlan = updated
                            message = null
                        })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            enabled = enabled,
                            onClick = {
                                message = null
                                writeError = false
                                val plan = try {
                                    MobilePlan.fromInput(
                                        carrier, planName, monthlyBill, operatorName, network,
                                        FamilyDiscountSelection(familyBundle, familyPhones, familyOption, ktFamilyTotal),
                                        ktComparisonPlan
                                    )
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
private fun FamilyDiscountFields(
    carrier: MobileCarrier,
    selection: FamilyDiscountSelection,
    ktComparisonPlan: KtComparisonPlan?,
    enabled: Boolean,
    onSelectionChange: (FamilyDiscountSelection) -> Unit,
    onKtPlanChange: (KtComparisonPlan?) -> Unit
) {
    val colors = dashboardColors()
    val currency = remember { NumberFormat.getIntegerInstance(Locale.KOREA) }
    val uriHandler = LocalUriHandler.current
    var linkError by remember { mutableStateOf(false) }
    DashboardCard {
        Text("가족·인터넷 결합 할인", style = MaterialTheme.typography.titleLarge)
        PlanOption("이용 중인 결합", selection.bundle, FamilyBundle.choices(carrier), { it.label }, enabled) {
            if (it != selection.bundle) {
                linkError = false
                onSelectionChange(FamilyDiscountSelection(it))
            }
        }
        if (selection.bundle == FamilyBundle.SKT_FAMILY || selection.bundle == FamilyBundle.LGU_EASY) {
            val isLgu = selection.bundle == FamilyBundle.LGU_EASY
            Text("함께 할인받는 휴대폰이 몇 대인가요?", style = MaterialTheme.typography.titleMedium)
            Text(
                if (isLgu) "내 휴대폰을 포함해 LG U+ 휴대폰만 세어 주세요. 알뜰폰은 제외해요."
                else "내 휴대폰도 포함해서 세어 주세요.",
                color = colors.muted,
                style = MaterialTheme.typography.bodySmall
            )
            val counts = if (isLgu) listOf(null, 1, 2, 3, 4) else listOf(null, 1, 2, 3, 4, 5)
            PlanOption("휴대폰 수", selection.phones, counts, { count ->
                when {
                    count == null -> "잘 모르겠어요"
                    isLgu && count >= 4 -> "휴대폰 4~10대"
                    else -> "휴대폰 ${count}대"
                }
            }, enabled) {
                onSelectionChange(selection.copy(phones = it))
            }
        }
        val optionLabel = when (selection.bundle) {
            FamilyBundle.SKT_FAMILY -> "집 인터넷도 함께 할인받나요?"
            FamilyBundle.KT_TOTAL -> "함께 쓰는 집 인터넷"
            FamilyBundle.LGU_EASY -> "내 휴대폰 요금제 구간"
            else -> null
        }
        if (optionLabel != null && (selection.bundle != FamilyBundle.LGU_EASY || selection.phones != 1)) {
            PlanOption(
                optionLabel,
                selection.option,
                listOf(null) + FamilyDiscountOption.entries.filter { it.bundle == selection.bundle },
                { it?.label ?: "잘 모르겠어요" },
                enabled
            ) {
                onSelectionChange(selection.copy(option = it))
            }
        }
        if (selection.bundle == FamilyBundle.KT_TOTAL) {
            PlanOption(
                "가족 휴대폰 기본요금 합계", selection.ktTotal, listOf(null) + KtFamilyTotal.entries,
                { it?.label ?: "잘 모르겠어요" }, enabled
            ) {
                onSelectionChange(selection.copy(ktTotal = it))
            }
            Text("결합된 휴대폰의 할인 전 월정액을 더한 구간을 골라 주세요.", color = colors.muted,
                style = MaterialTheme.typography.bodySmall)
        }
        if (selection.bundle == FamilyBundle.LGU_EASY && selection.phones != 1) {
            Text("선택약정 할인을 적용한 내 요금제 월정액 구간을 골라 주세요.", color = colors.muted,
                style = MaterialTheme.typography.bodySmall)
        }
        selection.bundle.sourceUrl?.let { sourceUrl ->
            val discount = selection.monthlyDiscount()
            if (discount == null) {
                Text("선택 정보로 할인액을 확인할 수 없어요.", color = colors.muted)
            } else {
                Text("${discount.scope.label} · 월 ${currency.format(discount.won)}원", fontWeight = FontWeight.SemiBold)
            }
            TextButton(enabled = enabled, onClick = {
                linkError = try {
                    uriHandler.openUri(sourceUrl)
                    false
                } catch (_: IllegalArgumentException) {
                    true
                }
            }) { Text("통신사 공식 결합 안내 ›") }
            if (linkError) Text("공식 안내를 열 수 없어요.", color = colors.urgent)
        }
        if (carrier == MobileCarrier.KT) {
            PlanOption(
                "현재 이용 중인 KT 요금제", ktComparisonPlan, listOf(null) + KtComparisonPlan.entries,
                { it?.label ?: "기타 요금제·잘 모르겠어요" }, enabled, onKtPlanChange
            )
            Text("이 선택은 절약 추천에서 통신비가 얼마나 달라지는지 계산하는 데 써요.",
                color = colors.muted, style = MaterialTheme.typography.bodySmall)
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
