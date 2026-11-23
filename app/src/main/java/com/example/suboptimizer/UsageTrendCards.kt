package com.example.suboptimizer

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun UsageHistoryCard(
    service: CatalogService,
    summary: WeeklyUsageSummary?,
    historyError: Boolean,
    usageState: UsageQueryState
) {
    val colors = dashboardColors()
    val appName = requireNotNull(service.app).displayName
    DashboardCard {
        Text("$appName 전면 사용 추이", style = MaterialTheme.typography.titleLarge)
        Text(
            "앱을 열거나 새로고침하면 조회한 $appName 전면 사용 시간을 날짜별로 이 기기에 저장해요. " +
                "오늘은 주별 비교에서 제외해요.",
            color = colors.muted,
            style = MaterialTheme.typography.bodySmall
        )
        when {
            usageState == UsageQueryState.AccessDenied -> Text(
                "사용 기록 접근을 허용하면 저장된 주별 추이를 확인할 수 있어요.",
                color = colors.muted
            )
            usageState is UsageQueryState.Failed -> Text(
                "사용 기록을 다시 조회하면 주별 추이를 확인할 수 있어요.",
                color = colors.muted
            )
            usageState == UsageQueryState.Loading ->
                Text("$appName 사용 기록을 조회하고 있어요.", color = colors.muted)
            historyError -> Text(
                "저장한 $appName 사용 기록을 읽거나 갱신하지 못했어요.",
                color = colors.urgent
            )
            summary == null -> Text("저장한 사용 기록을 불러오고 있어요.", color = colors.muted)
            else -> {
                for (week in summary.weeks) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("${week.start} ~ ${week.endInclusive}", style = MaterialTheme.typography.bodySmall)
                            Text("관측 ${week.observedDays}/7일", color = colors.muted, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            week.observedMillis?.let(::formatUsageDuration) ?: "확인 불가",
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.End,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                val decline = summary.decline
                if (decline != null) {
                    Text(
                        "세 주 모두 기록이 있는 같은 요일 ${decline.matchedDays}일의 합계 · " +
                            decline.weeklyMillis.joinToString(" → ", transform = ::formatUsageDuration),
                        color = colors.accent,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(
                    "주별 합계는 조회된 날짜 기준이에요. 기록이 빠진 날은 사용 여부를 확인할 수 없어요.",
                    color = colors.muted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
internal fun UsageTrendInsightCard(
    service: CatalogService,
    decline: WeeklyUsageDecline,
    actionLabel: String,
    onAction: () -> Unit
) {
    val appName = requireNotNull(service.app).displayName
    val playback = service == CatalogService.SPOTIFY
    val metric = if (playback) "$appName 재생 시간" else "$appName 앱 전면 사용 시간"
    val guidance = if (playback) {
        "이 기기의 재생 감지 기록이에요. 오늘과 재생 기록이 없는 날은 비교에서 제외해요."
    } else {
        "이 기기의 앱 전면 사용 시간 기준이에요. 웹이나 다른 기기에서 쓴 시간은 포함하지 않아요."
    }
    ReviewInsightCard(
        title = "${service.displayName} 구독을 점검해 보세요",
        evidence = "최근 3주 동안 같은 요일 ${decline.matchedDays}일에 관측한 ${metric}이 " +
            decline.weeklyMillis.joinToString(" → ", transform = ::formatUsageDuration) + "로 줄었어요.",
        guidance = guidance,
        actionLabel = actionLabel,
        onAction = onAction
    )
}
