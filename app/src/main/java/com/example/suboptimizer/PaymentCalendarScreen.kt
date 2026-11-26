package com.example.suboptimizer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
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
    val month = YearMonth.from(selectedDate)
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
            is SavedSubscriptions.Loaded -> {
                val days = registeredPaymentDays(subscriptions.records, month)
                val selected = days[selectedDate]
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = Color(0xFF192A48),
                        contentColor = Color.White
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(month.monthValue.toString() + "월 등록 결제액")
                            Text(money.format(days.values.sumOf { it.totalWon }) + "원", style = MaterialTheme.typography.headlineLarge)
                            Text(
                                "등록한 날짜와 1회 결제액 기준 · " + days.values.sumOf { it.subscriptions.size } + "건",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFD8E4FF)
                            )
                        }
                    }
                }
                item {
                    CalendarGrid(month, selectedDate, today, days, money, onSelectDate)
                }
                item {
                    Text(
                        selectedDate.monthValue.toString() + "월 " + selectedDate.dayOfMonth + "일 결제 일정",
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                if (selected == null) {
                    item { DashboardCard { Text("등록된 결제 일정이 없어요.", color = colors.muted) } }
                } else {
                    item {
                        DashboardCard {
                            Text("이날 등록 결제액 · " + money.format(selected.totalWon) + "원", color = colors.muted)
                        }
                    }
                    items(selected.subscriptions.size, key = { selected.subscriptions[it].id }) { index ->
                        val subscription = selected.subscriptions[index]
                        Surface(
                            onClick = { onOpenSubscription(subscription.id) },
                            color = colors.surface,
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconBadge(DashboardGlyph.CARD, colors, 36)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(subscription.serviceName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        when {
                                            selectedDate.isBefore(today) -> "예정일 지남 · 결제 미확인"
                                            selectedDate == today -> "오늘 결제 예정"
                                            else -> "결제 예정"
                                        },
                                        color = colors.muted,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                Text(money.format(subscription.amountWon) + "원", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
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
    onSelectDate: (LocalDate) -> Unit
) {
    val colors = dashboardColors()
    val offset = month.atDay(1).dayOfWeek.value % 7
    val slots = (offset + month.lengthOfMonth() + 6) / 7 * 7
    DashboardCard {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = { onSelectDate(month.minusMonths(1).atDay(1)) }) {
                DashboardIcon(DashboardGlyph.BACK, colors.accent, "이전 달")
            }
            Text(
                month.year.toString() + "년 " + month.monthValue + "월",
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium
            )
            IconButton(onClick = { onSelectDate(month.plusMonths(1).atDay(1)) }) {
                DashboardIcon(DashboardGlyph.ARROW, colors.accent, "다음 달")
            }
            TextButton(onClick = { onSelectDate(today) }) { Text("오늘") }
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
        color = if (selected) colors.badge else Color.Transparent,
        shape = shape
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 4.dp).clearAndSetSemantics {},
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                date.dayOfMonth.toString(),
                fontWeight = if (isToday || selected) FontWeight.Bold else FontWeight.Normal,
                color = if (isToday) colors.accent else colors.text,
                style = MaterialTheme.typography.bodyMedium
            )
            if (amount != null) {
                BasicText(
                    amount,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else colors.accent,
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
