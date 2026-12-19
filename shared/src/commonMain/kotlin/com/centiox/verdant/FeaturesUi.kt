package com.centiox.verdant

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.datetime.*

// =============================================================================================
// Forecast (15)
// =============================================================================================

@Composable
fun ForecastCard(data: BudgetData, modifier: Modifier = Modifier, onOpenBills: () -> Unit = {}) {
    val f = remember(data) { data.forecast() }
    val end = f.endBalance
    val color = when {
        end < 0 -> ExpenseRed
        end < f.dailyPace * 7 -> Orange
        else -> IncomeGreen
    }
    SurfaceCard(modifier.testTag("forecast-card"), onClick = onOpenBills) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Month-end forecast", fontSize = 13.sp, color = Muted)
                AnimatedAmount(end, data.currency, fontSize = 26.sp, color = color, tag = "forecast-end")
            }
            Pill(if (end < 0) "Short" else if (color == Orange) "Tight" else "On track", color)
        }
        Spacer(Modifier.height(12.dp))
        ForecastBar(f)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MiniStat("Now", displayMoney(f.balanceNow, data.currency), Modifier.weight(1f))
            MiniStat("Bills due", "−" + displayMoney(f.scheduledOut, data.currency), Modifier.weight(1f))
            MiniStat("Everyday", "−" + displayMoney(f.expectedSpending, data.currency), Modifier.weight(1f))
        }
        if (f.scheduledIn > 0) {
            Spacer(Modifier.height(8.dp))
            Text("Includes ${displayMoney(f.scheduledIn, data.currency)} expected income", fontSize = 12.sp, color = Muted)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (f.daysLeft == 0) "Last day of the month."
            else "Based on bills due and your usual ${displayMoney(f.dailyPace, data.currency)}/day over the next ${f.daysLeft} days.",
            fontSize = 12.sp,
            color = Subtle,
            lineHeight = 17.sp,
        )
    }
}

/** Stacked bar: where the current balance goes by month end. */
@Composable
private fun ForecastBar(f: Forecast) {
    val total = (f.balanceNow + f.scheduledIn).coerceAtLeast(1)
    val bills = (f.scheduledOut.toFloat() / total).coerceIn(0f, 1f)
    val everyday = (f.expectedSpending.toFloat() / total).coerceIn(0f, 1f - bills)
    val reduced = LocalReducedMotion.current
    val grow = remember { Animatable(0f) }
    LaunchedEffect(f) { grow.animateTo(1f, tween(if (reduced) 0 else 900, easing = Emphasized)) }
    val red = ExpenseRed
    val orange = Orange
    val green = IncomeGreen
    val track = Track
    Canvas(Modifier.fillMaxWidth().height(10.dp)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        val w = size.width * grow.value
        drawRoundRect(red, Offset.Zero, Size(w * bills, size.height), r)
        drawRoundRect(orange, Offset(w * bills, 0f), Size(w * everyday, size.height), r)
        val left = (1f - bills - everyday).coerceAtLeast(0f)
        drawRoundRect(green, Offset(w * (bills + everyday), 0f), Size(w * left, size.height), r)
    }
}

@Composable
fun MiniStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, fontSize = 11.sp, color = Muted, maxLines = 1)
        AmountText(value, Modifier.fillMaxWidth(), fontSize = 13.sp, minFontSize = 8.sp)
    }
}

/** Amount that counts smoothly to new values. */
@Composable
fun AnimatedAmount(value: Long, currency: String, fontSize: TextUnit, color: Color = TextPrimary, tag: String? = null) {
    val reduced = LocalReducedMotion.current
    val animated = remember { Animatable(value.toFloat()) }
    LaunchedEffect(value) { animated.animateTo(value.toFloat(), if (reduced) snap() else tween(700, easing = Emphasized)) }
    AmountText(
        displayMoney(animated.value.roundToLong(), currency),
        Modifier.fillMaxWidth().then(if (tag != null) Modifier.testTag(tag) else Modifier),
        fontSize = fontSize,
        color = color,
    )
}

private fun Float.roundToLong(): Long = kotlin.math.round(this.toDouble()).toLong()

// =============================================================================================
// Spending calendar (18)
// =============================================================================================

@Composable
fun SpendingCalendar(data: BudgetData, month: String, onEdit: (Entry) -> Unit) {
    val values = remember(data, month) { dailyValues(data.index.month(month), month) }
    val max = values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    var selected by rememberSaveable(month) {
        mutableStateOf(if (month == currentMonth()) today().day else values.indexOfFirst { it == max }.coerceAtLeast(0) + 1)
    }
    val first = LocalDate.parse("$month-01")
    val offset = first.dayOfWeek.ordinal
    val accent = Lime
    SurfaceCard(Modifier.testTag("spending-calendar")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Spending calendar", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("Tap a day", fontSize = 12.sp, color = Subtle)
        }
        Spacer(Modifier.height(12.dp))
        Row {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, Modifier.weight(1f), fontSize = 11.sp, color = Subtle, textAlign = TextAlign.Center)
            }
        }
        Spacer(Modifier.height(6.dp))
        (0 until (offset + values.size + 6) / 7).forEach { week ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (0..6).forEach { weekday ->
                    val day = week * 7 + weekday - offset + 1
                    if (day !in 1..values.size) Spacer(Modifier.weight(1f).aspectRatio(1f))
                    else {
                        val v = values[day - 1]
                        val heat = if (v == 0L) 0f else .18f + .82f * (v.toFloat() / max)
                        val isSelected = day == selected
                        val isFuture = month == currentMonth() && day > today().day
                        Box(
                            Modifier.weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (v == 0L) Track else accent.copy(alpha = heat))
                                .then(if (isSelected) Modifier.border(2.dp, TextPrimary, RoundedCornerShape(9.dp)) else Modifier)
                                .clickable(role = Role.Button) { selected = day }
                                .semantics { contentDescription = "Day $day, ${money(v, data.currency)} spent" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                day.toString(),
                                fontSize = 11.sp,
                                color = if (isFuture) Subtle else if (heat > .6f) OnAccent else TextPrimary,
                                fontWeight = if (isSelected) FontWeight.SemiBold else null,
                            )
                        }
                    }
                }
            }
        }
        val date = "$month-${selected.toString().padStart(2, '0')}"
        val rows = remember(data, date) { if (validDate(date)) data.dayEntries(date) else emptyList() }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (validDate(date)) relativeDay(date) else "", Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            AmountText(
                displayMoney(values.getOrElse(selected - 1) { 0 }, data.currency) + " spent",
                Modifier.widthIn(max = 180.dp),
                fontSize = 13.sp,
                color = Muted,
                weight = FontWeight.Normal,
            )
        }
        AnimatedContent(rows, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) }, label = "Day entries") { list ->
            Column {
                if (list.isEmpty()) Text("Nothing recorded.", Modifier.padding(vertical = 10.dp), fontSize = 12.sp, color = Subtle)
                list.take(6).forEach { EntryRow(it, data.currency, onEdit) }
                if (list.size > 6) Text("+${list.size - 6} more", fontSize = 12.sp, color = Muted)
            }
        }
    }
}

// =============================================================================================
// Trends (17)
// =============================================================================================

@Composable
fun TrendsCard(data: BudgetData, end: String) {
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var span by rememberSaveable { mutableStateOf(6) }
    val points = remember(data, category, span, end) { data.trend(category, span, end) }
    val values = points.map { it.second }
    val average = if (values.isEmpty()) 0 else values.sum() / values.size
    val latest = values.lastOrNull() ?: 0
    val previous = values.getOrNull(values.size - 2) ?: 0
    val accent = if (category == null) Lime else categoryColor(category!!)
    SurfaceCard(Modifier.testTag("trends-card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Trends", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("${category ?: "All spending"} · ${span}-month average ${displayMoney(average, data.currency)}", fontSize = 12.sp, color = Muted, maxLines = 2)
            }
            SegmentedControl(listOf("6" to "6M", "12" to "12M"), span.toString(), { span = it.toInt() }, Modifier.width(112.dp))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(category == null, { category = null }, { Text("All", fontSize = 12.sp) })
            data.activeCategories().filter { c -> data.trend(c, 1, end).isNotEmpty() }.forEach { c ->
                FilterChip(category == c, { category = c }, { Text(c, fontSize = 12.sp) }, leadingIcon = { Icon(categoryIcon(c), null, Modifier.size(14.dp), categoryColor(c)) })
            }
        }
        Spacer(Modifier.height(16.dp))
        MonthBars(points, accent, data.currency)
        if (previous > 0) {
            Spacer(Modifier.height(10.dp))
            val change = ((latest - previous) * 100.0 / previous).roundToInt()
            Text(
                "${if (change >= 0) "Up" else "Down"} ${abs(change)}% on last month",
                fontSize = 12.sp,
                color = if (change > 0) ExpenseRed else IncomeGreen,
            )
        }
    }
}

@Composable
private fun MonthBars(points: List<Pair<String, Long>>, color: Color, currency: String) {
    val max = points.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L
    val reduced = LocalReducedMotion.current
    val grow = remember { Animatable(0f) }
    LaunchedEffect(points) {
        grow.snapTo(0f)
        grow.animateTo(1f, tween(if (reduced) 0 else 800, easing = Emphasized))
    }
    var picked by remember(points) { mutableStateOf(points.lastIndex) }
    Column {
        AmountText(
            points.getOrNull(picked)?.let { "${monthLabel(it.first)} · ${displayMoney(it.second, currency)}" } ?: "",
            Modifier.fillMaxWidth(),
            fontSize = 13.sp,
            color = TextPrimary,
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            points.forEachIndexed { i, (month, value) ->
                val fraction = (value.toFloat() / max * grow.value).coerceAtLeast(.02f)
                Column(Modifier.weight(1f).fillMaxHeight().clickable { picked = i }, verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.fillMaxWidth(.7f)
                            .fillMaxHeight(fraction * .82f)
                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 3.dp, bottomEnd = 3.dp))
                            .background(if (i == picked) color else color.copy(alpha = .38f))
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        LocalDate.parse("$month-01").month.name.take(3).lowercase().replaceFirstChar { it.uppercase() },
                        fontSize = 10.sp,
                        color = if (i == picked) TextPrimary else Subtle,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

// =============================================================================================
// Monthly report (14)
// =============================================================================================

@Composable
fun ReportPage(data: BudgetData, onCategory: (String) -> Unit) {
    var month by rememberSaveable { mutableStateOf(shiftMonth(currentMonth(), -1)) }
    val r = remember(data, month) { data.monthlyReport(month) }
    MonthBar(month, { month = it })
    SurfaceCard(Modifier.reveal(0).testTag("report-hero")) {
        Text("${monthLabel(month)} in review", fontSize = 13.sp, color = Muted)
        Spacer(Modifier.height(4.dp))
        AnimatedAmount(r.spent, data.currency, 30.sp)
        Text("spent across ${r.transactions} transactions", fontSize = 12.sp, color = Muted)
        if (r.previousSpent > 0) {
            Spacer(Modifier.height(8.dp))
            val change = ((r.spent - r.previousSpent) * 100.0 / r.previousSpent).roundToInt()
            Pill("${if (change > 0) "↑" else "↓"} ${abs(change)}% vs ${monthLabel(shiftMonth(month, -1)).substringBefore(' ')}", if (change > 0) ExpenseRed else IncomeGreen)
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Income", displayMoney(r.income, data.currency), Modifier.weight(1f), valueColor = IncomeGreen)
            StatTile("Net", displayMoney(r.net, data.currency), Modifier.weight(1f), valueColor = if (r.net < 0) ExpenseRed else TextPrimary)
        }
    }
    SurfaceCard(Modifier.reveal(1), color = Lime.copy(alpha = .09f)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.Sparkle, null, Modifier.size(18.dp), Lime)
            Text(r.tip, Modifier.weight(1f), fontSize = 14.sp, lineHeight = 20.sp)
        }
    }
    if (r.top.isNotEmpty())
        SurfaceCard(Modifier.reveal(2), padding = PaddingValues(vertical = 6.dp)) {
            Text("Top categories", Modifier.padding(16.dp, 10.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            r.top.forEachIndexed { i, (c, v) ->
                if (i > 0) RowDivider()
                Row(Modifier.fillMaxWidth().clickable { onCategory(c) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("${i + 1}", fontSize = 13.sp, color = Subtle, modifier = Modifier.width(14.dp))
                    CategoryMark(c, 36.dp)
                    Text(c, Modifier.weight(1f), fontSize = 14.sp)
                    AmountText(displayMoney(v, data.currency), Modifier.widthIn(max = 130.dp), fontSize = 14.sp)
                }
            }
        }
    Row(Modifier.reveal(3), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        r.rise?.let { c -> ChangeTile("Biggest rise", c, data.currency, ExpenseRed, Modifier.weight(1f)) }
        r.drop?.let { c -> ChangeTile("Biggest drop", c, data.currency, IncomeGreen, Modifier.weight(1f)) }
    }
    Row(Modifier.reveal(4), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile("Fees paid", displayMoney(r.fees, data.currency), Modifier.weight(1f), valueColor = if (r.fees > 0) Orange else TextPrimary)
        StatTile("Saved to goals", displayMoney(r.saved, data.currency), Modifier.weight(1f), valueColor = IncomeGreen)
    }
    if (r.withinBudget.isNotEmpty() || r.overBudget.isNotEmpty())
        SurfaceCard(Modifier.reveal(5)) {
            Text("Budgets", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(
                "${r.withinBudget.size} of ${r.withinBudget.size + r.overBudget.size} categories stayed within their limit.",
                fontSize = 13.sp,
                color = Muted,
            )
            if (r.overBudget.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Over: ${r.overBudget.joinToString()}", fontSize = 13.sp, color = ExpenseRed)
            }
        }
}

@Composable
private fun ChangeTile(label: String, c: CategoryChange, currency: String, color: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Card).border(1.dp, Hairline, RoundedCornerShape(18.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontSize = 12.sp, color = Muted)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CategoryMark(c.category, 28.dp)
            Text(c.category, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        AmountText((if (c.now >= c.before) "+" else "−") + displayMoney(abs(c.now - c.before), currency), Modifier.fillMaxWidth(), fontSize = 15.sp, color = color)
    }
}

@Composable
fun ReportTeaser(data: BudgetData, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val last = shiftMonth(currentMonth(), -1)
    val r = remember(data) { data.monthlyReport(last) }
    if (r.transactions == 0) return
    SurfaceCard(modifier.testTag("report-teaser"), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconBadge(Icons.Outlined.Sparkle, Lime, 44.dp, 22.dp)
            Column(Modifier.weight(1f)) {
                Text("Your ${monthLabel(last).substringBefore(' ')} report is ready", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("${displayMoney(r.spent, data.currency)} spent · ${displayMoney(r.fees, data.currency)} in fees", fontSize = 12.sp, color = Muted, maxLines = 1)
            }
            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), Subtle)
        }
    }
}

// =============================================================================================
// Bill suggestions (10)
// =============================================================================================

@Composable
fun BillSuggestions(data: BudgetData, update: suspend ((BudgetData) -> BudgetData) -> Unit, act: (suspend () -> Unit) -> Unit) {
    val suggestions = remember(data) { data.billSuggestions() }
    if (suggestions.isEmpty()) return
    GroupLabel("Looks like a bill")
    suggestions.forEach { s ->
        SurfaceCard(Modifier.testTag("bill-suggestion"), color = Lime.copy(alpha = .07f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                IconBadge(Icons.Outlined.Sparkle, Lime)
                Column(Modifier.weight(1f)) {
                    Text(s.payee, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("Paid in ${s.months} months · next around ${friendlyDate(s.nextDate)}", fontSize = 12.sp, color = Muted)
                }
                AmountText(displayMoney(s.amount, data.currency), Modifier.widthIn(max = 120.dp), fontSize = 15.sp)
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton("Add as bill", { act { update { it.acceptBill(s) } } }, Modifier.weight(1f), icon = Icons.Outlined.Add, tint = Lime)
                SecondaryButton("Not a bill", { act { update { it.dismissBill(s.payee) } } }, Modifier.weight(1f))
            }
        }
    }
}

// =============================================================================================
// Debts & loans (11)
// =============================================================================================

@Composable
fun DebtsPage(data: BudgetData, update: suspend ((BudgetData) -> BudgetData) -> Unit, act: (suspend () -> Unit) -> Unit) {
    var editing by remember { mutableStateOf<String?>(null) }
    var paying by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    val summary = data.debtSummary()
    SurfaceCard(Modifier.reveal(0)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Owed to you", displayMoney(summary.owedToMe, data.currency), Modifier.weight(1f), Icons.Outlined.SouthWest, IncomeGreen, IncomeGreen)
            StatTile("You owe", displayMoney(summary.iOwe, data.currency), Modifier.weight(1f), Icons.Outlined.NorthEast, ExpenseRed)
        }
        if (summary.overdue > 0) {
            Spacer(Modifier.height(10.dp))
            Text("${summary.overdue} overdue", fontSize = 12.sp, color = Orange)
        }
        Spacer(Modifier.height(14.dp))
        PrimaryButton("Add debt or loan", { adding = true }, icon = Icons.Outlined.Add)
    }
    Text(
        "Track money you've lent or borrowed — friends, chama, Sacco or bank loans. This doesn't change your account balances.",
        Modifier.padding(horizontal = 4.dp),
        fontSize = 12.sp,
        color = Muted,
        lineHeight = 17.sp,
    )
    val open = data.debts.filter { !it.settled }.sortedBy { it.dueDate ?: "9999" }
    val settled = data.debts.filter { it.settled }
    if (data.debts.isEmpty())
        SurfaceCard { EmptyState("No debts tracked", "Record a loan or money you lent to keep track of repayments.", Icons.Outlined.Bank) }
    open.forEachIndexed { i, d -> DebtCard(d, data, Modifier.reveal(i + 1), { paying = d.id }, { editing = d.id }) }
    if (settled.isNotEmpty()) {
        GroupLabel("Settled")
        settled.forEach { d -> DebtCard(d, data, Modifier, null, { editing = d.id }) }
    }
    if (adding || editing != null)
        DebtEditor(data, editing, { adding = false; editing = null }, update)
    paying?.let { id ->
        val debt = data.debts.firstOrNull { it.id == id }
        if (debt != null) DebtPaymentEditor(debt, data.currency, { paying = null }, update)
    }
}

@Composable
private fun DebtCard(d: Debt, data: BudgetData, modifier: Modifier, onPay: (() -> Unit)?, onEdit: () -> Unit) {
    val color = if (d.lent) IncomeGreen else ExpenseRed
    val overdue = !d.settled && d.dueDate != null && d.dueDate < today().toString()
    SurfaceCard(modifier.testTag("debt-${d.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Ring(d.paid.toFloat() / d.amount, if (d.settled) IncomeGreen else color, Modifier.size(52.dp), 6.dp) {
                Text("${(d.paid * 100 / d.amount).coerceAtMost(100)}%", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.weight(1f)) {
                Text(d.person, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    (if (d.lent) "Owes you" else "You owe") +
                        when {
                            d.settled -> " · settled"
                            d.dueDate == null -> ""
                            overdue -> " · overdue since ${friendlyDate(d.dueDate)}"
                            else -> " · ${dueLabel(d.dueDate).lowercase()}"
                        },
                    fontSize = 12.sp,
                    color = if (overdue) Orange else Muted,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                AmountText(displayMoney(d.remaining, data.currency), Modifier.widthIn(max = 130.dp), fontSize = 15.sp, color = if (d.settled) Muted else color)
                Text("of ${displayMoney(d.amount, data.currency)}", fontSize = 11.sp, color = Subtle)
            }
        }
        d.monthlyToClear()?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                if (it >= d.remaining) "Settle ${displayMoney(d.remaining, data.currency)} by ${friendlyDate(d.dueDate!!)}"
                else "${displayMoney(it, data.currency)}/month clears it on time",
                fontSize = 12.sp,
                color = Lime,
            )
        }
        if (d.note.isNotBlank()) Text(d.note, Modifier.padding(top = 4.dp), fontSize = 12.sp, color = Muted)
        Row(Modifier.padding(top = 6.dp)) {
            if (onPay != null) TextButton(onPay) { Text(if (d.lent) "Record repayment" else "Record payment") }
            TextButton(onEdit) { Text("Edit") }
        }
    }
}

@Composable
private fun DebtEditor(data: BudgetData, id: String?, dismiss: () -> Unit, update: suspend ((BudgetData) -> BudgetData) -> Unit) {
    val old = data.debts.firstOrNull { it.id == id }
    var person by rememberSaveable { mutableStateOf(old?.person.orEmpty()) }
    var lent by rememberSaveable { mutableStateOf(old?.lent ?: false) }
    var amount by rememberSaveable { mutableStateOf(old?.amount?.let(::amountInput).orEmpty()) }
    var date by rememberSaveable { mutableStateOf(old?.date ?: today().toString()) }
    var due by rememberSaveable { mutableStateOf(old?.dueDate.orEmpty()) }
    var note by rememberSaveable { mutableStateOf(old?.note.orEmpty()) }
    var delete by remember { mutableStateOf(false) }
    Editor(if (old == null) "New debt or loan" else "Edit debt", dismiss, {
        update { d ->
            if (delete && old != null) d.copy(debts = d.debts.filterNot { it.id == old.id })
            else {
                require(person.isNotBlank()) { "Add a name." }
                require(validDate(date)) { "Choose a valid date." }
                require(due.isBlank() || validDate(due)) { "Choose a valid due date." }
                val debt = Debt(old?.id ?: newId(), person.trim(), lent, parseAmount(amount), date, due.ifBlank { null }, note.trim(), old?.payments.orEmpty())
                d.copy(debts = if (old == null) d.debts + debt else d.debts.map { if (it.id == old.id) debt else it })
            }
        }
    }) {
        SegmentedControl(listOf("borrowed" to "I borrowed", "lent" to "I lent"), if (lent) "lent" else "borrowed", { lent = it == "lent" }, colorFor = { if (it == "lent") IncomeGreen else ExpenseRed })
        Field(if (lent) "Who owes you?" else "Who do you owe?", person, { person = it.take(60) }, "debt-person")
        Field("Amount", amount, { amount = it.take(32) }, "debt-amount")
        DateField("Date", date, { date = it })
        DateField("Due date · optional", due, { due = it })
        Field("Note · optional", note, { note = it.take(500) })
        if (old != null) ToggleRow("Delete this record", "Removes it and its payment history.", delete, { delete = it })
    }
}

@Composable
private fun DebtPaymentEditor(d: Debt, currency: String, dismiss: () -> Unit, update: suspend ((BudgetData) -> BudgetData) -> Unit) {
    var amount by rememberSaveable { mutableStateOf(amountInput(d.remaining)) }
    var date by rememberSaveable { mutableStateOf(today().toString()) }
    Editor(if (d.lent) "Repayment from ${d.person}" else "Payment to ${d.person}", dismiss, {
        val value = parseAmount(amount)
        require(value <= d.remaining) { "That's more than the ${money(d.remaining, currency)} remaining." }
        update { data -> data.copy(debts = data.debts.map { if (it.id == d.id) it.copy(payments = it.payments + Contribution(amount = value, date = date)) else it }) }
    }, saveLabel = "Record") {
        Text("${money(d.remaining, currency)} remaining", fontSize = 13.sp, color = Muted)
        Field("Amount", amount, { amount = it.take(32) }, "debt-payment")
        DateField("Date", date, { date = it })
    }
}

// =============================================================================================
// Calculators (30)
// =============================================================================================

@Composable
fun CalculatorsPage(data: BudgetData, onRecord: (Entry) -> Unit) {
    LoanCalculator(data.currency)
    AffordCalculator(data)
    SplitCalculator(data, onRecord)
}

@Composable
private fun CalcCard(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tag: String, content: @Composable ColumnScope.() -> Unit) {
    SurfaceCard(Modifier.testTag(tag)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconBadge(icon, Lime, 36.dp, 18.dp)
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun ResultBox(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Lime.copy(alpha = .1f)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
}

@Composable
private fun LoanCalculator(currency: String) {
    var amount by rememberSaveable { mutableStateOf("") }
    var rate by rememberSaveable { mutableStateOf("14") }
    var months by rememberSaveable { mutableStateOf("12") }
    var reducing by rememberSaveable { mutableStateOf(true) }
    val result = runCatching { loanPayment(parseAmount(amount), rate.replace(',', '.').toDouble(), months.toInt(), reducing) }.getOrNull()
    CalcCard("Loan calculator", Icons.Outlined.Bank, "calc-loan") {
        Field("Loan amount", amount, { amount = it.take(20) }, "loan-amount")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { Field("Rate % a year", rate, { rate = it.take(6) }, "loan-rate") }
            Box(Modifier.weight(1f)) { Field("Months", months, { months = it.take(3) }, "loan-months") }
        }
        SegmentedControl(listOf("reducing" to "Reducing balance", "flat" to "Flat rate"), if (reducing) "reducing" else "flat", { reducing = it == "reducing" })
        AnimatedVisibility(result != null) {
            val r = result ?: LoanResult(0, 0, 0)
            ResultBox {
                Text("Monthly payment", fontSize = 12.sp, color = Muted)
                AmountText(money(r.monthly, currency), Modifier.fillMaxWidth(), fontSize = 24.sp, color = Lime)
                Text("Interest ${money(r.totalInterest, currency)} · total ${money(r.total, currency)}", fontSize = 12.sp, color = Muted)
            }
        }
    }
}

@Composable
private fun AffordCalculator(data: BudgetData) {
    var amount by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    val value = runCatching { parseAmount(amount) }.getOrNull()
    val result = remember(data, value, category) { value?.let { data.affordability(it, category) } }
    CalcCard("Can I afford it?", Icons.Outlined.ShoppingBag, "calc-afford") {
        Field("Price", amount, { amount = it.take(20) }, "afford-amount")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(category == null, { category = null }, { Text("Any", fontSize = 12.sp) })
            data.activeCategories().filter { it != FEE_CATEGORY }.forEach { c ->
                FilterChip(category == c, { category = c }, { Text(c, fontSize = 12.sp) })
            }
        }
        AnimatedVisibility(result != null) {
            val r = result ?: Affordability(null, 0, "", true)
            ResultBox {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(if (r.ok) Icons.Outlined.Check else Icons.Outlined.Info, null, Modifier.size(18.dp), if (r.ok) IncomeGreen else Orange)
                    Text(if (r.ok) "Yes" else "Think twice", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (r.ok) IncomeGreen else Orange)
                }
                Text(r.verdict, fontSize = 13.sp, lineHeight = 19.sp)
                r.categoryLeft?.let { Text("$category budget left: ${displayMoney(it, data.currency)}", fontSize = 12.sp, color = Muted) }
            }
        }
    }
}

@Composable
private fun SplitCalculator(data: BudgetData, onRecord: (Entry) -> Unit) {
    var amount by rememberSaveable { mutableStateOf("") }
    var people by rememberSaveable { mutableStateOf(2) }
    var tip by rememberSaveable { mutableStateOf(0) }
    val result = runCatching { splitBill(parseAmount(amount), people, tip, data.currency in listOf("KES", "UGX", "TZS")) }.getOrNull()
    CalcCard("Split a bill", Icons.Outlined.Split, "calc-split") {
        Field("Bill total", amount, { amount = it.take(20) }, "split-amount")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("People", Modifier.weight(1f), fontSize = 14.sp)
            Stepper(people, 1..50) { people = it }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tip", Modifier.weight(1f), fontSize = 14.sp)
            listOf(0, 5, 10, 15).forEach { t ->
                FilterChip(tip == t, { tip = t }, { Text("$t%", fontSize = 12.sp) }, Modifier.padding(start = 6.dp))
            }
        }
        AnimatedVisibility(result != null) {
            val r = result ?: SplitResult(0, 0, 0)
            ResultBox {
                Text("Each person pays", fontSize = 12.sp, color = Muted)
                AmountText(money(r.each, data.currency), Modifier.fillMaxWidth().testTag("split-each"), fontSize = 24.sp, color = Lime)
                Text("Total with tip ${money(r.total, data.currency)}", fontSize = 12.sp, color = Muted)
                Spacer(Modifier.height(6.dp))
                SecondaryButton(
                    "Record my share",
                    { onRecord(Entry(title = "Shared bill", amount = r.each, type = "expense", category = "Dining", date = today().toString(), accountId = data.lastAccountId.takeIf { id -> data.accounts.any { it.id == id && !it.archived } } ?: data.accounts.first { !it.archived }.id)) },
                    Modifier.fillMaxWidth(),
                    icon = Icons.Outlined.Add,
                    tint = Lime,
                )
            }
        }
    }
}

@Composable
fun Stepper(value: Int, range: IntRange, onChange: (Int) -> Unit) {
    Row(Modifier.clip(CircleShape).background(CardHigh), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ if (value > range.first) onChange(value - 1) }, Modifier.size(40.dp), enabled = value > range.first) {
            Text("−", fontSize = 18.sp)
        }
        Text(value.toString(), Modifier.widthIn(min = 28.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        IconButton({ if (value < range.last) onChange(value + 1) }, Modifier.size(40.dp), enabled = value < range.last) {
            Icon(Icons.Outlined.Add, "Increase", Modifier.size(16.dp))
        }
    }
}

// =============================================================================================
// Inbox scan report (5)
// =============================================================================================

@Composable
fun ScanSummaryCard(s: ScanSummary) {
    SurfaceCard(Modifier.testTag("scan-summary")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Last inbox scan", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(relativeDay(s.date), fontSize = 12.sp, color = Muted)
        }
        Spacer(Modifier.height(10.dp))
        Text("Read ${s.read} M-Pesa message${if (s.read == 1) "" else "s"}", fontSize = 13.sp, color = Muted)
        Spacer(Modifier.height(8.dp))
        listOf(
            Triple("Recorded", s.imported, IncomeGreen),
            Triple("Already recorded", s.alreadyRecorded, Muted),
            Triple("You deleted them", s.deletedByYou, Muted),
            Triple("Before your start date", s.beforeStart, Muted),
            Triple("Reversed, failed or Fuliza", s.ignored, Muted),
            Triple("Not understood", s.notUnderstood, if (s.notUnderstood > 0) Orange else Muted),
        ).filter { it.second > 0 || it.first == "Recorded" }.forEach { (label, count, color) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Text(label, Modifier.weight(1f), fontSize = 13.sp)
                Text(count.toString(), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = color)
            }
        }
        if (s.samples.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text("Messages Verdant couldn't read (numbers hidden):", fontSize = 12.sp, color = Muted)
            s.samples.forEach { Text("“$it…”", Modifier.padding(top = 4.dp), fontSize = 12.sp, color = Subtle) }
            Text("Paste one below so it can be recorded, or export diagnostics to report it.", Modifier.padding(top = 6.dp), fontSize = 12.sp, color = Muted)
        }
    }
}

// =============================================================================================
// Diagnostics (32)
// =============================================================================================

@Composable
fun DiagnosticsPage(data: BudgetData, platform: PlatformServices, onExport: (String) -> Unit) {
    var entries by remember { mutableStateOf(ErrorLog.entries()) }
    SurfaceCard {
        Text("Error log", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "Problems are written to a private log on this phone so you can send it if something goes wrong. It never leaves the device unless you export it, and contains no amounts, names or messages.",
            fontSize = 12.sp,
            color = Muted,
            lineHeight = 17.sp,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SecondaryButton("Export", { onExport(ErrorLog.report(data, platform.name)) }, Modifier.weight(1f), icon = Icons.Outlined.FileDownload)
            SecondaryButton("Clear", { ErrorLog.clear(); entries = emptyList() }, Modifier.weight(1f), icon = Icons.Outlined.DeleteOutline)
        }
    }
    if (entries.isEmpty())
        SurfaceCard { EmptyState("No problems recorded", "Everything has been running smoothly.", Icons.Outlined.Check) }
    else
        SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
            entries.asReversed().take(100).forEachIndexed { i, line ->
                if (i > 0) RowDivider(16.dp)
                Text(line, Modifier.padding(horizontal = 16.dp, vertical = 10.dp), fontSize = 12.sp, color = Muted, lineHeight = 17.sp)
            }
        }
}

// =============================================================================================
// PDF statement (28)
// =============================================================================================

@Composable
fun StatementEditor(data: BudgetData, dismiss: () -> Unit, export: (StatementDoc) -> Unit) {
    var month by rememberSaveable { mutableStateOf(currentMonth()) }
    var account by rememberSaveable { mutableStateOf<String?>(null) }
    val doc = remember(data, month, account) { data.statement(month, account) }
    Editor("PDF statement", dismiss, { export(doc) }, saveLabel = "Create PDF") {
        MonthPicker(month, { month = it })
        Text("Account", fontSize = 12.sp, color = Muted)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(account == null, { account = null }, { Text("All accounts", fontSize = 12.sp) })
            data.accounts.filter { !it.archived }.forEach { a -> FilterChip(account == a.id, { account = a.id }, { Text(a.name, fontSize = 12.sp) }) }
        }
        ResultBox {
            Text("${doc.rows.size} transactions", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text("In ${money(doc.totalIn, data.currency)} · out ${money(doc.totalOut, data.currency)} · fees ${money(doc.totalFees, data.currency)}", fontSize = 12.sp, color = Muted)
            doc.closing?.let { Text("Closing balance ${money(it, data.currency)}", fontSize = 12.sp, color = Muted) }
        }
        Text("Useful for loan applications or your own records. Save it somewhere private.", fontSize = 12.sp, color = Muted)
    }
}

// =============================================================================================
// Sample mode banner, theme and language
// =============================================================================================

@Composable
fun SampleBanner(onExit: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .background(Brush.horizontalGradient(listOf(Orange.copy(alpha = .22f), Orange.copy(alpha = .1f))))
            .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
            .testTag("sample-banner"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Sparkle, null, Modifier.size(16.dp), Orange)
        Spacer(Modifier.width(8.dp))
        Text("Sample data — your real ledger is safe", Modifier.weight(1f), fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        TextButton(onExit, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
            Text("Exit", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Orange)
        }
    }
}

@Composable
fun ThemePicker(data: BudgetData, onTheme: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Theme", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("dark" to "Dark", "light" to "Light", "system" to "System").forEach { (key, label) ->
                val selected = data.theme == key
                val preview = when (key) { "dark" -> DarkPalette; "light" -> LightPalette; else -> null }
                Column(
                    Modifier.weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .border(if (selected) 2.dp else 1.dp, if (selected) Lime else Hairline, RoundedCornerShape(16.dp))
                        .clickable(role = Role.RadioButton) { onTheme(key) }
                        .semantics { contentDescription = "$label theme" }
                        .padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(10.dp))
                            .background(
                                if (preview != null) Brush.verticalGradient(listOf(preview.canvas, preview.canvas))
                                else Brush.horizontalGradient(0f to DarkPalette.canvas, .5f to DarkPalette.canvas, .5f to LightPalette.canvas, 1f to LightPalette.canvas)
                            ),
                    ) {
                        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.fillMaxWidth(.7f).height(8.dp).clip(CircleShape).background((preview ?: DarkPalette).card))
                            Box(Modifier.fillMaxWidth(.45f).height(8.dp).clip(CircleShape).background(Lime))
                        }
                    }
                    Text(label, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else null, color = if (selected) Lime else TextPrimary)
                }
            }
        }
    }
}

@Composable
internal fun LanguageEditor(data: BudgetData, dismiss: () -> Unit, update: suspend ((BudgetData) -> BudgetData) -> Unit) {
    var language by rememberSaveable { mutableStateOf(data.language) }
    Editor("Language · Lugha", dismiss, { update { it.copy(language = language) } }) {
        SegmentedControl(listOf("en" to "English", "sw" to "Kiswahili"), language, { language = it })
        Text(
            "Menus, buttons and labels switch language. Names you typed, categories you created and M-Pesa messages stay as they are.",
            fontSize = 12.sp,
            color = Muted,
            lineHeight = 17.sp,
        )
    }
}

@Composable
fun SampleDataDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismiss,
        { Text("Try sample data?") },
        {
            Text(
                "Your real ledger is set aside safely and replaced with about four months of detailed sample M-Pesa, bank and savings activity. Tap Exit on the banner to bring your data back exactly as it was. New M-Pesa messages are recorded when you exit."
            )
        },
        { TextButton(onConfirm) { Text("Load sample data") } },
        { TextButton(onDismiss) { Text("Cancel") } },
    )
}
