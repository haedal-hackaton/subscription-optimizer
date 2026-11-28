package com.example.suboptimizer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

@Composable
internal fun PaymentCalendarScreen(
    subscriptions: SavedSubscriptions,
    today: LocalDate,
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    onOpenSubscription: (String) -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit
) {
    val colors = dashboardColors()
    val money = remember { NumberFormat.getIntegerInstance(Locale.KOREA) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { DashboardPageHeader("결제 달력", onBack = onBack) }
        when (subscriptions) {
            SavedSubscriptions.Loading -> item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            is SavedSubscriptions.Failed -> item {
                DashboardCard {
                    Text(subscriptions.message, color = colors.urgent)
                    TextButton(onClick = onRetry) { Text("다시 불러오기") }
                }
            }
            is SavedSubscriptions.Loaded -> paymentCalendarItems(
                subscriptions.records, today, selectedDate, money, onSelectDate, onOpenSubscription,
                showMonthlyTotal = true
            )
        }
    }
}

internal fun LazyListScope.paymentCalendarItems(
    records: List<Subscription>,
    today: LocalDate,
    selectedDate: LocalDate,
    money: NumberFormat,
    onSelectDate: (LocalDate) -> Unit,
    onOpenSubscription: (String) -> Unit,
    showMonthlyTotal: Boolean = false
) {
    val month = YearMonth.from(selectedDate)
    val days = registeredPaymentDays(records, month)
    val selected = days[selectedDate]
    val itemSpacing = if (showMonthlyTotal) 0.dp else 10.dp
    if (showMonthlyTotal) {
        item(key = "payment-calendar-month-total") {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = Color(0xFF192A48),
                contentColor = Color.White
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${month.monthValue}월 등록 결제액")
                    Text(
                        "${money.format(days.values.sumOf { it.totalWon })}원",
                        style = MaterialTheme.typography.headlineLarge
                    )
                    Text(
                        "등록한 날짜와 1회 결제액 기준 · ${days.values.sumOf { it.subscriptions.size }}건",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFD8E4FF)
                    )
                }
            }
        }
    }
    item(key = "payment-calendar-grid") {
        CalendarGrid(
            month, selectedDate, today, days, money, onSelectDate,
            modifier = Modifier.padding(bottom = itemSpacing)
        )
    }
    item(key = "payment-calendar-selected-date") {
        val colors = dashboardColors()
        Column(Modifier.padding(bottom = itemSpacing), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "${selectedDate.monthValue}월 ${selectedDate.dayOfMonth}일 결제 일정",
                style = MaterialTheme.typography.titleMedium
            )
            if (selected == null) {
                DashboardCard { Text("등록된 결제 일정이 없어요.", color = colors.muted) }
            } else {
                Text("이날 등록 결제액 · ${money.format(selected.totalWon)}원", color = colors.muted)
            }
        }
    }
    items(selected?.subscriptions.orEmpty(), key = { "payment-calendar-charge:${it.id}" }) { subscription ->
        val colors = dashboardColors()
        Surface(
            onClick = { onOpenSubscription(subscription.id) },
            color = colors.surface,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth().padding(bottom = itemSpacing)
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CatalogServiceBadge(CatalogService.fromId(subscription.catalogServiceId), Modifier.size(36.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(subscription.serviceName, style = MaterialTheme.typography.titleMedium)
                    val cycle = if (subscription.billingCycle == BillingCycle.MONTHLY) "월간" else "연간"
                    val status = when {
                        selectedDate.isBefore(today) -> "예정일 지남 · 결제 미확인"
                        selectedDate == today -> "오늘 결제 예정"
                        else -> "결제 예정"
                    }
                    Text("$cycle · $status", color = colors.muted, style = MaterialTheme.typography.bodySmall)
                }
                Text("${money.format(subscription.amountWon)}원", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun CalendarGrid(
    month: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    days: Map<LocalDate, ScheduledPaymentDay>,
    money: NumberFormat,
    onSelectDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = dashboardColors()
    val offset = month.atDay(1).dayOfWeek.value % 7
    val slots = (offset + month.lengthOfMonth() + 6) / 7 * 7
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surface
    ) {
        Column(
            Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onSelectDate(month.minusMonths(1).atDay(1)) }) {
                        DashboardIcon(DashboardGlyph.BACK, colors.accent, "이전 달")
                    }
                    Text(
                        "${month.year}년 ${month.monthValue}월",
                        modifier = Modifier.weight(1f, fill = false),
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(onClick = { onSelectDate(month.plusMonths(1).atDay(1)) }) {
                        DashboardIcon(DashboardGlyph.ARROW, colors.accent, "다음 달")
                    }
                }
                TextButton(
                    onClick = { onSelectDate(today) },
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.textButtonColors(containerColor = colors.tile, contentColor = colors.accent)
                ) { Text("오늘") }
            }
            Row(Modifier.fillMaxWidth()) {
                for (day in "일월화수목금토") {
                    Text(
                        day.toString(), Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium, color = colors.muted
                    )
                }
            }
            for (weekStart in 0 until slots step 7) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (slot in weekStart until weekStart + 7) {
                        val day = slot - offset + 1
                        if (day !in 1..month.lengthOfMonth()) {
                            Box(Modifier.weight(1f))
                            continue
                        }
                        val date = month.atDay(day)
                        CalendarDay(
                            date, days[date]?.let { money.format(it.totalWon) }, date == selectedDate, date == today,
                            Modifier.weight(1f), colors, onSelectDate
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDay(
    date: LocalDate,
    amount: String?,
    selected: Boolean,
    isToday: Boolean,
    modifier: Modifier,
    colors: DashboardColors,
    onSelectDate: (LocalDate) -> Unit
) {
    val shape = MaterialTheme.shapes.small
    val description = date.toString() + if (amount == null) "" else " · 등록 결제액 " + amount + "원"
    Surface(
        modifier = modifier.heightIn(min = 48.dp).clip(shape).selectable(
            selected = selected,
            role = Role.Button,
            onClick = { onSelectDate(date) }
        ).semantics { contentDescription = description },
        color = if (selected) Color(0xFF3758CD) else Color.Transparent,
        shape = shape,
        border = if (isToday) BorderStroke(2.dp, Color(0xFF6884ED)) else null
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp).clearAndSetSemantics {},
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                date.dayOfMonth.toString(),
                fontWeight = FontWeight.Bold,
                color = if (selected) Color.White else colors.text,
                style = MaterialTheme.typography.bodyMedium
            )
            if (amount != null) {
                BasicText(
                    amount,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (selected) Color(0xFFE1EDFF) else colors.accent,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center
                    ),
                    autoSize = TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = 10.sp, stepSize = 1.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
