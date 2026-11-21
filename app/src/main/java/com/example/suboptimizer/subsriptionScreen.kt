package com.example.suboptimizer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

@Composable
internal fun SubscriptionScreen(
    onBack: () -> Unit,
    usageState: UsageQueryState,
    onRefreshUsage: () -> Unit
) {
    val context = LocalContext.current
    val store = remember(context) {
        SubscriptionStore(context.applicationContext)
    }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val usageLoading = usageState == UsageQueryState.Loading

    var serviceName by remember { mutableStateOf("") }
    var selectedServiceId by remember { mutableStateOf<String?>(null) }
    var serviceMenuExpanded by remember { mutableStateOf(false) }
    var amountText by remember { mutableStateOf("") }
    var dateText by remember { mutableStateOf("") }
    var cycle by remember { mutableStateOf(BillingCycle.MONTHLY) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var selectedPackage by remember { mutableStateOf<String?>(null) }
    var appMenuExpanded by remember { mutableStateOf(false) }

    var subscriptions by remember {
        mutableStateOf<List<Subscription>>(emptyList())
    }
    var loaded by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deleteTarget by remember {
        mutableStateOf<Subscription?>(null)
    }
    var readError by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    val busy = saving || deleting

    val selectedService = CatalogService.fromId(selectedServiceId)
    val appOptions = remember {
        listOf("연결하지 않음" to null) + CatalogService.apps.map { it.displayName to it.packageName }
    }

    fun resetForm() {
        editingId = null
        selectedServiceId = null
        serviceMenuExpanded = false
        selectedPackage = null
        serviceName = ""
        amountText = ""
        dateText = ""
        cycle = BillingCycle.MONTHLY
        appMenuExpanded = false
    }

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
            readError = "保存 내용을 읽지 못했습니다: " +
                    (error.message ?: "원인 확인 필요")
        }
    }

    val annualTotal = remember(subscriptions) {
        subscriptions.fold(BigDecimal.ZERO) { total, subscription ->
            val amount = BigDecimal.valueOf(subscription.amountWon)
            val annualAmount =
                if (subscription.billingCycle == BillingCycle.MONTHLY) {
                    amount.multiply(BigDecimal.valueOf(12L))
                } else {
                    amount
                }
            total.add(annualAmount)
        }
    }

    val monthlyAverage = annualTotal.divide(
        BigDecimal.valueOf(12L),
        0,
        RoundingMode.HALF_UP
    )

    val moneyFormatter = remember {
        NumberFormat.getIntegerInstance(Locale.KOREA)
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
                            "앱에 저장한 정보만 삭제합니다. " +
                            "실제 서비스 구독은 해지되지 않습니다."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        deleting = true
                        scope.launch {
                            try {
                                store.delete(target.id)

                                if (editingId == target.id) {
                                    resetForm()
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
                    enabled = !busy,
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
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                TextButton(
                    enabled = !busy,
                    onClick = onBack
                ) {
                    Text("← 사용량 화면")
                }

                Text(
                    "구독 관리",
                    style = MaterialTheme.typography.headlineMedium
                )
            }

            item {
                OutlinedButton(
                    enabled = !usageLoading && !busy,
                    onClick = onRefreshUsage
                ) {
                    Text(
                        if (usageLoading) {
                            "사용량 조회 중…"
                        } else {
                            "사용량 새로고침"
                        }
                    )
                }

                when (usageState) {
                    UsageQueryState.AccessDenied -> Text(
                        "사용 기록 접근 권한이 필요합니다. " +
                            "사용량 화면으로 돌아가 접근 설정을 확인하세요."
                    )
                    UsageQueryState.Loading ->
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    is UsageQueryState.Failed -> Text(
                        text = "사용량 조회 실패: ${usageState.message}",
                        color = MaterialTheme.colorScheme.error
                    )
                    is UsageQueryState.Available -> {
                        val window = usageState.snapshot.window
                        Text(
                            text = "최근 7일 조회 범위 (${window.zone.id})\n${window.formatRange(window.startMillis)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "오늘은 자정부터 조회 시점까지의 부분 데이터입니다. " +
                                "Android의 이벤트 보관 기간과 기록 누락으로 일부 날짜를 확인하지 못할 수 있습니다.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            item {
                HorizontalDivider()
                Text(
                    if (editingId == null) {
                        "구독 등록"
                    } else {
                        "구독 정보 수정"
                    },
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    "실제 가입한 구독을 직접 입력하세요. " +
                            "앱 사용만으로 유료 가입 여부를 판단하지 않습니다.",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            item {
                Text("서비스")
                Box {
                    OutlinedButton(enabled = !busy, onClick = { serviceMenuExpanded = true }) {
                        Text(selectedService?.displayName ?: "기타 서비스")
                    }
                    DropdownMenu(
                        expanded = serviceMenuExpanded,
                        onDismissRequest = { serviceMenuExpanded = false }
                    ) {
                        for (service in CatalogService.entries) {
                            DropdownMenuItem(
                                text = { Text(service.displayName) },
                                onClick = {
                                    selectedServiceId = service.id
                                    serviceMenuExpanded = false
                                    message = null
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("기타 서비스") },
                            onClick = {
                                selectedServiceId = null
                                serviceMenuExpanded = false
                                message = null
                            }
                        )
                    }
                }

                if (selectedService == null) {
                    OutlinedTextField(
                        value = serviceName,
                        onValueChange = {
                            serviceName = it
                            message = null
                        },
                        label = { Text("서비스명") },
                        singleLine = true,
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text(selectedService.usageGuide, style = MaterialTheme.typography.bodySmall)
                }
            }

            item {
                Text("사용량을 연결할 앱")

                Box {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = { appMenuExpanded = true }
                    ) {
                        val selectedName = appOptions.firstOrNull {
                            it.second == selectedPackage
                        }?.first ?: selectedPackage.orEmpty()

                        Text(selectedName)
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
                    "사용 시간을 연결할 앱을 선택합니다. " +
                            "설치 여부나 유료 가입 여부를 확인하는 기능은 아닙니다.",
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
                        enabled = !busy
                    )

                    FilterChip(
                        selected = cycle == BillingCycle.YEARLY,
                        onClick = {
                            cycle = BillingCycle.YEARLY
                            message = null
                        },
                        label = { Text("연간") },
                        enabled = !busy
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
                        Text("실제 결제액을 원 단위 정수로 입력하세요.")
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number
                    ),
                    singleLine = true,
                    enabled = !busy,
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
                        Text("예: 2026-12-01")
                    },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                Button(
                    enabled = loaded && !busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        val name = selectedService?.displayName ?: serviceName.trim()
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
                                message =
                                    "결제 금액에 0보다 큰 정수를 입력해 주세요."
                            }

                            date == null -> {
                                message =
                                    "올바른 날짜를 YYYY-MM-DD 형식으로 입력해 주세요."
                            }

                            else -> {
                                val isEditing = editingId != null

                                val subscription = Subscription(
                                    serviceName = name,
                                    amountWon = amount,
                                    billingCycle = cycle,
                                    nextPaymentDate = date,
                                    id = editingId
                                        ?: UUID.randomUUID().toString(),
                                    appPackageName = selectedPackage,
                                    catalogServiceId = selectedServiceId
                                )

                                saving = true
                                message = null

                                scope.launch {
                                    try {
                                        if (isEditing) {
                                            store.update(subscription)
                                        } else {
                                            store.add(subscription)
                                        }

                                        checkRegisteredPaymentReminders(context)
                                        resetForm()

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

                if (editingId != null) {
                    OutlinedButton(
                        enabled = !busy,
                        onClick = {
                            resetForm()
                            message = null
                        }
                    ) {
                        Text("수정 취소")
                    }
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

            if (loaded) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth()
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
                                        "${moneyFormatter.format(monthlyAverage)}원"
                            )
                            Text(
                                "연간 환산 비용: " +
                                        "${moneyFormatter.format(annualTotal)}원"
                            )
                            Text(
                                "현재 등록 금액이 유지된다고 가정한 환산액입니다. " +
                                        "월평균은 실제 월별 청구액과 다를 수 있으며, " +
                                        "합산 후 원 단위로 반올림합니다.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            item {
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
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            subscription.serviceName,
                            style = MaterialTheme.typography.titleMedium
                        )

                        CatalogService.fromId(subscription.catalogServiceId)?.let { service ->
                            Text(service.usageGuide, style = MaterialTheme.typography.bodySmall)
                        }

                        val cycleLabel =
                            if (subscription.billingCycle == BillingCycle.MONTHLY) {
                                "월간"
                            } else {
                                "연간"
                            }

                        Text(
                            "$cycleLabel 결제 · " +
                                    "${moneyFormatter.format(subscription.amountWon)}원 / 회"
                        )

                        val linkedPackage = subscription.appPackageName

                        val linkedAppName = appOptions.firstOrNull {
                            it.second == linkedPackage
                        }?.first ?: linkedPackage.orEmpty()

                        Text("연결 앱: $linkedAppName")

                        if (linkedPackage.isNullOrBlank()) {
                            Text("사용량: 앱 연결 안 됨")
                        } else {
                            LinkedAppUsage(linkedPackage, usageState)
                        }

                        Text(
                            "다음 결제일: ${subscription.nextPaymentDate}"
                        )

                        val daysUntilPayment = ChronoUnit.DAYS.between(
                            LocalDate.now(),
                            subscription.nextPaymentDate
                        )

                        val paymentStatus = when {
                            daysUntilPayment == 0L -> {
                                "오늘 결제 예정"
                            }

                            daysUntilPayment > 0L -> {
                                "${daysUntilPayment}일 후 결제 예정"
                            }

                            else -> {
                                "등록된 결제일이 " +
                                        "${-daysUntilPayment}일 지났습니다."
                            }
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
                            enabled = loaded && !busy,
                            onClick = {
                                editingId = subscription.id
                                selectedServiceId = subscription.catalogServiceId
                                selectedPackage = subscription.appPackageName
                                serviceName = subscription.serviceName
                                amountText = subscription.amountWon.toString()
                                cycle = subscription.billingCycle
                                dateText = subscription.nextPaymentDate.toString()
                                message = null

                                scope.launch {
                                    listState.animateScrollToItem(0)
                                }
                            }
                        ) {
                            Text("수정")
                        }

                        TextButton(
                            enabled = loaded && !busy,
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

            item {
                Text(
                    "사용 시간은 연결 앱의 Android 전면 사용 기록입니다. " +
                            "유료 가입 여부, 백그라운드 재생, 서비스 계정 전체 " +
                            "이용량을 의미하지 않습니다. " +
                            "조회된 기록이 없다는 이유만으로 미사용이라고 " +
                            "판단하지 않습니다.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun LinkedAppUsage(packageName: String, usageState: UsageQueryState) {
    when (usageState) {
        UsageQueryState.AccessDenied -> Text("사용량: 사용 기록 접근 권한 필요")
        UsageQueryState.Loading -> Text("사용량: 조회 중…")
        is UsageQueryState.Failed -> Text("사용량: 조회 실패")
        is UsageQueryState.Available -> {
            val snapshot = usageState.snapshot
            val dates = snapshot.window.dates
            val daily = snapshot.dailyByPackage[packageName]
            Text(
                if (daily == null) "최근 7일 전면 사용 합계: 조회된 기록 없음"
                else "최근 7일 전면 사용 합계 (조회 기록 기준): ${formatUsageDuration(daily.sum())}"
            )
            for ((index, date) in dates.withIndex()) {
                val dayLabel = if (index == dates.lastIndex) "$date (오늘 · 부분)" else date.toString()
                val duration = daily?.get(index)?.takeIf { it > 0L }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(dayLabel, style = MaterialTheme.typography.bodySmall)
                    Text(
                        duration?.let(::formatUsageDuration) ?: "조회된 기록 없음",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}
