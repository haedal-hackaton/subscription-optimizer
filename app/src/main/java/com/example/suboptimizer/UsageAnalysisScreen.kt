package com.example.suboptimizer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun UsageAnalysisScreen(
    usageState: UsageQueryState,
    subscriptions: SavedSubscriptions,
    settingsError: String?,
    onRefresh: () -> Unit,
    onOpenAccessSettings: () -> Unit,
    onRetrySubscriptions: () -> Unit
) {
    val colors = dashboardColors()
    val snapshot = (usageState as? UsageQueryState.Available)?.snapshot
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { DashboardPageHeader("사용 분석") }
        item {
            DashboardCard {
                Text("연결 앱 최근 7일", style = MaterialTheme.typography.titleLarge)
                when (usageState) {
                    UsageQueryState.Loading -> {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("사용 기록을 조회하고 있어요.", color = colors.muted)
                    }
                    UsageQueryState.AccessDenied -> {
                        Text("사용 기록 접근을 허용하면 연결 앱의 전면 사용 시간을 볼 수 있어요.", color = colors.muted)
                    }
                    is UsageQueryState.Failed -> Text("조회 실패: ${usageState.message}", color = colors.urgent)
                    is UsageQueryState.Available -> {
                        val window = usageState.snapshot.window
                        Text(window.formatRange(window.startMillis), color = colors.muted)
                        Text(
                            "오늘은 조회 시점까지 집계합니다. Android 기록 보관 기간이나 누락으로 일부 날짜의 기록이 없을 수 있습니다.",
                            color = colors.muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                settingsError?.let { Text(it, color = colors.urgent) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenAccessSettings) { Text("사용 기록 접근 설정") }
                    FilledTonalButton(onClick = onRefresh, enabled = usageState != UsageQueryState.Loading) {
                        Text("새로고침")
                    }
                }
            }
        }
        when (subscriptions) {
            SavedSubscriptions.Loading -> item {
                Text("등록한 구독을 불러오는 중이에요.", color = colors.muted)
            }
            is SavedSubscriptions.Failed -> item {
                DashboardCard {
                    Text(subscriptions.message, color = colors.urgent)
                    TextButton(onClick = onRetrySubscriptions) { Text("다시 불러오기") }
                }
            }
            is SavedSubscriptions.Loaded -> {
                val linked = subscriptions.records.mapNotNull { it.appPackageName }
                    .filter { it.isNotBlank() }.distinct()
                if (linked.isEmpty()) {
                    item {
                        DashboardCard(containerColor = colors.tile) {
                            Text("내 구독에서 사용량을 확인할 앱을 연결해 주세요.", color = colors.muted)
                        }
                    }
                }
                items(linked, key = { "linked:$it" }) { packageName ->
                    val name = CatalogService.forPackage(packageName)?.app?.displayName ?: packageName
                    UsageCard(name, colors) { LinkedAppUsage(packageName, usageState) }
                }
            }
        }

        item {
            Text("오늘 전면 사용 앱", style = MaterialTheme.typography.titleLarge, color = colors.text)
            if (snapshot != null) {
                Text(snapshot.window.formatRange(snapshot.window.todayStartMillis), color = colors.muted)
                if (snapshot.todayApps.isEmpty()) {
                    Text("오늘 조회된 전면 사용 기록이 없습니다.", color = colors.muted)
                }
            }
        }
        items(snapshot?.todayApps.orEmpty(), key = { "today:${it.packageName}" }) { app ->
            UsageCard(app.name, colors) {
                CatalogService.forPackage(app.packageName)?.let { service ->
                    Text("지원 서비스 관련 앱 · ${service.displayName}", color = colors.accent)
                }
                Text(app.packageName, style = MaterialTheme.typography.bodySmall, color = colors.muted)
                Text(formatUsageDuration(app.milliseconds))
            }
        }
        item {
            Text(
                "전면 사용 시간은 백그라운드 재생이나 계정 전체 이용량을 포함하지 않습니다. " +
                    "조회된 기록이 없더라도 실제 사용 여부는 알 수 없습니다. " +
                    "다중 창과 기록 누락에 따라 집계가 달라질 수 있습니다.",
                color = colors.muted,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun UsageCard(title: String, colors: DashboardColors, content: @Composable ColumnScope.() -> Unit) {
    DashboardCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IconBadge(DashboardGlyph.CHART, colors, 36)
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
        content()
    }
}
