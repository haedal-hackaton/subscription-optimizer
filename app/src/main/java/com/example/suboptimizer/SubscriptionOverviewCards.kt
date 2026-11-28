package com.example.suboptimizer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.time.format.DateTimeFormatter

internal val subscriptionShortDate: DateTimeFormatter = DateTimeFormatter.ofPattern("MM.dd")

private val pickerLeadServices = listOf(
    CatalogService.NETFLIX, CatalogService.YOUTUBE_PREMIUM, CatalogService.SPOTIFY,
    CatalogService.COUPANG_WOW, CatalogService.NAVER_PLUS, CatalogService.MILLIE
)

internal val servicePickerRows: List<List<CatalogService>> =
    (pickerLeadServices + CatalogService.entries.filter { it.availableForRegistration && it !in pickerLeadServices })
        .chunked(2)

@Composable
internal fun SubscriptionSummaryCard(
    monthlyCost: String,
    nextSubscription: Subscription?,
    enabled: Boolean,
    onOpenDetail: (String) -> Unit
) {
    val colors = dashboardColors()
    DashboardCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(Modifier.weight(1.1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("월 구독료 합계", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                Text(monthlyCost, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("연간 결제액은 월 단위로 환산", color = colors.muted, style = MaterialTheme.typography.bodySmall)
            }
            val openNextPayment = if (nextSubscription != null) {
                Modifier.clip(MaterialTheme.shapes.medium).clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = "다음 결제 구독 상세 보기",
                    onClick = { onOpenDetail(nextSubscription.id) }
                )
            } else Modifier
            Column(Modifier.weight(1f).then(openNextPayment), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("다음 결제 예정", color = colors.muted, style = MaterialTheme.typography.bodyMedium)
                Text(
                    nextSubscription?.let { "${it.nextPaymentDate.format(subscriptionShortDate)} · ${it.serviceName}" } ?: "예정 없음",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
internal fun <T> DashboardTabs(
    options: List<Pair<T, String>>,
    selected: T,
    enabled: Boolean = true,
    onSelect: (T) -> Unit
) {
    val colors = dashboardColors()
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((option, label) in options) {
            val active = option == selected
            Surface(
                modifier = Modifier.weight(1f),
                shape = CircleShape,
                color = if (active) colors.accent else colors.surface,
                contentColor = if (active) MaterialTheme.colorScheme.onPrimary else colors.muted
            ) {
                Box(
                    Modifier.selectable(active, enabled = enabled, role = Role.Tab, onClick = { onSelect(option) })
                        .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(label, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
internal fun RegistrationServiceCard(
    service: CatalogService,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = dashboardColors()
    Surface(
        onClick = onClick,
        modifier = modifier,
        color = if (selected) colors.tile else colors.surface,
        shape = MaterialTheme.shapes.large,
        border = if (selected) BorderStroke(2.dp, colors.accent) else null
    ) {
        Column(
            Modifier.heightIn(min = 142.dp).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CatalogServiceBadge(service, Modifier.size(44.dp))
            Text(service.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(service.categoryLabel, color = colors.muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun MonthlyScheduledPaymentCard(month: ScheduledSubscriptionMonth, money: NumberFormat) {
    val colors = dashboardColors()
    DashboardCard(modifier = Modifier.padding(bottom = 10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${month.month.year}년 ${month.month.monthValue}월", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text("${money.format(month.totalWon)}원", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.End)
        }
        HorizontalDivider(color = colors.tile)
        for (subscription in month.subscriptions) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(subscription.nextPaymentDate.format(subscriptionShortDate), color = colors.muted)
                Text(subscription.serviceName, Modifier.weight(1f))
                Text("${money.format(subscription.amountWon)}원", textAlign = TextAlign.End)
            }
        }
    }
}
