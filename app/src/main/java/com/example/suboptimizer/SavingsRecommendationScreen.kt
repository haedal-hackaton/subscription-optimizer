package com.example.suboptimizer

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import java.io.IOException
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

private val recommendationMedals = listOf("🥇", "🥈", "🥉")

@Composable
internal fun SavingsRecommendationScreen(
    subscriptions: SavedSubscriptions,
    usageState: UsageQueryState,
    onOpenMobilePlan: () -> Unit,
    onRetrySubscriptions: () -> Unit
) {
    val colors = dashboardColors()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val store = remember(context) { MobilePlanStore(context) }
    var loadAttempt by remember { mutableIntStateOf(0) }
    val planResult by produceState<Result<MobilePlan>?>(null, store, loadAttempt) {
        value = null
        try {
            store.plan.collect { value = Result.success(it) }
        } catch (error: IOException) {
            value = Result.failure(error)
        }
    }
    val plan = planResult?.getOrNull()
    val sources = remember(plan?.carrier) { plan?.carrier?.let(::bundleSourcesFor).orEmpty() }
    var offerLoadAttempt by remember { mutableIntStateOf(0) }
    val officialCatalog by produceState<OfficialBundleCatalog?>(null, sources, offerLoadAttempt) {
        value = null
        if (sources.isNotEmpty()) value = refreshOfficialBundleCatalog(sources)
    }
    val offers = remember(sources, officialCatalog) {
        officialCatalog?.offers ?: sources.flatMap { it.fallbackOffers }
    }
    val records = (subscriptions as? SavedSubscriptions.Loaded)?.records
    val usageSnapshot = (usageState as? UsageQueryState.Available)?.snapshot
    val recommendations = remember(records, plan, usageSnapshot, offers) {
        if (records == null || plan == null) emptyList()
        else bundleRecommendations(records, plan.carrier, usageSnapshot, offers).take(recommendationMedals.size)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { DashboardPageHeader("절약 추천") }
        item {
            DashboardCard {
                Text("내 구독 결합상품", style = MaterialTheme.typography.titleLarge)
                Text(
                    "후보 순위는 이 기기의 최근 7일 전면 사용이 관측된 앱 수와 앱별 사용일 합계를 우선해요. " +
                        "같으면 현재 통신사와 가격 정보 유무를 반영해요. " +
                        "오늘은 조회 시점까지의 기록이에요.",
                    color = colors.muted,
                    style = MaterialTheme.typography.bodySmall
                )
                when {
                    planResult == null -> Text("통신사 정보를 불러오고 있어요.", color = colors.muted)
                    plan == null -> {
                        Text("통신사 정보를 불러오지 못했어요.", color = colors.urgent)
                        TextButton(onClick = { loadAttempt++ }) { Text("다시 불러오기") }
                    }
                    plan.carrier == MobileCarrier.UNSPECIFIED -> {
                        Text("통신사를 등록하면 현재 통신사의 후보도 확인할 수 있어요.", color = colors.muted)
                        TextButton(onClick = onOpenMobilePlan) { Text("통신사 등록") }
                    }
                    else -> {
                        Text(listOfNotNull(plan.carrier.label, plan.planName).joinToString(" · "))
                        if (plan.familyDiscount.bundle != FamilyBundle.UNKNOWN) {
                            Text("이용 중인 결합 · ${plan.familyDiscount.bundle.label}", color = colors.muted)
                        }
                        TextButton(onClick = onOpenMobilePlan) { Text("통신사·요금제·결합 설정") }
                    }
                }
                val usageMessage = when (usageState) {
                    UsageQueryState.Loading -> "사용 기록을 조회하고 있어요."
                    UsageQueryState.AccessDenied -> "사용 기록 접근 권한이 없어 등록한 구독과 통신사로 후보를 찾아요."
                    is UsageQueryState.Failed -> "사용 기록을 불러오지 못해 등록한 구독과 통신사로 후보를 찾아요."
                    is UsageQueryState.Available -> null
                }
                usageMessage?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodySmall) }
                if (plan != null) {
                    if (officialCatalog == null) {
                        Text("공식 상품 정보를 확인 중이에요.", color = colors.muted)
                    } else {
                        if (officialCatalog?.unavailableSources?.isNotEmpty() == true) {
                            Text("일부 공식 상품 정보를 확인하지 못했어요.", color = colors.muted)
                        }
                        TextButton(onClick = { offerLoadAttempt++ }) { Text("공식 상품 새로고침") }
                    }
                }
            }
        }
        when (subscriptions) {
            SavedSubscriptions.Loading -> item { Text("등록한 구독을 불러오고 있어요.", color = colors.muted) }
            is SavedSubscriptions.Failed -> item {
                DashboardCard {
                    Text(subscriptions.message, color = colors.urgent)
                    TextButton(onClick = onRetrySubscriptions) { Text("다시 불러오기") }
                }
            }
            is SavedSubscriptions.Loaded -> if (plan != null && officialCatalog != null && recommendations.isEmpty()) {
                item {
                    DashboardCard {
                        Text(
                            if (officialCatalog?.unavailableSources?.isEmpty() == true)
                                "현재 상품 목록에 등록한 구독과 일치하는 조합이 없어요."
                            else "확인할 수 있었던 상품 중 일치하는 조합이 없어요.",
                            color = colors.muted
                        )
                    }
                }
            }
        }
        itemsIndexed(recommendations, key = { _, recommendation -> recommendation.offer.id }) { index, recommendation ->
            BundleRecommendationCard(recommendation, plan, rank = index + 1) {
                try {
                    uriHandler.openUri(recommendation.offer.sourceUrl)
                } catch (_: IllegalArgumentException) {
                    Toast.makeText(context, "공식 상품 안내를 열 수 없어요.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

@Composable
private fun BundleRecommendationCard(
    recommendation: BundleRecommendation,
    plan: MobilePlan?,
    rank: Int,
    onOpenSource: () -> Unit
) {
    val colors = dashboardColors()
    val offer = recommendation.offer
    val currency = remember { NumberFormat.getIntegerInstance(Locale.KOREA) }
    DashboardCard {
        Text(
            if (offer.availableAcrossCarriers) "${offer.provider.label} 제공 · 통신사 무관" else "${offer.provider.label} 요금제 혜택",
            color = colors.accent,
            style = MaterialTheme.typography.labelLarge
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = MaterialTheme.shapes.small, color = colors.tile, contentColor = colors.accent) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(recommendationMedals[rank - 1], Modifier.clearAndSetSemantics { },
                        style = MaterialTheme.typography.labelMedium)
                    Text("후보 ${rank}순위", style = MaterialTheme.typography.labelMedium)
                }
            }
            Text(offer.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        }
        Text(offer.services.joinToString(" + ") { it.displayName })
        offer.netflixTierPricesWon.values.minOrNull()?.let {
            Text("공식 일반가 월 ${currency.format(it)}원부터", color = colors.muted)
        }
        offer.standaloneMonthlyWon?.let { Text("공식 구독료 월 ${currency.format(it)}원", color = colors.muted) }
        for (service in offer.services) {
            val days = recommendation.observedDays[service]
            Text(
                "${service.displayName} · " + if (days == null) "사용일 확인 불가" else "7일 중 ${days}일 관측",
                color = colors.muted,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Text(offer.conditions, color = colors.muted, style = MaterialTheme.typography.bodySmall)
        recommendation.separateMonthlyWon?.let {
            Text("등록한 구독 월평균 · ${currency.format(it)}원", style = MaterialTheme.typography.titleMedium)
        }
        when {
            offer.officialCheckedOn == null ->
                Text("최신 가격과 가입 조건은 공식 안내에서 확인해 주세요.", color = colors.muted)
            recommendation.separateMonthlyWon == null ->
                Text("같은 서비스가 여러 건 등록되어 있어 결제액 확인이 필요해요.", color = colors.muted)
            offer.standaloneMonthlyWon != null ->
                MillieMonthlyComparison(offer.standaloneMonthlyWon, recommendation.separateMonthlyWon, currency)
            offer.netflixTierPricesWon.isNotEmpty() || recommendation.ktPlanCostChange(plan) != null ->
                BundleMonthlyComparisonFields(recommendation, plan, currency)
            offer.isKtChoiceDouble -> Text(
                "결합 할인 확인 필요 · 설정에서 현재 KT 요금제와 결합을 선택해 주세요. " +
                    "변경 뒤의 할인 구간을 확인할 수 있는 경우 월 비용을 비교해요.",
                color = colors.muted
            )
            else -> Text(
                "대상 요금제·결합 할인 확인 필요 · 통신비와 추가 OTT 요금을 확인해 주세요.",
                color = colors.muted
            )
        }
        TextButton(onClick = onOpenSource) { Text("공식 상품 안내 ›") }
        val sourceDate = offer.officialCheckedOn?.let { "공식 안내 조회일 $it" }
            ?: "기본 상품 안내 확인일 $BUNDLE_CATALOG_CHECKED_ON"
        Text(sourceDate, color = colors.muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun MillieMonthlyComparison(price: Long, registered: BigDecimal, currency: NumberFormat) {
    var confirmed by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(
            value = confirmed,
            role = Role.Checkbox,
            onValueChange = { confirmed = it }
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = confirmed, onCheckedChange = null)
        Text("대상 KT 요금제를 이용하고 같은 전자책 이용권을 별도로 결제 중이에요.")
    }
    if (confirmed) {
        BundleMonthlyDifference(registered, BigDecimal.valueOf(price), currency)
    }
}

@Composable
private fun BundleMonthlyComparisonFields(
    recommendation: BundleRecommendation,
    plan: MobilePlan?,
    currency: NumberFormat
) {
    val colors = dashboardColors()
    var tier by rememberSaveable { mutableStateOf<NetflixBundleTier?>(null) }
    var separateBilling by rememberSaveable { mutableStateOf(false) }
    Text("현재 넷플릭스 등급으로 비교", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (option in NetflixBundleTier.entries) {
            FilterChip(
                selected = tier == option,
                onClick = { tier = if (tier == option) null else option },
                label = { Text(option.label) }
            )
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(
            value = separateBilling,
            role = Role.Checkbox,
            onValueChange = { separateBilling = it }
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = separateBilling, onCheckedChange = null)
        Text("YouTube Premium 개인 요금제와 넷플릭스를 각각 결제 중이에요.")
    }
    recommendation.monthlyComparison(tier, youtubeIndividual = separateBilling, plan)?.let { comparison ->
        val planChange = comparison.ktPlanCostChange
        if (planChange == null) {
            Text("결합상품 월 ${currency.format(comparison.bundleMonthlyWon)}원 · 일반가", color = colors.muted)
        } else {
            Text("같은 OTT 등급을 유지할 때 추가 월 ${currency.format(comparison.bundleMonthlyWon)}원", color = colors.muted)
            if (planChange.baseIncreaseWon != 0L) {
                val feeDirection = if (planChange.baseIncreaseWon > 0L) "증가" else "감소"
                Text("휴대폰 기본요금 월 ${currency.format(abs(planChange.baseIncreaseWon))}원 $feeDirection", color = colors.muted)
                if (planChange.familyDiscountIncreaseWon != 0L) {
                    val discountDirection = if (planChange.familyDiscountIncreaseWon > 0) "증가" else "감소"
                    Text("가족 결합 할인 월 ${currency.format(abs(planChange.familyDiscountIncreaseWon))}원 $discountDirection", color = colors.muted)
                } else {
                    Text("가족 결합 할인 변동 없음", color = colors.muted)
                }
            }
        }
        recommendation.separateMonthlyWon?.let { current ->
            BundleMonthlyDifference(current, current - comparison.differenceWon, currency)
        }
        Text(
            when {
                planChange == null -> "기존 통신사와 결합을 유지하고 유독 12개월 약정을 이용하는 경우예요."
                planChange.baseIncreaseWon == 0L -> "현재 휴대폰 요금제와 가족 결합을 유지하고 OTT 결제만 바꾸는 경우예요."
                else -> "변경 후 비교액에는 현재 통신비 대비 기본료와 가족 결합 할인 변화가 포함돼요. " +
                    "선택약정 등 개인 할인과 위약금은 반영하지 않아요."
            },
            color = colors.muted
        )
    }
}

@Composable
private fun BundleMonthlyDifference(current: BigDecimal, after: BigDecimal, currency: NumberFormat) {
    val colors = dashboardColors()
    Surface(color = colors.tile, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("현재 개별 결제", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Text("${currency.format(current)}원/월", style = MaterialTheme.typography.titleMedium)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("변경 후 비교액", style = MaterialTheme.typography.labelMedium, color = colors.muted)
                Text("${currency.format(after)}원/월", style = MaterialTheme.typography.titleMedium, color = colors.accent)
            }
        }
    }
    val difference = current - after
    Text(
        when (difference.signum()) {
            1 -> "예상 월 절감 ${currency.format(difference)}원"
            -1 -> "변경하면 월 ${currency.format(difference.abs())}원 더 들어요."
            else -> "등록한 구독 합계와 월 비용이 같아요."
        },
        style = MaterialTheme.typography.titleLarge
    )
}
