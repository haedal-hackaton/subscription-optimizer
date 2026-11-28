package com.example.suboptimizer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

private enum class SubscriptionPage { LIST, SERVICE_PICKER, FORM }

@Composable
internal fun SubscriptionScreen(
    onBack: () -> Unit,
    onOpenDetail: (String) -> Unit,
    onOpenAnalysis: () -> Unit,
    initiallyShowRegistration: Boolean,
    onRegistrationVisibilityChanged: (Boolean) -> Unit,
    onWriteInProgressChanged: (Boolean) -> Unit,
    today: LocalDate,
    listState: LazyListState,
    store: SubscriptionStore,
    savedSubscriptions: SavedSubscriptions,
    onRetrySubscriptions: () -> Unit,
    initialDiscovery: DetectedSubscriptionCharge? = null,
    onDiscoveryRegistered: (DetectedSubscriptionCharge) -> Unit = {},
    discoverySnapshot: SubscriptionDiscoverySnapshot? = null,
    discoveryWriting: Boolean = false,
    onDismissDiscovery: (DetectedSubscriptionCharge) -> Unit = {},
    onSnoozeDiscovery: (DetectedSubscriptionCharge) -> Unit = {}
) {
    val colors = dashboardColors()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by rememberSaveable {
        mutableStateOf(when {
            initialDiscovery != null -> SubscriptionPage.FORM
            initiallyShowRegistration -> SubscriptionPage.SERVICE_PICKER
            else -> SubscriptionPage.LIST
        })
    }
    var registrationOpenedFromHome by rememberSaveable { mutableStateOf(initiallyShowRegistration || initialDiscovery != null) }
    var discovery by rememberSaveable(stateSaver = discoveryChargeSaver) { mutableStateOf(initialDiscovery) }
    var pickerOpenedFromForm by rememberSaveable { mutableStateOf(false) }
    var serviceName by rememberSaveable { mutableStateOf("") }
    var selectedServiceId by rememberSaveable { mutableStateOf(initialDiscovery?.payment?.service?.id) }
    var amountText by rememberSaveable { mutableStateOf(initialDiscovery?.payment?.amountWon?.toString().orEmpty()) }
    var dateText by rememberSaveable { mutableStateOf("") }
    var cycle by rememberSaveable { mutableStateOf(BillingCycle.MONTHLY.takeIf { initialDiscovery == null }) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedPackage by rememberSaveable { mutableStateOf<String?>(null) }
    var appMenuExpanded by remember { mutableStateOf(false) }

    val subscriptions = (savedSubscriptions as? SavedSubscriptions.Loaded)?.records.orEmpty()
    val loaded = savedSubscriptions is SavedSubscriptions.Loaded
    var discoveryClock by remember(today, discoverySnapshot) { mutableLongStateOf(System.currentTimeMillis()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { discoveryClock = System.currentTimeMillis() }
    var saving by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var deleteTarget by remember {
        mutableStateOf<Subscription?>(null)
    }
    var showMonthlySpending by rememberSaveable { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    val busy = saving || deleting

    val selectedService = CatalogService.fromId(selectedServiceId)
    val appOptions = remember {
        listOf("연결하지 않음" to null) + CatalogService.apps.map { it.displayName to it.packageName }
    }

    fun resetForm() {
        editingId = null
        discovery = null
        selectedServiceId = null
        pickerOpenedFromForm = false
        selectedPackage = null
        serviceName = ""
        amountText = ""
        dateText = ""
        cycle = BillingCycle.MONTHLY
        appMenuExpanded = false
    }

    fun show(destination: SubscriptionPage) {
        if (destination == SubscriptionPage.LIST) registrationOpenedFromHome = false
        page = destination
        listState.requestScrollToItem(0)
    }

    fun cancelForm() {
        resetForm()
        message = null
        show(SubscriptionPage.LIST)
    }

    fun selectService(serviceId: String?) {
        if (discovery != null && selectedServiceId != serviceId) {
            discovery = null
            amountText = ""
            cycle = BillingCycle.MONTHLY
        }
        selectedServiceId = serviceId
        message = null
        show(SubscriptionPage.FORM)
    }

    fun openDiscoveredCharge(charge: DetectedSubscriptionCharge) {
        resetForm()
        message = null
        discovery = charge
        selectedServiceId = charge.payment.service.id
        amountText = charge.payment.amountWon.toString()
        cycle = null
        show(SubscriptionPage.FORM)
    }

    fun backFromEntry() {
        when {
            page == SubscriptionPage.SERVICE_PICKER && pickerOpenedFromForm -> show(SubscriptionPage.FORM)
            page == SubscriptionPage.SERVICE_PICKER && registrationOpenedFromHome -> onBack()
            page == SubscriptionPage.FORM && discovery != null -> {
                if (registrationOpenedFromHome) onBack() else cancelForm()
            }
            page == SubscriptionPage.FORM && editingId == null -> {
                pickerOpenedFromForm = false
                show(SubscriptionPage.SERVICE_PICKER)
            }
            else -> cancelForm()
        }
    }

    SideEffect { onRegistrationVisibilityChanged(page != SubscriptionPage.LIST) }
    BackHandler(!busy) {
        when {
            page != SubscriptionPage.LIST -> backFromEntry()
            showMonthlySpending -> {
                showMonthlySpending = false
                listState.requestScrollToItem(0)
            }
            else -> onBack()
        }
    }

    val costs = remember(subscriptions) { subscriptionCosts(subscriptions) }
    val upcoming = remember(subscriptions, today) { upcomingSubscriptions(subscriptions, today) }
    val orderedSubscriptions = remember(subscriptions, upcoming, today) {
        upcoming + subscriptions.filter { it.nextPaymentDate.isBefore(today) }.sortedByDescending { it.nextPaymentDate }
    }
    val scheduledMonths = remember(upcoming) { scheduledSubscriptionMonths(upcoming) }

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
                            "앱에 저장한 구독 정보와 연결된 혜택 기록을 삭제합니다. " +
                            "실제 서비스 구독은 해지되지 않습니다."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        deleting = true
                        onWriteInProgressChanged(true)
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
                                onWriteInProgressChanged(false)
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

    fun LazyListScope.registrationForm() {
        item {
            if (discovery != null) {
                Text(
                    "결제 알림에서 가져온 서비스와 금액이에요. 결제 주기와 다음 결제일을 확인해 주세요.",
                    color = colors.muted,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    selectedService?.displayName ?: "기타 서비스",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge
                )
                TextButton(
                    enabled = !busy,
                    onClick = {
                        appMenuExpanded = false
                        pickerOpenedFromForm = true
                        show(SubscriptionPage.SERVICE_PICKER)
                    }
                ) { Text("서비스 변경") }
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
                    modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)
                )
            }
        }

        item {
            DashboardCard(modifier = Modifier.padding(bottom = 14.dp)) {
                Text("결제 정보", style = MaterialTheme.typography.titleMedium)
                Text("결제 주기", color = colors.muted)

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

                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = it
                        message = null
                    },
                    label = {
                        Text(
                            when (cycle) {
                                BillingCycle.MONTHLY -> "월 결제액 (원)"
                                BillingCycle.YEARLY -> "연 결제액 (원)"
                                null -> "결제액 (원)"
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
        }

        item {
            DashboardCard(modifier = Modifier.padding(bottom = 14.dp)) {
                Text("연결 앱", style = MaterialTheme.typography.titleMedium)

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
                    "연결할 앱을 선택하면 사용 기록을 확인할 수 있어요.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        item {
            message?.let { Text(it, color = colors.urgent, modifier = Modifier.padding(bottom = 8.dp)) }
            Button(
                enabled = loaded && !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = MaterialTheme.shapes.medium,
                onClick = {
                    val name = selectedService?.displayName ?: serviceName.trim()
                    val amount = amountText.trim().toLongOrNull()
                    val billingCycle = cycle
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

                        billingCycle == null -> {
                            message = "결제 주기를 선택해 주세요."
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
                                billingCycle = billingCycle,
                                nextPaymentDate = date,
                                id = editingId
                                    ?: UUID.randomUUID().toString(),
                                appPackageName = selectedPackage,
                                catalogServiceId = selectedServiceId
                            )

                            saving = true
                            onWriteInProgressChanged(true)
                            message = null

                            scope.launch {
                                try {
                                    if (isEditing) {
                                        store.update(subscription)
                                    } else {
                                        store.add(subscription, onlyIfUnregistered = discovery?.payment?.service)
                                        discovery?.let(onDiscoveryRegistered)
                                    }

                                    checkRegisteredPaymentReminders(context)
                                    resetForm()
                                    showMonthlySpending = false
                                    show(SubscriptionPage.LIST)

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
                                    onWriteInProgressChanged(false)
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
                        else -> "저장"
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            SubscriptionActionRow(
                title = "취소",
                enabled = !busy,
                onClick = ::cancelForm,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().imePadding(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        item {
            Column(Modifier.padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                when (page) {
                    SubscriptionPage.LIST -> {
                        DashboardPageHeader("내 구독") {
                            FilledTonalButton(
                                enabled = loaded && !busy,
                                shape = CircleShape,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = colors.surface,
                                    contentColor = colors.accent
                                ),
                                onClick = {
                                    resetForm()
                                    message = null
                                    show(SubscriptionPage.SERVICE_PICKER)
                                }
                            ) { Text("+ 구독 추가") }
                        }
                        if (loaded) Text("등록한 구독 서비스 ${subscriptions.size}개", color = colors.muted)
                    }
                    SubscriptionPage.SERVICE_PICKER -> {
                        DashboardPageHeader("구독 추가", onBack = ::backFromEntry, backEnabled = !busy)
                        Text("추가할 서비스를 선택하세요.", color = colors.muted)
                    }
                    SubscriptionPage.FORM -> {
                        DashboardPageHeader(
                            title = if (editingId != null) "구독 정보 수정" else "구독 추가",
                            onBack = ::backFromEntry,
                            backEnabled = !busy
                        )
                    }
                }
            }
        }

        when (page) {
            SubscriptionPage.SERVICE_PICKER -> {
                items(items = servicePickerRows, key = { it.first().id }) { services ->
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        for (service in services) {
                            RegistrationServiceCard(
                                service = service,
                                selected = selectedServiceId == service.id,
                                onClick = { selectService(service.id) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (services.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                item {
                    SubscriptionActionRow(
                        title = "기타 서비스",
                        onClick = { selectService(null) },
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            SubscriptionPage.FORM -> registrationForm()
            SubscriptionPage.LIST -> {
                item {
                    Column(
                        modifier = Modifier.padding(bottom = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        message?.let { Text(it, color = colors.muted) }
                        when (savedSubscriptions) {
                            SavedSubscriptions.Loading -> Text("저장된 구독을 읽는 중이에요.", color = colors.muted)
                            is SavedSubscriptions.Failed -> {
                                Text(savedSubscriptions.message, color = colors.urgent)
                                TextButton(onClick = onRetrySubscriptions) { Text("다시 불러오기") }
                            }
                            is SavedSubscriptions.Loaded -> {
                                SubscriptionSummaryCard(
                                    monthlyCost = "${moneyFormatter.format(costs.monthlyAverageWon)}원",
                                    nextSubscription = upcoming.firstOrNull(),
                                    enabled = !busy,
                                    onOpenDetail = onOpenDetail
                                )
                                DashboardTabs(
                                    options = listOf(false to "구독 목록", true to "월별 지출"),
                                    selected = showMonthlySpending,
                                    enabled = !busy
                                ) {
                                    showMonthlySpending = it
                                }
                            }
                        }
                    }
                }
                if (loaded && showMonthlySpending) {
                    item {
                        Column(
                            Modifier.padding(bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text("월별 결제 예정", color = colors.text, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "등록한 다음 결제일과 1회 결제액 기준이에요.",
                                color = colors.muted,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "연간 환산 구독료 ${moneyFormatter.format(costs.annualWon)}원",
                                color = colors.muted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    if (scheduledMonths.isEmpty()) {
                        item { DashboardCard { Text("등록한 결제 예정이 없어요.", color = colors.muted) } }
                    }
                    items(items = scheduledMonths, key = { it.month.toString() }) { month ->
                        MonthlyScheduledPaymentCard(month, moneyFormatter)
                    }
                } else if (loaded) {
                    val charges = discoverySnapshot?.reviewable(subscriptions, discoveryClock).orEmpty()
                    if (charges.isNotEmpty()) {
                        item(key = "discovery_receipt") {
                            Column(
                                modifier = Modifier.padding(bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("미등록 구독 후보", color = colors.text, style = MaterialTheme.typography.titleMedium)
                                SubscriptionDiscoveryReceipts(
                                    charges = charges,
                                    writing = discoveryWriting,
                                    formattedAmount = { moneyFormatter.format(it) },
                                    onRegister = ::openDiscoveredCharge,
                                    onDismiss = onDismissDiscovery,
                                    onSnooze = onSnoozeDiscovery,
                                    reviewTimeMillis = discoveryClock
                                )
                            }
                        }
                    }
                    item {
                        if (subscriptions.isEmpty()) {
                            DashboardCard {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    WalletMascot(Modifier.size(30.dp))
                                    Text("아직 등록한 구독이 없어요.", color = colors.muted)
                                }
                            }
                        } else {
                            Text(
                                "결제 예정일순",
                                modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
                                color = colors.muted,
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }
                    items(items = orderedSubscriptions, key = { it.id }) { subscription ->
                        SubscriptionListRow(
                            subscription = subscription,
                            amount = "${moneyFormatter.format(subscription.amountWon)}원",
                            today = today,
                            enabled = !busy,
                            onOpen = { onOpenDetail(subscription.id) },
                            onEdit = {
                                resetForm()
                                editingId = subscription.id
                                selectedServiceId = subscription.catalogServiceId
                                selectedPackage = subscription.appPackageName
                                serviceName = subscription.serviceName
                                amountText = subscription.amountWon.toString()
                                cycle = subscription.billingCycle
                                dateText = subscription.nextPaymentDate.toString()
                                message = null
                                show(SubscriptionPage.FORM)
                            },
                            onDelete = { deleteTarget = subscription }
                        )
                    }
                    if (subscriptions.isNotEmpty()) {
                        item {
                            SubscriptionActionRow(
                                title = "구독 사용 분석 보기",
                                enabled = !busy,
                                onClick = onOpenAnalysis,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubscriptionActionRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = dashboardColors()
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        contentColor = if (enabled) colors.accent else colors.muted
    ) {
        Box(Modifier.heightIn(min = 50.dp).padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.CenterStart) {
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun SubscriptionListRow(
    subscription: Subscription,
    amount: String,
    today: LocalDate,
    enabled: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = dashboardColors()
    val cycle = if (subscription.billingCycle == BillingCycle.MONTHLY) "월간" else "연간"
    val daysUntilPayment = ChronoUnit.DAYS.between(today, subscription.nextPaymentDate)
    val paymentStatus = when {
        daysUntilPayment > 0 -> "D-$daysUntilPayment"
        daysUntilPayment == 0L -> "오늘 결제"
        else -> "${-daysUntilPayment}일 경과"
    }
    val service = CatalogService.fromId(subscription.catalogServiceId)
        ?: CatalogService.entries.firstOrNull { it.displayName.equals(subscription.serviceName, ignoreCase = true) }
    var menuExpanded by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        shape = MaterialTheme.shapes.large,
        color = colors.surface
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    Modifier.weight(1f)
                        .clickable(enabled = enabled, role = Role.Button, onClickLabel = "구독 상세 보기", onClick = onOpen)
                        .heightIn(min = 64.dp)
                        .padding(start = 12.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CatalogServiceBadge(service, Modifier.size(36.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(subscription.serviceName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "$cycle · ${subscription.nextPaymentDate.format(subscriptionShortDate)}",
                            color = colors.muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.widthIn(max = 116.dp)) {
                        Text(amount, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
                        Text(
                            paymentStatus,
                            color = if (daysUntilPayment in 0L..3L) colors.accent else colors.muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    DashboardIcon(DashboardGlyph.ARROW, colors.accent)
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }, enabled = enabled) {
                        DashboardIcon(DashboardGlyph.MORE, colors.muted, "${subscription.serviceName} 구독 관리")
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(text = { Text("수정") }, enabled = enabled, onClick = {
                            menuExpanded = false
                            onEdit()
                        })
                        DropdownMenuItem(text = { Text("등록 정보 삭제", color = colors.urgent) }, enabled = enabled, onClick = {
                            menuExpanded = false
                            onDelete()
                        })
                    }
                }
            }
        }
    }
}

@Composable
internal fun LinkedAppUsage(
    packageName: String,
    usageState: UsageQueryState,
    history: List<ObservedUsageDay> = emptyList(),
    period: UsagePeriod = UsagePeriod.WEEK
) {
    when (usageState) {
        UsageQueryState.AccessDenied -> Text("사용량: 사용 기록 접근 권한 필요")
        UsageQueryState.Loading -> Text("사용량: 조회 중…")
        is UsageQueryState.Failed -> Text("사용량: 조회 실패")
        is UsageQueryState.Available -> {
            val snapshot = usageState.snapshot
            val today = snapshot.window.dates.last()
            val summary = remember(snapshot, packageName, history, period) {
                observedUsagePeriod(snapshot, packageName, history, period)
            }
            var showMonthDays by rememberSaveable(packageName, period) { mutableStateOf(false) }
            val colors = dashboardColors()
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.tile,
                contentColor = colors.text,
                shape = MaterialTheme.shapes.medium
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "최근 ${period.days}일 전면 사용 합계 (조회 기록 기준)",
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.muted
                    )
                    Text(
                        summary.totalMillis?.let(::formatUsageDuration) ?: "조회된 기록 없음",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        if (summary.observedDays > 0) "사용이 관측된 날 · ${summary.observedDays}일"
                        else "관측된 사용일 없음",
                        color = colors.muted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (period == UsagePeriod.MONTH) {
                        if (summary.observedDays < period.days) {
                            Text(
                                if (summary.observedDays == 0) "기록 수집 중 · 확인된 날짜가 아직 없어요."
                                else "확인된 날짜만 합산했어요. 다른 날짜는 사용 여부를 알 수 없어요.",
                                color = colors.muted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        TextButton(onClick = { showMonthDays = !showMonthDays }) {
                            Text(if (showMonthDays) "일별 기록 접기" else "일별 기록 보기")
                        }
                    }
                    if (period == UsagePeriod.WEEK || showMonthDays) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        val daily = if (period == UsagePeriod.MONTH) summary.dailyMillis.entries.reversed()
                            else summary.dailyMillis.entries
                        for ((date, duration) in daily) {
                            val dayLabel = if (date == today) "$date (조회일 · 부분)" else date.toString()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    dayLabel,
                                    modifier = Modifier.weight(1f),
                                    color = colors.muted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    duration?.let(::formatUsageDuration) ?: "조회된 기록 없음",
                                    modifier = Modifier.weight(1f),
                                    color = if (duration == null) colors.muted else colors.text,
                                    textAlign = TextAlign.End,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
