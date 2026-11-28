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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.text.style.TextOverflow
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
    SavingsRecommendationContent(
        subscriptions = subscriptions,
        usageState = usageState,
        planResult = planResult,
        officialCatalog = officialCatalog,
        offers = offers,
        onOpenMobilePlan = onOpenMobilePlan,
        onRetrySubscriptions = onRetrySubscriptions,
        onRetryPlan = { loadAttempt++ },
        onRefreshOffers = { offerLoadAttempt++ },
        onOpenSource = { offer ->
            try {
                uriHandler.openUri(offer.sourceUrl)
            } catch (_: IllegalArgumentException) {
                Toast.makeText(context, "공식 상품 안내를 열 수 없어요.", Toast.LENGTH_SHORT).show()
            }
        }
    )
}

@Composable
internal fun SavingsRecommendationContent(
    subscriptions: SavedSubscriptions,
    usageState: UsageQueryState,
    planResult: Result<MobilePlan>?,
    officialCatalog: OfficialBundleCatalog?,
    offers: List<BundleOffer>,
    onOpenMobilePlan: () -> Unit,
    onRetrySubscriptions: () -> Unit,
    onRetryPlan: () -> Unit,
    onRefreshOffers: () -> Unit,
    onOpenSource: (BundleOffer) -> Unit
) {
    val colors = dashboardColors()
    val currency = remember { NumberFormat.getIntegerInstance(Locale.KOREA) }
    val plan = planResult?.getOrNull()
    val records = (subscriptions as? SavedSubscriptions.Loaded)?.records
    val usageSnapshot = (usageState as? UsageQueryState.Available)?.snapshot
    val recommendations = remember(records, plan, usageSnapshot, offers) {
        if (records == null || plan == null) emptyList()
        else bundleRecommendations(records, plan.carrier, usageSnapshot, offers).take(recommendationMedals.size)
    }
    val candidates = recommendations.map { recommendation ->
        key(recommendation.offer.id) {
            var tier by rememberSaveable { mutableStateOf<NetflixBundleTier?>(null) }
            var confirmed by rememberSaveable { mutableStateOf(false) }
            BundleCandidate(
                recommendation = recommendation,
                tier = tier,
                confirmed = confirmed,
                comparison = recommendation.checkedComparison(plan, tier, confirmed),
                onSelectTier = { tier = if (tier == it) null else it },
                onConfirm = { confirmed = it }
            )
        }
    }
    val maxSaving = candidates.mapNotNull { it.comparison?.savingWon }.maxOrNull()
    val monthlyTotal = remember(records) { records?.let { subscriptionCosts(it).monthlyAverageWon } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { DashboardPageHeader("절약 추천") }
        item {
            DashboardCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DashboardIcon(DashboardGlyph.SETTINGS, colors.accent)
                    Text("통신사 / 요금제", style = MaterialTheme.typography.titleLarge)
                }
                val missingPlanLabel = if (planResult == null) "조회 중" else "확인 필요"
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RecommendationMetric(
                        label = "현재 통신사",
                        value = plan?.let { if (it.carrier == MobileCarrier.UNSPECIFIED) "미등록" else it.carrier.label }
                            ?: missingPlanLabel,
                        modifier = Modifier.weight(1f)
                    )
                    RecommendationMetric(
                        label = "현재 요금제",
                        value = if (plan == null) missingPlanLabel else plan.planName ?: "미등록",
                        modifier = Modifier.weight(1f)
                    )
                }
                when {
                    planResult == null -> Text("통신사 정보를 불러오고 있어요.", color = colors.muted)
                    plan == null -> {
                        Text("통신사 정보를 불러오지 못했어요.", color = colors.urgent)
                        TextButton(onClick = onRetryPlan) { Text("다시 불러오기") }
                    }
                    plan.carrier == MobileCarrier.UNSPECIFIED -> {
                        Text("통신사를 등록하면 현재 통신사의 후보도 확인할 수 있어요.", color = colors.muted)
                        TextButton(onClick = onOpenMobilePlan) { Text("통신사 등록") }
                    }
                    else -> {
                        if (plan.familyDiscount.bundle != FamilyBundle.UNKNOWN) {
                            Text("이용 중인 결합 · ${plan.familyDiscount.bundle.label}", color = colors.muted)
                        }
                        TextButton(onClick = onOpenMobilePlan) { Text("통신사·요금제·결합 설정") }
                    }
                }
            }
        }
        item {
            DashboardCard {
                val missingRecordsLabel = if (subscriptions == SavedSubscriptions.Loading) "조회 중" else "확인 필요"
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    RecommendationMetric(
                        label = "등록한 구독",
                        value = records?.let { "${it.size}개" } ?: missingRecordsLabel,
                        modifier = Modifier.weight(1f),
                        icon = DashboardGlyph.CARD
                    )
                    RecommendationMetric(
                        label = "월 구독료",
                        value = monthlyTotal?.let { "${currency.format(it)}원" } ?: missingRecordsLabel,
                        modifier = Modifier.weight(1f),
                        icon = DashboardGlyph.WALLET
                    )
                    RecommendationMetric(
                        label = "예상 절약",
                        value = maxSaving?.let { "최대 ${currency.format(it)}원/월" } ?: "확인 필요",
                        modifier = Modifier.weight(1f),
                        icon = DashboardGlyph.SAVINGS
                    )
                }
                if (!records.isNullOrEmpty()) {
                    Text(
                        records.joinToString(", ") { it.serviceName },
                        color = colors.muted,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("추천 요금제", style = MaterialTheme.typography.titleLarge)
                Text(
                    "후보 순위는 이 기기의 최근 7일 전면 사용이 관측된 앱 수와 앱별 사용일 합계를 우선해요. " +
                        "같으면 현재 통신사와 가격 정보 유무를 반영해요. " +
                        "오늘은 조회 시점까지의 기록이에요.",
                    color = colors.muted,
                    style = MaterialTheme.typography.bodySmall
                )
                val usageMessage = when (usageState) {
                    UsageQueryState.Loading -> "사용 기록을 조회하고 있어요."
                    UsageQueryState.AccessDenied -> "사용 기록 접근 권한이 없어 등록한 구독과 통신사로 후보를 찾아요."
                    is UsageQueryState.Failed -> "사용 기록을 불러오지 못해 등록한 구독과 통신사로 후보를 찾아요."
                    is UsageQueryState.Available -> null
                }
                usageMessage?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodySmall) }
                if (plan != null) {
                    val catalogStatus = when {
                        officialCatalog == null -> "공식 상품 정보를 확인 중이에요."
                        officialCatalog.unavailableSources.isNotEmpty() -> "일부 공식 상품 정보를 확인하지 못했어요."
                        else -> null
                    }
                    catalogStatus?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodySmall) }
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
                            if (officialCatalog.unavailableSources.isEmpty())
                                "현재 상품 목록에 등록한 구독과 일치하는 조합이 없어요."
                            else "확인할 수 있었던 상품 중 일치하는 조합이 없어요.",
                            color = colors.muted
                        )
                    }
                }
            }
        }
        itemsIndexed(candidates, key = { _, candidate -> candidate.recommendation.offer.id }) { index, candidate ->
            BundleRecommendationCard(candidate, plan, currency, rank = index + 1) {
                onOpenSource(candidate.recommendation.offer)
            }
        }
        if (plan != null && officialCatalog != null) {
            item { TextButton(onClick = onRefreshOffers) { Text("공식 상품 새로고침") } }
        }
    }
}

@Composable
private fun RecommendationMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    icon: DashboardGlyph? = null
) {
    val colors = dashboardColors()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (icon != null) DashboardIcon(icon, colors.accent)
        Text(label, color = colors.muted, style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

private data class BundleCandidate(
    val recommendation: BundleRecommendation,
    val tier: NetflixBundleTier?,
    val confirmed: Boolean,
    val comparison: CheckedBundleComparison?,
    val onSelectTier: (NetflixBundleTier) -> Unit,
    val onConfirm: (Boolean) -> Unit
)

private data class CheckedBundleComparison(
    val currentMonthlyWon: BigDecimal,
    val differenceWon: BigDecimal,
    val netflixComparison: BundleMonthlyComparison? = null
) {
    val savingWon: BigDecimal get() = differenceWon.max(BigDecimal.ZERO)
}

private fun BundleRecommendation.checkedComparison(
    plan: MobilePlan?,
    tier: NetflixBundleTier?,
    confirmed: Boolean
): CheckedBundleComparison? {
    if (offer.officialCheckedOn == null || !confirmed) return null
    val current = separateMonthlyWon ?: return null
    offer.standaloneMonthlyWon?.let { price ->
        return CheckedBundleComparison(current, current - BigDecimal.valueOf(price))
    }
    val comparison = monthlyComparison(tier, youtubeIndividual = confirmed, plan = plan) ?: return null
    return CheckedBundleComparison(current, comparison.differenceWon, comparison)
}

@Composable
private fun BundleRecommendationCard(
    candidate: BundleCandidate,
    plan: MobilePlan?,
    currency: NumberFormat,
    rank: Int,
    onOpenSource: () -> Unit
) {
    val colors = dashboardColors()
    val offer = candidate.recommendation.offer
    var expanded by rememberSaveable { mutableStateOf(false) }
    DashboardCard {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(offer.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    offer.services.joinToString(" + ") { it.displayName },
                    color = colors.muted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RecommendationMetric(
                label = "현재 대비 예상 절약",
                value = candidate.comparison?.let { "${currency.format(it.savingWon)}원/월" } ?: "확인 필요",
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "접기" else "자세히 보기")
            }
        }
        if (expanded) {
            HorizontalDivider()
            BundleRecommendationDetails(candidate, plan, currency, onOpenSource)
        }
    }
}

@Composable
private fun BundleRecommendationDetails(
    candidate: BundleCandidate,
    plan: MobilePlan?,
    currency: NumberFormat,
    onOpenSource: () -> Unit
) {
    val colors = dashboardColors()
    val recommendation = candidate.recommendation
    val offer = recommendation.offer
    Text(
        if (offer.availableAcrossCarriers) "${offer.provider.label} 제공 · 통신사 무관" else "${offer.provider.label} 요금제 혜택",
        color = colors.accent,
        style = MaterialTheme.typography.labelLarge
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
        offer.standaloneMonthlyWon != null -> {
            ComparisonConfirmation(
                "대상 KT 요금제를 이용하고 같은 전자책 이용권을 별도로 결제 중이에요.",
                candidate.confirmed,
                candidate.onConfirm
            )
            candidate.comparison?.let { BundleMonthlyDifference(it, currency) }
        }
        offer.netflixTierPricesWon.isNotEmpty() || recommendation.ktPlanCostChange(plan) != null ->
            BundleMonthlyComparisonFields(candidate, currency)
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

@Composable
private fun ComparisonConfirmation(label: String, confirmed: Boolean, onConfirm: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(
            value = confirmed,
            role = Role.Checkbox,
            onValueChange = onConfirm
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = confirmed, onCheckedChange = null)
        Text(label)
    }
}

@Composable
private fun BundleMonthlyComparisonFields(
    candidate: BundleCandidate,
    currency: NumberFormat
) {
    val colors = dashboardColors()
    Text("현재 넷플릭스 등급으로 비교", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (option in NetflixBundleTier.entries) {
            FilterChip(
                selected = candidate.tier == option,
                onClick = { candidate.onSelectTier(option) },
                label = { Text(option.label) }
            )
        }
    }
    ComparisonConfirmation(
        "YouTube Premium 개인 요금제와 넷플릭스를 각각 결제 중이에요.",
        candidate.confirmed,
        candidate.onConfirm
    )
    val checkedComparison = candidate.comparison ?: return
    checkedComparison.netflixComparison?.let { comparison ->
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
        BundleMonthlyDifference(checkedComparison, currency)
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
private fun BundleMonthlyDifference(comparison: CheckedBundleComparison, currency: NumberFormat) {
    val colors = dashboardColors()
    val current = comparison.currentMonthlyWon
    val difference = comparison.differenceWon
    val after = current - difference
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
    Text(
        when (difference.signum()) {
            1 -> "예상 월 절감 ${currency.format(difference)}원"
            -1 -> "변경하면 월 ${currency.format(difference.abs())}원 더 들어요."
            else -> "등록한 구독 합계와 월 비용이 같아요."
        },
        style = MaterialTheme.typography.titleLarge
    )
}
