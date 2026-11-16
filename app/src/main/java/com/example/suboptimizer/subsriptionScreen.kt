package com.example.suboptimizer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import java.time.temporal.ChronoUnit
@Composable
fun SubscriptionScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val store = remember(context) {
        SubscriptionStore(context.applicationContext)
    }
    val scope = rememberCoroutineScope()

    var serviceName by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var cycle by remember { mutableStateOf(BillingCycle.MONTHLY) }
    var dateText by remember { mutableStateOf("") }

    var subscriptions by remember {
        mutableStateOf<List<Subscription>>(emptyList())
    }
    var loaded by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var selectedPackage by remember {
        mutableStateOf<String?>(null)
    }
    var appMenuExpanded by remember { mutableStateOf(false) }

    val appOptions = listOf(
        "연결하지 않음" to null,
        "YouTube" to "com.google.android.youtube",
        "Netflix" to "com.netflix.mediaclient",
        "TVING" to "net.cj.cjhv.gs.tving",
        "Spotify" to "com.spotify.music",
        "ChatGPT" to "com.openai.chatgpt"
    )
    var deleteTarget by remember {
        mutableStateOf<Subscription?>(null)
    }
    var deleting by remember { mutableStateOf(false) }
    var readError by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(store) {
        try {
            store.subscriptions.collect { saved ->
                subscriptions = saved
                loaded = true
                readError = null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            loaded = false
            readError = "저장 내용을 읽지 못했습니다: " +
                    (error.message ?: "원인 확인 필요")
        }
    }
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = {
                if (!deleting) deleteTarget = null
            },
            title = {
                Text("구독 정보 삭제")
            },
            text = {
                Text(
                    "'${target.serviceName}' 등록 정보를 삭제할까요?\n\n" +
                            "앱에 저장한 정보만 삭제하며, 실제 서비스 구독은 해지되지 않습니다."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !deleting,
                    onClick = {
                        deleting = true

                        scope.launch {
                            try {
                                store.delete(target.id)
                                if (editingId == target.id) {
                                    editingId = null
                                    selectedPackage = null
                                    selectedPackage = null
                                    serviceName = ""
                                    amountText = ""
                                    dateText = ""
                                }
                                deleteTarget = null
                                message = "구독 정보를 삭제했습니다."
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                deleteTarget = null
                                message = "삭제 실패: " +
                                        (error.message ?: "원인 확인 필요")
                            } finally {
                                deleting = false
                            }
                        }
                    }
                ) {
                    Text(if (deleting) "삭제 중…" else "삭제")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !deleting,
                    onClick = { deleteTarget = null }
                ) {
                    Text("취소")
                }
            }
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                TextButton(onClick = onBack) {
                    Text("← 사용량 화면")
                }

                Text(
                    if (editingId == null) "구독 등록" else "구독 정보 수정",
                    style = MaterialTheme.typography.headlineMedium
                )
            }

            item {
                Text(
                    "실제 가입한 구독을 직접 입력하세요. " +
                            "앱 사용 기록만으로 유료 가입 여부를 판단하지 않습니다."
                )
            }

            item {
                OutlinedTextField(
                    value = serviceName,
                    onValueChange = {
                        serviceName = it
                        message = null
                    },
                    label = { Text("서비스명") },
                    placeholder = { Text("예: YouTube Premium") },
                    singleLine = true,
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                Text("사용량을 연결할 앱")

                Box {
                    OutlinedButton(
                        enabled = !saving && !deleting,
                        onClick = { appMenuExpanded = true }
                    ) {
                        Text(
                            appOptions.firstOrNull {
                                it.second == selectedPackage
                            }?.first ?: "알 수 없는 연결 앱"
                        )
                    }

                    DropdownMenu(
                        expanded = appMenuExpanded,
                        onDismissRequest = {
                            appMenuExpanded = false
                        }
                    ) {
                        appOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.first) },
                                onClick = {
                                    selectedPackage = option.second
                                    appMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                Text(
                    "설치 여부나 유료 가입 여부를 확인하는 기능은 아닙니다. " +
                            "연결한 앱의 사용 시간을 이후에 함께 표시합니다.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            item {
                Text("결제 주기")

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FilterChip(
                        selected = cycle == BillingCycle.MONTHLY,
                        onClick = {
                            cycle = BillingCycle.MONTHLY
                            message = null
                        },
                        label = { Text("월간") },
                        enabled = !saving
                    )

                    FilterChip(
                        selected = cycle == BillingCycle.YEARLY,
                        onClick = {
                            cycle = BillingCycle.YEARLY
                            message = null
                        },
                        label = { Text("연간") },
                        enabled = !saving
                    )
                }
            }

            item {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = it
                        message = null
                    },
                    label = {
                        Text(
                            if (cycle == BillingCycle.MONTHLY) {
                                "한 달 결제 금액 · 원"
                            } else {
                                "1년 결제 금액 · 원"
                            }
                        )
                    },
                    supportingText = {
                        Text("실제 결제액을 숫자만 입력하세요. 현재 원화만 지원합니다.")
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number
                    ),
                    singleLine = true,
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                OutlinedTextField(
                    value = dateText,
                    onValueChange = {
                        dateText = it
                        message = null
                    },
                    label = { Text("다음 결제일") },
                    placeholder = { Text("YYYY-MM-DD") },
                    supportingText = {
                        Text("연도 4자리-월 2자리-일 2자리로 입력하세요.")
                    },
                    singleLine = true,
                    enabled = !saving,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                Button(
                    enabled = loaded && !saving,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val name = serviceName.trim()
                        val amount = amountText.trim().toLongOrNull()
                        val date = try {
                            LocalDate.parse(dateText.trim())
                        } catch (_: DateTimeParseException) {
                            null
                        }

                        when {
                            name.isEmpty() -> {
                                message = "서비스명을 입력해 주세요."
                            }

                            amount == null || amount <= 0 -> {
                                message = "결제 금액에 0보다 큰 정수를 입력해 주세요."
                            }

                            date == null -> {
                                message = "올바른 날짜를 YYYY-MM-DD 형식으로 입력해 주세요."
                            }

                            else -> {
                                val subscription = Subscription(
                                    serviceName = name,
                                    amountWon = amount,
                                    billingCycle = cycle,
                                    nextPaymentDate = date,
                                    id = editingId
                                        ?: java.util.UUID.randomUUID().toString(),
                                    appPackageName = selectedPackage
                                )

                                val isEditing = editingId != null

                                saving = true
                                message = null

                                scope.launch {
                                    try {
                                        if (isEditing) {
                                            store.update(subscription)
                                        } else {
                                            store.add(subscription)
                                        }

                                        editingId = null
                                        selectedPackage = null
                                        serviceName = ""
                                        amountText = ""
                                        dateText = ""

                                        message = if (isEditing) {
                                            "구독 정보를 수정했습니다."
                                        } else {
                                            "구독 정보를 저장했습니다."
                                        }
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        message = "저장 실패: " +
                                                (error.message ?: "원인 확인 필요")
                                    } finally {
                                        saving = false
                                    }
                                }
                            }
                        }
                    }
                ) {
                    Text(
                        when {
                            saving -> "저장 중…"
                            editingId != null -> "수정 저장"
                            else -> "구독 저장"
                        }
                    )
                }
            }

            message?.let { text ->
                item {
                    Text(text)
                }
            }

            readError?.let { text ->
                item {
                    Text(
                        text,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (!loaded && readError == null) {
                item {
                    Text("저장된 구독을 읽는 중입니다.")
                }
            }

            item {
                if (editingId != null) {
                    OutlinedButton(
                        enabled = !saving,
                        onClick = {
                            editingId = null
                            serviceName = ""
                            amountText = ""
                            dateText = ""
                            message = null
                        }
                    ) {
                        Text("수정 취소")
                    }
                }
                HorizontalDivider()
                if (loaded) {
                    val annualTotal = subscriptions.fold(
                        BigDecimal.ZERO
                    ) { total, subscription ->
                        val amount = BigDecimal.valueOf(
                            subscription.amountWon
                        )

                        val annualAmount =
                            if (subscription.billingCycle == BillingCycle.MONTHLY) {
                                amount.multiply(BigDecimal.valueOf(12))
                            } else {
                                amount
                            }

                        total.add(annualAmount)
                    }

                    // 합산을 먼저 하고, 화면 표시 단계에서만 원 단위 반올림합니다.
                    val monthlyAverage = annualTotal.divide(
                        BigDecimal.valueOf(12),
                        0,
                        RoundingMode.HALF_UP
                    )

                    val formatter = NumberFormat.getIntegerInstance(
                        Locale.KOREA
                    )

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "등록한 구독 비용 합계",
                                style = MaterialTheme.typography.titleMedium
                            )

                            Text(
                                "월평균 비용: " +
                                        "${formatter.format(monthlyAverage)}원"
                            )

                            Text(
                                "연간 환산 비용: " +
                                        "${formatter.format(annualTotal)}원"
                            )

                            Text(
                                "현재 등록 금액이 유지된다고 가정한 환산액입니다. " +
                                        "월평균은 실제 매달 청구되는 금액과 다를 수 있으며, " +
                                        "원 단위로 반올림합니다.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
                Text(
                    "등록한 구독 ${subscriptions.size}개",
                    style = MaterialTheme.typography.titleLarge
                )
            }

            if (loaded && subscriptions.isEmpty()) {
                item {
                    Text("아직 등록한 구독이 없습니다.")
                }
            }

            items(
                items = subscriptions,
                key = { it.id }
            ) { subscription ->
                Card(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            subscription.serviceName,
                            style = MaterialTheme.typography.titleMedium
                        )

                        val cycleLabel =
                            if (subscription.billingCycle == BillingCycle.MONTHLY) {
                                "월간"
                            } else {
                                "연간"
                            }

                        Text(
                            "$cycleLabel 결제 · " +
                                    "${subscription.amountWon}원 / 회"
                        )
                        val linkedAppName =
                            appOptions.firstOrNull {
                                it.second == subscription.appPackageName
                            }?.first ?: subscription.appPackageName.orEmpty()

                        Text("연결 앱: $linkedAppName")
                        Text(
                            "다음 결제일: ${subscription.nextPaymentDate}"
                        )
                        val daysUntilPayment = ChronoUnit.DAYS.between(
                            LocalDate.now(),
                            subscription.nextPaymentDate
                        )

                        val paymentStatus = when {
                            daysUntilPayment == 0L -> "오늘 결제 예정"
                            daysUntilPayment > 0L ->
                                "${daysUntilPayment}일 후 결제 예정"
                            else ->
                                "등록된 결제일이 ${-daysUntilPayment}일 지났습니다."
                        }

                        Text(
                            text = paymentStatus,
                            color = if (daysUntilPayment <= 3L) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                        TextButton(
                            enabled = loaded && !saving && !deleting,
                            onClick = {
                                editingId = subscription.id
                                selectedPackage = subscription.appPackageName
                                serviceName = subscription.serviceName
                                amountText = subscription.amountWon.toString()
                                cycle = subscription.billingCycle
                                dateText = subscription.nextPaymentDate.toString()
                                message = "위쪽 입력란에서 수정한 뒤 저장하세요."
                            }
                        ) {
                            Text("수정")
                        }
                        TextButton(
                            enabled = loaded && !saving && !deleting,
                            onClick = {
                                deleteTarget = subscription
                            }
                        ) {
                            Text(
                                "등록 정보 삭제",
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }
}