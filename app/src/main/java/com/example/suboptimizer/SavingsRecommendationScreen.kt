package com.example.suboptimizer

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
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
import java.text.NumberFormat
import java.util.Locale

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
    val records = (subscriptions as? SavedSubscriptions.Loaded)?.records
    val usageSnapshot = (usageState as? UsageQueryState.Available)?.snapshot
    val recommendations = remember(records, plan, usageSnapshot) {
        if (records == null || plan == null) emptyList()
        else bundleRecommendations(records, plan.carrier, usageSnapshot).take(recommendationMedals.size)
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
                    "등록한 구독이 함께 포함된 상품을 최대 3개 보여줘요. 최근 7일에 전면 사용이 관측된 앱 수와 " +
                        "앱별 사용일 합계를 우선해요. 같으면 현재 통신사와 가격 정보 유무를 반영해요. " +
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
                        TextButton(onClick = onOpenMobilePlan) { Text("통신사·요금제 수정") }
                    }
                }
                val usageMessage = when (usageState) {
                    UsageQueryState.Loading -> "사용 기록을 조회하고 있어요."
                    UsageQueryState.AccessDenied -> "사용 기록 접근 권한이 없어 등록한 구독과 통신사로 후보를 찾아요."
                    is UsageQueryState.Failed -> "사용 기록을 불러오지 못해 등록한 구독과 통신사로 후보를 찾아요."
                    is UsageQueryState.Available -> null
                }
                usageMessage?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodySmall) }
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
            is SavedSubscriptions.Loaded -> if (plan != null && recommendations.isEmpty()) {
                item {
                    DashboardCard {
                        Text("현재 상품 목록에 등록한 구독과 일치하는 조합이 없어요.", color = colors.muted)
                        Text("넷플릭스·유튜브 프리미엄과 SKT의 넷플릭스·티빙 조합을 비교할 수 있어요.")
                    }
                }
            }
        }
        itemsIndexed(recommendations, key = { _, recommendation -> recommendation.offer.id }) { index, recommendation ->
            BundleRecommendationCard(recommendation, rank = index + 1) {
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
private fun BundleRecommendationCard(recommendation: BundleRecommendation, rank: Int, onOpenSource: () -> Unit) {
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
                    Text("${rank}순위", style = MaterialTheme.typography.labelMedium)
                }
            }
            Text(offer.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        }
        Text(offer.services.joinToString(" + ") { it.displayName })
        offer.netflixTierPricesWon.values.minOrNull()?.let { minimum ->
            Text("공식 일반가 월 ${currency.format(minimum)}원부터", color = colors.muted)
        }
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
            Text("등록한 두 구독 월평균 · ${currency.format(it)}원", style = MaterialTheme.typography.titleMedium)
        }
        when {
            recommendation.separateMonthlyWon == null ->
                Text("같은 서비스가 여러 건 등록되어 있어 결제액 확인이 필요해요.", color = colors.muted)
            offer.netflixTierPricesWon.isNotEmpty() -> BundleMonthlyComparisonFields(recommendation, currency)
            else -> Text("대상 요금제의 실제 추가 비용을 확인해야 월 비용을 비교할 수 있어요.", color = colors.muted)
        }
        TextButton(onClick = onOpenSource) { Text("공식 상품 안내 ›") }
        Text("공식 안내 확인일 $BUNDLE_CATALOG_CHECKED_ON", color = colors.muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun BundleMonthlyComparisonFields(recommendation: BundleRecommendation, currency: NumberFormat) {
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
    recommendation.monthlyComparison(tier, youtubeIndividual = separateBilling)?.let { comparison ->
        Text("결합상품 월 ${currency.format(comparison.bundleMonthlyWon)}원 · 일반가", color = colors.muted)
        val difference = comparison.differenceWon
        Text(
            when (difference.signum()) {
                1 -> "예상 월 절감 ${currency.format(difference)}원"
                -1 -> "결합상품이 월 ${currency.format(difference.abs())}원 더 비싸요."
                else -> "등록한 구독 합계와 월 비용이 같아요."
            },
            style = MaterialTheme.typography.titleLarge
        )
        Text("12개월 약정을 유지할 때의 월 비용 비교예요. 가입 전에 최신 가격과 조건을 확인해 주세요.", color = colors.muted)
    }
}
