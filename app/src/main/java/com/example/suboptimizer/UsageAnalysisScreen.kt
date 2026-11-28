package com.example.suboptimizer

import android.content.pm.PackageManager
import android.content.res.Resources
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    val deviceUsageRows = rememberDeviceUsageRows(snapshot, period, historyByPackage)
    val records = (subscriptions as? SavedSubscriptions.Loaded)?.records.orEmpty()
    val linked = remember(records) { records.mapNotNull { it.appPackageName?.takeIf(String::isNotBlank) }.distinct() }
    var linkedAppNames by remember(context, linked, snapshot) { mutableStateOf(emptyMap<String, String>()) }
    LaunchedEffect(context, linked, snapshot) {
        linkedAppNames = withContext(Dispatchers.IO) {
            linked.associateWith { packageName ->
                try {
                    linkedAppDisplayName(context, packageName)
                } catch (_: SecurityException) {
                    packageName
                }
            }
        }
    }
    val usageSummaries = remember(snapshot, linked, historyByPackage, period) {
        if (snapshot == null) emptyMap() else linked.associateWith { packageName ->
            observedUsagePeriod(snapshot, packageName, historyByPackage[packageName].orEmpty(), period)
        }
    }
    val observedCounts = remember(usageSummaries) { usageSummaries.mapValues { it.value.observedDays } }
    val spendingShares = remember(records) { subscriptionSpendingShares(records).map { it.first.serviceName to it.second } }
    val videoShares = remember(usageSummaries) {
        val observedVideo = usageSummaries.mapNotNull { (packageName, summary) ->
            val service = CatalogService.forPackage(packageName)
            val name = when (service) {
                CatalogService.YOUTUBE_PREMIUM, CatalogService.NETFLIX, CatalogService.TVING -> service.app?.displayName
                else -> null
            } ?: return@mapNotNull null
            summary.totalMillis?.takeIf { it > 0L }?.let { name to it }
        }
        val total = observedVideo.sumOf { it.second.toDouble() }
        observedVideo.sortedByDescending { it.second }.map { (name, millis) -> name to millis / total }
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
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DashboardPageHeader("사용 분석")
                Text("이 기기의 앱 사용 기록과 구독 비용을 살펴보세요.", color = colors.muted)
            }
        }
        item {
            DashboardTabs(UsagePeriod.entries.map { it to "최근 ${it.days}일" }, selected = period) { period = it }
        }
        item {
            DashboardCard {
                Text("연결 앱 사용 기록", style = MaterialTheme.typography.titleLarge)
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
                if (spendingShares.isNotEmpty()) {
                    item {
                        UsageDistributionCard("월간 구독 지출 비중", "월 환산", spendingShares)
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
                    val name = linkedAppNames[packageName]
                        ?: CatalogService.forPackage(packageName)?.app?.displayName
                        ?: packageName
                    val expanded = expandedPackage == packageName
                    UsageCard(
                        title = name,
                        colors = colors,
                        expanded = expanded,
                        collapsedStatus = usageStatus(packageName, usageState, observedCounts, linksToCheck),
                        onToggle = { expandedPackage = if (expanded) null else packageName }
                    ) { LinkedAppUsage(packageName, usageState, historyByPackage[packageName].orEmpty(), period) }
                }
                if (videoShares.isNotEmpty()) {
                    item {
                        UsageDistributionCard(
                            title = "동영상 앱 사용 비중",
                            ringLabel = "${period.days}일",
                            shares = videoShares,
                            subtitle = "연결한 동영상 앱의 관측된 전면 사용 시간 기준"
                        )
                    }
                }
            }
        }

        item {
            DeviceUsageCard(usageState, period, deviceUsageRows)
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

internal data class ObservedDeviceAppUsage(
    val app: CatalogApp,
    val totalMillis: Long,
    val observedDays: Int
)

internal fun rankedDeviceUsage(
    launchableApps: List<CatalogApp>,
    snapshot: UsageSnapshot,
    historyByPackage: Map<String, List<ObservedUsageDay>>,
    period: UsagePeriod
): List<ObservedDeviceAppUsage> = launchableApps.mapNotNull { app ->
    val pkg = app.packageName
    val summary = observedUsagePeriod(snapshot, pkg, historyByPackage[pkg].orEmpty(), period)
    val total = summary.totalMillis?.takeIf { it > 0L } ?: return@mapNotNull null
    ObservedDeviceAppUsage(app, total, summary.observedDays)
}.sortedByDescending { it.totalMillis }.take(15)

private data class DeviceUsageRow(val observed: ObservedDeviceAppUsage, val icon: ImageBitmap?)

@Composable
private fun rememberDeviceUsageRows(
    snapshot: UsageSnapshot?,
    period: UsagePeriod,
    historyByPackage: Map<String, List<ObservedUsageDay>>
): Result<List<DeviceUsageRow>>? {
    val context = LocalContext.current.applicationContext
    var rows by remember(context, snapshot, historyByPackage, period) {
        mutableStateOf<Result<List<DeviceUsageRow>>?>(null)
    }
    LaunchedEffect(context, snapshot, historyByPackage, period) {
        if (snapshot != null) {
            rows = withContext(Dispatchers.IO) {
                runCatching {
                    val apps = findLaunchableApps(context)
                    rankedDeviceUsage(apps, snapshot, historyByPackage, period).map { usage ->
                        val icon = try {
                            context.packageManager.getApplicationIcon(usage.app.packageName)
                                .toBitmap(96, 96).asImageBitmap()
                        } catch (_: PackageManager.NameNotFoundException) {
                            null
                        } catch (_: Resources.NotFoundException) {
                            null
                        } catch (_: SecurityException) {
                            null
                        }
                        DeviceUsageRow(usage, icon)
                    }
                }
            }
        }
    }
    return rows
}

@Composable
private fun DeviceUsageCard(
    usageState: UsageQueryState,
    period: UsagePeriod,
    rows: Result<List<DeviceUsageRow>>?
) {
    val colors = dashboardColors()
    DashboardCard {
        Text("이 기기의 실제 앱 사용 기록", style = MaterialTheme.typography.titleLarge)
        Text(
            "최근 ${period.days}일 · Android 전면 사용 시간",
            color = colors.muted,
            style = MaterialTheme.typography.bodySmall
        )
        when (usageState) {
            UsageQueryState.Loading -> Text("사용 기록을 조회하고 있어요.", color = colors.muted)
            UsageQueryState.AccessDenied -> Text("위에서 사용 기록 접근 권한을 허용해 주세요.", color = colors.muted)
            is UsageQueryState.Failed -> Text("사용 기록을 불러오지 못했어요. 위에서 새로고침해 주세요.", color = colors.urgent)
            is UsageQueryState.Available -> {
                val apps = rows?.getOrNull()
                when {
                    rows == null -> Text("사용 기록을 조회하고 있어요.", color = colors.muted)
                    apps == null -> Text("앱 목록을 불러오지 못했어요. 위에서 새로고침해 주세요.", color = colors.urgent)
                    apps.isEmpty() -> Text("최근 ${period.days}일 동안 표시할 앱 사용 기록이 없어요.", color = colors.muted)
                    else -> apps.forEach { row ->
                        val usage = row.observed
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (row.icon != null) {
                                Image(row.icon, contentDescription = null, modifier = Modifier.size(36.dp))
                            } else {
                                IconBadge(DashboardGlyph.CHART, colors, 36)
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    usage.app.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text("${usage.observedDays}일 이용 기록", color = colors.muted, style = MaterialTheme.typography.bodySmall)
                            }
                            Text(
                                if (usage.totalMillis < 1_000L) "1초 미만" else formatUsageDuration(usage.totalMillis),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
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
    val surface = MaterialTheme.colorScheme.inverseSurface
    val foreground = MaterialTheme.colorScheme.inverseOnSurface
    val muted = foreground.copy(alpha = 0.78f)
    DashboardCard(containerColor = surface) {
        Text("구독별 이용일 수", color = foreground, style = MaterialTheme.typography.titleMedium)
        Text("최근 ${period.days}일 · 연결 앱 전면 사용이 관측된 날짜", color = muted, style = MaterialTheme.typography.bodySmall)
        for (record in records) {
            val status = usageStatus(record.appPackageName, usageState, observedCounts, linksToCheck)
            val days = observedCounts[record.appPackageName] ?: 0
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(record.serviceName, Modifier.weight(1f), color = foreground, style = MaterialTheme.typography.bodyMedium)
                if (status != null) {
                    Text(status, color = muted, style = MaterialTheme.typography.bodySmall)
                } else {
                    Canvas(Modifier.width(84.dp).height(8.dp)) {
                        val step = size.width / period.days
                        val gap = minOf(1.5.dp.toPx(), step / 3)
                        for (index in 0 until period.days) {
                            drawRoundRect(
                                color = if (index < days) foreground else foreground.copy(alpha = 0.22f),
                                topLeft = Offset(index * step, 0f),
                                size = Size(step - gap, size.height),
                                cornerRadius = CornerRadius(gap)
                            )
                        }
                    }
                    Text("${days}일", color = foreground, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun UsageDistributionCard(
    title: String,
    ringLabel: String,
    shares: List<Pair<String, Double>>,
    subtitle: String? = null
) {
    val colors = dashboardColors()
    val palette = listOf(colors.accent, Color(0xFF16897D), Color(0xFFC47D26), Color(0xFF906AC4), Color(0xFF69849E))
    val shownShares = if (shares.size > palette.size) {
        val other = shares.drop(palette.size - 1)
        shares.take(palette.size - 1) + ("그 외 ${other.size}개" to other.sumOf { it.second })
    } else shares
    val percent = remember { NumberFormat.getPercentInstance(Locale.KOREA).apply { maximumFractionDigits = 1 } }
    DashboardCard {
        Text(title, style = MaterialTheme.typography.titleMedium)
        subtitle?.let { Text(it, color = colors.muted, style = MaterialTheme.typography.bodySmall) }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val ringWidth = 12.dp.toPx()
                    val inset = ringWidth / 2
                    val ringSize = Size(size.width - ringWidth, size.height - ringWidth)
                    var start = -90f
                    shownShares.forEachIndexed { index, (_, share) ->
                        val degrees = (share * 360).toFloat()
                        drawArc(
                            color = palette[index],
                            startAngle = start,
                            sweepAngle = degrees,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = ringSize,
                            style = Stroke(ringWidth)
                        )
                        start += degrees
                    }
                }
                Text(ringLabel, color = colors.muted, style = MaterialTheme.typography.labelMedium)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                shownShares.forEachIndexed { index, (name, share) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(palette[index], CircleShape))
                        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Text(percent.format(share), style = MaterialTheme.typography.labelMedium)
                    }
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
            Text(
                title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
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
