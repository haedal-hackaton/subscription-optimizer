package com.example.suboptimizer

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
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
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.io.IOException
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun MembershipBenefitTotalsCard(
    subscription: Subscription,
    service: CatalogService,
    today: LocalDate,
    store: SubscriptionStore,
    onWriteInProgressChanged: (Boolean) -> Unit
) {
    val colors = dashboardColors()
    val formatter = remember { NumberFormat.getIntegerInstance(Locale.KOREA) }
    val subscriptionId = subscription.id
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
    var showEditor by rememberSaveable(subscriptionId) { mutableStateOf(false) }
    var editing by rememberSaveable(subscriptionId, stateSaver = membershipBenefitEditorSaver) {
        mutableStateOf<MembershipBenefitTotal?>(null)
    }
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
            if (totals.isNotEmpty()) {
                Text(
                    "현재 등록한 구독료와 저장한 기간 합계를 비교해요." +
                        if (isNaver) " Npay 1P는 1원으로 환산해요." else "",
                    color = colors.muted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            OutlinedButton(enabled = !writing, onClick = {
                error = null
                editing = null
                showEditor = true
            }) { Text("기간 합계 입력") }
            for (total in totals) {
                HorizontalDivider(color = colors.tile)
                Text("${total.start} ~ ${total.end}", color = colors.muted)
                Text("$amountLabel ${formatter.format(total.amount)}$unit", style = MaterialTheme.typography.titleMedium)
                MembershipBenefitComparisonText(compareMembershipBenefit(subscription, total, today), formatter)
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
        val context = LocalContext.current
        var start by rememberSaveable { mutableStateOf(current?.start?.toString().orEmpty()) }
        var end by rememberSaveable { mutableStateOf(current?.end?.toString().orEmpty()) }
        var amount by rememberSaveable { mutableStateOf(current?.amount?.toString().orEmpty()) }
        var launchFailed by remember { mutableStateOf(false) }
        var readingCapture by remember { mutableStateOf(false) }
        var captureStatus by rememberSaveable { mutableStateOf<String?>(null) }
        val captureScope = rememberCoroutineScope()
        val captureContract = remember { PickVisualMedia() }
        val capturePicker = if (isNaver) null else rememberLauncherForActivityResult(captureContract) { uri ->
            if (uri != null) {
                readingCapture = true
                captureStatus = null
                error = null
                captureScope.launch {
                    try {
                        val capture = readWowBenefitCapture(context, uri, today)
                        if (capture == null) {
                            captureStatus = "절약 합계를 확인하지 못했어요. 와우 멤버십 혜택 화면을 다시 고르거나 직접 입력해 주세요."
                        } else {
                            amount = capture.amountWon.toString()
                            val period = capture.period
                            captureStatus = when {
                                current != null -> "캡처에서 읽은 금액과 기존 기간을 확인해 주세요."
                                period == null -> "금액만 채웠어요. 같은 혜택의 시작일과 마지막 날을 확인해 주세요."
                                else -> {
                                    start = period.start.toString()
                                    end = period.endInclusive.toString()
                                    "금액과 기간을 채웠어요. 캡처의 내용과 맞는지 확인해 주세요."
                                }
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        captureStatus = "캡처를 읽지 못했어요. 다시 선택하거나 직접 입력해 주세요."
                    } finally {
                        readingCapture = false
                    }
                }
            }
        }
        val canEdit = !writing && !readingCapture
        val appName = if (isNaver) "네이버" else "쿠팡"
        AlertDialog(
            onDismissRequest = { if (!writing) showEditor = false },
            title = { Text(if (current == null) "기간 합계 입력" else "기간 합계 수정") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        enabled = canEdit,
                        onClick = {
                            val intent = if (isNaver) naverRewardDetailsIntent()
                            else context.packageManager.getLaunchIntentForPackage(COUPANG_SHOPPING_PACKAGE)
                            launchFailed = !openMembershipApp(context, intent)
                        }
                    ) {
                        Text(if (isNaver) "네이버 앱에서 적립 내역 보기" else "쿠팡 앱 열기")
                    }
                    Text(
                        if (isNaver) {
                            "쇼핑 적립 상세 내역에서 해당 기간의 확정 멤버십 추가 적립액을 확인해 주세요."
                        } else {
                            "마이쿠팡 → 와우 멤버십에서 절약 금액과 기간을 확인해 주세요."
                        },
                        color = colors.muted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (launchFailed) {
                        Text("${appName} 앱을 열 수 없어요. ${appName} 앱 설치 상태를 확인해 주세요.", color = colors.urgent)
                    }
                    if (capturePicker != null) {
                        OutlinedButton(enabled = canEdit, onClick = {
                            try {
                                capturePicker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                            } catch (_: ActivityNotFoundException) {
                                captureStatus = "사진 선택기를 열 수 없어요. 직접 입력해 주세요."
                            }
                        }) { Text("캡처에서 불러오기") }
                        Text("선택한 사진을 이 기기에서 읽어요. 저장할 값을 확인해 주세요.", color = colors.muted)
                        if (readingCapture) Text("캡처를 읽는 중이에요.", color = colors.muted)
                        captureStatus?.let { Text(it, color = colors.muted) }
                    }
                    Text("공식 내역에서 확인한 이용 기간의 시작일과 마지막 날을 입력해 주세요.")
                    OutlinedTextField(
                        value = start, onValueChange = { start = it }, label = { Text("시작일 (YYYY-MM-DD)") },
                        singleLine = true, readOnly = current != null, enabled = canEdit, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = end, onValueChange = { end = it }, label = { Text("마지막 날 (YYYY-MM-DD)") },
                        singleLine = true, readOnly = current != null, enabled = canEdit, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = amount, onValueChange = { amount = it }, label = { Text("$amountLabel ($unit)") },
                        singleLine = true, enabled = canEdit, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    error?.let { Text(it, color = colors.urgent) }
                }
            },
            confirmButton = {
                TextButton(enabled = canEdit, onClick = {
                    write {
                        val total = parseMembershipBenefitTotal(start, end, amount, today)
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

private val membershipBenefitEditorSaver = listSaver<MembershipBenefitTotal?, String>(
    save = { record ->
        if (record == null) emptyList() else listOf(record.start.toString(), record.end.toString(), record.amount.toString())
    },
    restore = { values ->
        if (values.isEmpty()) null else MembershipBenefitTotal(LocalDate.parse(values[0]), LocalDate.parse(values[1]), values[2].toLong())
    }
)

private fun naverRewardDetailsIntent(): Intent {
    val uri = Uri.Builder()
        .scheme("naversearchapp")
        .authority("inappbrowser")
        .appendQueryParameter("url", "https://new-m.pay.naver.com/navermembership/shoppingbenefit/basic")
        .appendQueryParameter("target", "new")
        .appendQueryParameter("version", "6")
        .build()
    return Intent(Intent.ACTION_VIEW, uri)
        .addCategory(Intent.CATEGORY_BROWSABLE)
        .setPackage(NAVER_APP_PACKAGE)
}

private fun openMembershipApp(context: Context, intent: Intent?): Boolean {
    if (intent == null) return false
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

@Composable
private fun MembershipBenefitComparisonText(comparison: MembershipBenefitComparison?, formatter: NumberFormat) {
    val colors = dashboardColors()
    if (comparison == null) {
        Text(
            "한 달이나 등록한 연간 결제 주기에 해당하는 전체 기간의 기록을 비교할 수 있어요.",
            color = colors.muted,
            style = MaterialTheme.typography.bodySmall
        )
        return
    }
    val feeLabel = when (comparison.basis) {
        MembershipFeeBasis.MONTHLY -> "등록 월간 구독료"
        MembershipFeeBasis.ANNUAL_MONTHLY_AVERAGE -> "등록 연간 구독료의 월평균"
        MembershipFeeBasis.ANNUAL -> "등록 연간 구독료"
    }
    Text("$feeLabel · ${formatter.format(comparison.feeWon)}원", color = colors.muted)
    val difference = comparison.benefitMinusFeeWon
    val amount = formatter.format(difference.abs())
    Text(
        when (difference.signum()) {
            -1 -> "기록한 혜택이 구독료보다 ${amount}원 적어요."
            1 -> "기록한 혜택이 구독료보다 ${amount}원 많아요."
            else -> "기록한 혜택과 구독료가 같아요."
        }
    )
    if (comparison.inProgress) {
        Text("이용 기간이 진행 중이라 혜택이 더 추가될 수 있어요.", color = colors.muted,
            style = MaterialTheme.typography.bodySmall)
    }
}
