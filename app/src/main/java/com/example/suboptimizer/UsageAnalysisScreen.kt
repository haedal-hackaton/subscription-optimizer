package com.example.suboptimizer

import android.content.pm.PackageManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

@Composable
internal fun UsageAnalysisScreen(
    usageState: UsageQueryState,
    subscriptions: SavedSubscriptions,
    settingsError: String?,
    onRefresh: () -> Unit,
    onOpenAccessSettings: () -> Unit,
    onRetrySubscriptions: () -> Unit,
    historyByPackage: Map<String, List<ObservedUsageDay>> = emptyMap(),
    usageHistoryError: Boolean = false
) {
    val colors = dashboardColors()
    val context = LocalContext.current
    val snapshot = (usageState as? UsageQueryState.Available)?.snapshot
    var expandedPackage by rememberSaveable { mutableStateOf<String?>(null) }
    var period by rememberSaveable { mutableStateOf(UsagePeriod.WEEK) }
    val records = (subscriptions as? SavedSubscriptions.Loaded)?.records.orEmpty()
    val linked = remember(records) { records.mapNotNull { it.appPackageName?.takeIf(String::isNotBlank) }.distinct() }
    val observedCounts = remember(snapshot, linked, historyByPackage, period) {
        if (snapshot == null) emptyMap() else linked.associateWith { packageName ->
            observedUsagePeriod(snapshot, packageName, historyByPackage[packageName].orEmpty(), period).observedDays
        }
    }
    val linksToCheck = remember(context, snapshot, linked) {
        if (snapshot == null) emptySet() else linked.filterTo(mutableSetOf()) { packageName ->
            try {
                context.packageManager.getApplicationInfo(packageName, 0)
                false
            } catch (_: PackageManager.NameNotFoundException) {
                true
            } catch (_: SecurityException) {
                false
            }
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { DashboardPageHeader("사용 분석") }
        item {
            DashboardCard {
                Text("연결 앱 사용 기록", style = MaterialTheme.typography.titleLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (option in UsagePeriod.entries) {
                        FilterChip(
                            selected = period == option,
                            onClick = { period = option },
                            label = { Text("${option.days}일") }
                        )
                    }
                }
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
                        val start = period.startDate(window.dates.last()).atStartOfDay(window.zone).toInstant()
                        Text(window.formatRange(start.toEpochMilli()), color = colors.muted)
                        Text(
                            "오늘은 조회 시점까지 집계합니다. Android 기록 보관 기간이나 누락으로 일부 날짜의 기록이 없을 수 있습니다.",
                            color = colors.muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (period == UsagePeriod.MONTH) {
                            Text(
                                if (usageHistoryError) "저장한 기록을 읽지 못해 지금 조회한 기록을 표시해요."
                                else "앱을 열거나 새로고침할 때 확인된 날짜별 기록을 기기에 쌓아요.",
                                color = if (usageHistoryError) colors.urgent else colors.muted,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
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
                if (records.isNotEmpty()) {
                    item {
                        UsageDaysChart(records, period, usageState, observedCounts, linksToCheck)
                    }
                }
                if (linked.isEmpty()) {
                    item {
                        DashboardCard(containerColor = colors.tile) {
                            Text("내 구독에서 사용량을 확인할 앱을 연결해 주세요.", color = colors.muted)
                        }
                    }
                }
                items(linked, key = { "linked:$it" }) { packageName ->
                    val name = CatalogService.forPackage(packageName)?.app?.displayName ?: packageName
                    val expanded = expandedPackage == packageName
                    UsageCard(
                        title = name,
                        colors = colors,
                        expanded = expanded,
                        collapsedStatus = usageStatus(packageName, usageState, observedCounts, linksToCheck),
                        onToggle = { expandedPackage = if (expanded) null else packageName }
                    ) { LinkedAppUsage(packageName, usageState, historyByPackage[packageName].orEmpty(), period) }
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

private fun usageStatus(
    packageName: String?,
    usageState: UsageQueryState,
    observedCounts: Map<String, Int>,
    linksToCheck: Set<String>
): String? {
    if (packageName.isNullOrBlank()) return "앱 미연결"
    return when (usageState) {
        UsageQueryState.Loading -> "조회 중"
        UsageQueryState.AccessDenied -> "권한 없음"
        is UsageQueryState.Failed -> "조회 실패"
        is UsageQueryState.Available -> when {
            observedCounts.getOrDefault(packageName, 0) > 0 -> null
            packageName in linksToCheck -> "연결 앱 확인"
            else -> "기록 없음"
        }
    }
}

@Composable
private fun UsageDaysChart(
    records: List<Subscription>,
    period: UsagePeriod,
    usageState: UsageQueryState,
    observedCounts: Map<String, Int>,
    linksToCheck: Set<String>
) {
    val colors = dashboardColors()
    DashboardCard {
        Text("구독별 이용일 수", style = MaterialTheme.typography.titleMedium)
        Text("최근 ${period.days}일 · 연결 앱 전면 사용이 관측된 날짜", color = colors.muted, style = MaterialTheme.typography.bodySmall)
        for (record in records) {
            val status = usageStatus(record.appPackageName, usageState, observedCounts, linksToCheck)
            val days = observedCounts[record.appPackageName] ?: 0
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(record.serviceName, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                if (status != null) {
                    Text(status, color = colors.muted, style = MaterialTheme.typography.bodySmall)
                } else {
                    Canvas(Modifier.width(84.dp).height(8.dp)) {
                        val step = size.width / period.days
                        val gap = minOf(1.5.dp.toPx(), step / 3)
                        for (index in 0 until period.days) {
                            drawRoundRect(
                                color = if (index < days) colors.accent else colors.tile,
                                topLeft = Offset(index * step, 0f),
                                size = Size(step - gap, size.height),
                                cornerRadius = CornerRadius(gap)
                            )
                        }
                    }
                    Text("${days}일", color = colors.text, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun UsageCard(
    title: String,
    colors: DashboardColors,
    expanded: Boolean = true,
    collapsedStatus: String? = null,
    onToggle: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    DashboardCard {
        Row(
            modifier = if (onToggle == null) Modifier else Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(
                    role = Role.Button,
                    onClickLabel = if (expanded) "사용 기록 접기" else "사용 기록 펼치기",
                    onClick = onToggle
                )
                .semantics { stateDescription = if (expanded) "펼쳐짐" else "접힘" },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IconBadge(DashboardGlyph.CHART, colors, 36)
            Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (!expanded && collapsedStatus != null) {
                Text(collapsedStatus, color = colors.muted, style = MaterialTheme.typography.bodySmall)
            }
            if (onToggle != null) {
                Box(Modifier.rotate(if (expanded) -90f else 90f)) {
                    DashboardIcon(DashboardGlyph.ARROW, colors.accent)
                }
            }
        }
        if (expanded) content()
    }
}
