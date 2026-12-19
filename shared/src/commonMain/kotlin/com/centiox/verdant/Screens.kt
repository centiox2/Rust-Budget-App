package com.centiox.verdant

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.centiox.verdant.resources.*
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.painterResource

enum class Page(val label: String) {
    Home("Home"),
    Transactions("Activity"),
    Budgets("Budgets"),
    Analytics("Insights"),
    Settings("More");

    val icon: ImageVector
        get() =
            when (this) {
                Home -> Icons.Outlined.Home
                Transactions -> Icons.Outlined.SwapHoriz
                Budgets -> Icons.Outlined.AccountBalanceWallet
                Analytics -> Icons.Outlined.BarChart
                Settings -> Icons.Outlined.GridView
            }
}

/** Breathing room below the last item on each tab. */
private val ScreenBottom = 32.dp

// ---------------------------------------------------------------------------------------------
// Onboarding
// ---------------------------------------------------------------------------------------------

@Composable
fun WelcomeScreen(onStart: () -> Unit, onRestore: (() -> Unit)? = null) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val artHeight = (maxHeight * .42f).coerceIn(220.dp, 420.dp)
        val titleSize = if (maxWidth < 370.dp) 30.sp else 34.sp
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Image(
                    painterResource(Res.drawable.coins),
                    null,
                    Modifier.fillMaxWidth().height(artHeight),
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.Center,
                )
                Spacer(Modifier.height(18.dp))
                Pill("Verdant Budget", Lime)
                Spacer(Modifier.height(14.dp))
                Text(
                    "Know where your\nmoney goes.",
                    fontSize = titleSize,
                    lineHeight = (titleSize.value * 1.2f).sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-.8).sp,
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    "Track spending, plan monthly budgets, and see your progress at a glance. Everything stays on this device.",
                    fontSize = 14.sp,
                    lineHeight = 22.sp,
                    color = Muted,
                )
                Spacer(Modifier.height(28.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PrimaryButton("Start Now", onStart, Modifier.testTag("start"))
                if (onRestore != null) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(onRestore, Modifier.fillMaxWidth()) {
                        Text("Restore an existing backup", fontSize = 13.sp, color = TextPrimary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Shield, null, Modifier.size(14.dp), Subtle)
                    Spacer(Modifier.width(6.dp))
                    Text("Private by design · no account, no ads", fontSize = 11.sp, color = Subtle)
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }
}

@Composable
fun ChoiceField(
    label: String,
    value: String,
    choices: List<String>,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    Column(modifier) {
        Text(label, fontSize = 12.sp, color = Muted, modifier = Modifier.padding(start = 4.dp))
        Spacer(Modifier.height(6.dp))
        Box {
            Button(
                enabled = enabled,
                onClick = {
                    focus.clearFocus()
                    keyboard?.hide()
                    expanded = true
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(14.dp),
                containerColor = CardHigh,
                border = BorderStroke(1.dp, Hairline),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                Text(value, Modifier.weight(1f), textAlign = TextAlign.Start, fontSize = 14.sp)
                Icon(Icons.Outlined.ExpandMore, null, Modifier.size(18.dp), tint = Muted)
            }
            DropdownMenu(expanded && enabled, onDismissRequest = { expanded = false }) {
                choices.forEach { item ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                item,
                                fontSize = 14.sp,
                                color = if (item == value) Lime else TextPrimary,
                            )
                        },
                        onClick = {
                            onChange(item)
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupScreen(busy: Boolean, onStart: (String, String, Boolean) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var currency by rememberSaveable { mutableStateOf("KES") }
    var sample by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        IconBadge(Icons.Outlined.Spa, Lime, 52.dp, 26.dp)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Let’s set you up", fontSize = 28.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-.5).sp)
            Text(
                "Two quick details and you’re ready. You can change these any time in More.",
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = Muted,
            )
        }
        OutlinedTextField(
            name,
            { name = it.take(50) },
            label = { Text("Your name") },
            placeholder = { Text("What should we call you?") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("profile-name"),
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Currency", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(start = 4.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                currencies.forEach { code ->
                    FilterChip(
                        currency == code,
                        { currency = code },
                        { Text("${currencySymbol(code).trim()}  $code", fontSize = 13.sp) },
                        Modifier.semantics { contentDescription = "Currency $code" },
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Card)
                .border(1.dp, Hairline, RoundedCornerShape(16.dp))
                .clickable { sample = !sample }
                .padding(end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(sample, { sample = it }, modifier = Modifier.testTag("sample-data"))
            Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                Text("Explore with sample data", fontSize = 14.sp)
                Text("Adds example transactions and budgets you can delete later.", fontSize = 12.sp, color = Muted)
            }
        }
        Spacer(Modifier.height(4.dp))
        PrimaryButton(
            if (busy) "Creating your space…" else "Let’s get started",
            { onStart(name.trim().ifEmpty { "Friend" }, currency, sample) },
            enabled = !busy,
            modifier = Modifier.testTag("finish-setup"),
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Home
// ---------------------------------------------------------------------------------------------

private fun greeting(): String {
    val hour =
        kotlin.time.Clock.System.now()
            .toLocalDateTime(kotlinx.datetime.TimeZone.currentSystemDefault())
            .hour
    return when (hour) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }
}

fun dueLabel(date: String): String {
    val days = daysBetween(today().toString(), date)
    return when {
        days < -1 -> "Overdue · ${friendlyDate(date)}"
        days == -1 -> "Overdue since yesterday"
        days == 0 -> "Due today"
        days == 1 -> "Due tomorrow"
        days < 7 -> "Due in $days days"
        else -> "Due ${friendlyDate(date)}"
    }
}

@Composable
fun HomeScreen(
    data: BudgetData,
    month: String,
    onPage: (Page) -> Unit,
    onAdd: (String) -> Unit,
    onBudget: () -> Unit,
    onEdit: (Entry) -> Unit,
    onAlerts: () -> Unit = {},
    onTogglePrivacy: () -> Unit = {},
    onTools: (String) -> Unit = {},
    onPay: (String) -> Unit = {},
    smsAvailable: Boolean = false,
) {
    val totals = totals(data, month)
    val review = remember(data) { data.needsReview() }
    val alertCount = remember(data) { data.alerts().size }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("home-screen")
    ) {
        // Greeting
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(role = Role.Button) { onPage(Page.Settings) }
                    .semantics(mergeDescendants = true) { contentDescription = "Open profile and settings" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(Lime.copy(alpha = .16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(data.name.take(1).uppercase(), fontSize = 17.sp, color = Lime, fontWeight = FontWeight.SemiBold)
                }
                Column(Modifier.weight(1f)) {
                    Text(greeting(), fontSize = 12.sp, color = Muted)
                    Text(data.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            PrivacyToggle(data.hideBalances, onTogglePrivacy)
            RoundAction(Icons.Outlined.NotificationsNone, "View alerts", onAlerts, badge = alertCount)
        }

        // Balance card
        Box(
            Modifier.reveal(0)
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .border(1.dp, Hairline, RoundedCornerShape(28.dp))
        ) {
            LiquidBackground(data.backgroundColor, data.animateBackground, Modifier.matchParentSize())
            // The balance card is a dark "bank card" in both themes.
            CompositionLocalProvider(LocalPalette provides DarkPalette, LocalContentColor provides DarkPalette.text) {
            Column(Modifier.fillMaxWidth().padding(22.dp)) {
                Text("Total balance", fontSize = 13.sp, color = TextPrimary.copy(alpha = .78f))
                Spacer(Modifier.height(4.dp))
                RollingAmount(
                    totals.balance,
                    data.currency,
                    Modifier.fillMaxWidth(),
                    fontSize = 36.sp,
                    color = Color.White,
                    minFontSize = 16.sp,
                    letterSpacing = (-1.2).sp,
                    tag = "total-balance",
                )
                val activeAccounts = data.accounts.count { !it.archived }
                val pendingFees = remember(data.transactions) { data.transactions.sumOf { if (it.fee?.confirmed == false) it.fee.amount else 0L } }
                Text(
                    buildString {
                        append(if (activeAccounts == 1) tr("1 account") else tr("$activeAccounts accounts"))
                        if (pendingFees > 0) append(" · includes ${displayMoney(pendingFees, data.currency)} estimated fees")
                    },
                    fontSize = 12.sp,
                    color = TextPrimary.copy(alpha = .62f),
                )
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BalanceStat("Income", totals.income, data.currency, Icons.Outlined.SouthWest, IncomeGreen, Modifier.weight(1f))
                    BalanceStat("Spent", totals.spent, data.currency, Icons.Outlined.NorthEast, ExpenseRed, Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                val net = totals.income - totals.spent
                Text(
                    if (totals.income == 0L && totals.spent == 0L) "No activity yet in ${monthLabel(month)}"
                    else if (net == 0L) "Income matches spending in ${monthLabel(month)}"
                    else "${if (net > 0) "+" else ""}${displayMoney(net, data.currency)} net in ${monthLabel(month)}",
                    Modifier.testTag("monthly-cashflow"),
                    fontSize = 12.sp,
                    color = TextPrimary.copy(alpha = .78f),
                )
            }
            }
        }

        // Quick actions
        Row(
            Modifier.reveal(1).fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val canTransfer = data.accounts.count { !it.archived } > 1
            QuickAction(Icons.Outlined.NorthEast, "Expense", "Add transaction", ExpenseRed, Modifier.weight(1f)) { onAdd("expense") }
            QuickAction(Icons.Outlined.SouthWest, "Income", "Add income", IncomeGreen, Modifier.weight(1f)) { onAdd("income") }
            QuickAction(Icons.Outlined.SwapHoriz, "Transfer", "Transfer between accounts", TransferBlue, Modifier.weight(1f)) {
                if (canTransfer) onAdd("transfer") else onTools("Accounts")
            }
            QuickAction(Icons.Outlined.ReceiptLong, "Budget", "Set a budget", Lime, Modifier.weight(1f), onBudget)
        }

        Column(
            Modifier.padding(horizontal = 16.dp).padding(bottom = ScreenBottom),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (review.isNotEmpty())
                SurfaceCard(Modifier.reveal(2).testTag("home-review"), onClick = { onTools("Review") }, color = Lime.copy(alpha = .08f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        IconBadge(Icons.Outlined.Tag, Lime, 44.dp, 22.dp)
                        Column(Modifier.weight(1f)) {
                            val payees = review.map { it.title.lowercase() }.distinct().size
                            Text(
                                if (payees == 1) "1 payee to categorise" else "$payees payees to categorise",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text("${review.size} M-Pesa payment${if (review.size == 1) "" else "s"} · one tap each, remembered next time.", fontSize = 12.sp, color = Muted)
                        }
                        Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), Subtle)
                    }
                }
            else if (smsAvailable && data.currency == "KES" && !data.smsImport)
                SurfaceCard(Modifier.reveal(2).testTag("home-sms"), onClick = { onTools("Sms") }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        IconBadge(Icons.Outlined.Note, Orange, 44.dp, 22.dp)
                        Column(Modifier.weight(1f)) {
                            Text("Record M-Pesa automatically", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("Payments and their fees are added from your M-Pesa messages.", fontSize = 12.sp, color = Muted)
                        }
                        Text("Set up", fontSize = 13.sp, color = Lime, fontWeight = FontWeight.SemiBold)
                    }
                }
            val forecast = remember(data) { data.forecast() }
            if (forecast.endBalance < 0)
                SurfaceCard(Modifier.reveal(2).testTag("home-forecast"), onClick = { onPage(Page.Analytics) }, color = ExpenseRed.copy(alpha = .08f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        IconBadge(Icons.Outlined.Info, ExpenseRed, 44.dp, 22.dp)
                        Column(Modifier.weight(1f)) {
                            Text("Heading ${displayMoney(-forecast.endBalance, data.currency)} short", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("At your usual pace with bills due, money runs out before ${friendlyDate(forecast.monthEnd)}.", fontSize = 12.sp, color = Muted, lineHeight = 17.sp)
                        }
                    }
                }
            if (today().day <= 7) ReportTeaser(data, { onTools("Report") }, Modifier.reveal(2))
            Box(Modifier.reveal(2)) { BudgetSnapshot(data, { onPage(Page.Budgets) }, onBudget) }
            Box(Modifier.reveal(3)) { UpcomingCard(data, onTools, onPay) }
            Column(Modifier.reveal(4).fillMaxWidth().testTag("home-transactions")) {
                SectionHeader("Recent transactions", "See all", { onPage(Page.Transactions) })
                Spacer(Modifier.height(6.dp))
                val rows =
                    data.transactions
                        .asReversed()
                        .sortedByDescending { it.date }
                        .take(5)
                SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
                    if (rows.isEmpty())
                        EmptyState(
                            "No transactions yet",
                            "Add your first expense or income to see your money in motion.",
                            Icons.Outlined.ReceiptLong,
                            action = "Add a transaction",
                            onAction = { onAdd("expense") },
                        )
                    else EntryRows(rows, data.currency, onEdit)
                }
            }
        }
    }
}

@Composable
private fun BalanceStat(label: String, value: Long, currency: String, icon: ImageVector, tint: Color, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = .28f)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(tint.copy(alpha = .2f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(15.dp), tint)
        }
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 11.sp, color = TextPrimary.copy(alpha = .7f))
            RollingAmount(value, currency, Modifier.fillMaxWidth(), fontSize = 14.sp, color = Color.White, minFontSize = 8.sp)
        }
    }
}

@Composable
private fun QuickAction(
    icon: ImageVector,
    label: String,
    description: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val haptic = LocalHaptic.current
    Column(
        modifier
            .pressScale(interaction)
            .clip(RoundedCornerShape(18.dp))
            .background(Card)
            .border(1.dp, Hairline, RoundedCornerShape(18.dp))
            .clickable(interaction, LocalIndication.current, role = Role.Button) {
                haptic()
                onClick()
            }
            .semantics(mergeDescendants = true) { contentDescription = description }
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(tint.copy(alpha = .15f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(19.dp), tint)
        }
        BasicText(
            tr(label),
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            style = LocalTextStyle.current.copy(color = TextPrimary, textAlign = TextAlign.Center),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp),
        )
    }
}

@Composable
private fun BudgetSnapshot(data: BudgetData, onOpen: () -> Unit, onSet: () -> Unit) {
    val period = data.period(today())
    val limits = data.limitsFor(period)
    if (limits.isEmpty()) {
        SurfaceCard(onClick = onSet) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                IconBadge(Icons.Outlined.ReceiptLong, Lime, 44.dp, 22.dp)
                Column(Modifier.weight(1f)) {
                    Text("Plan your spending", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("Set limits per category and track them here.", fontSize = 12.sp, color = Muted)
                }
                Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), Subtle)
            }
        }
        return
    }
    val total = limits.values.sum()
    val spent = limits.keys.sumOf { data.periodSpending(period, it) }
    val daysLeft = (period.end.toEpochDays() - today().toEpochDays()).toInt().coerceAtLeast(1)
    val left = total - spent
    val color = budgetColor(spent, total, Lime)
    SurfaceCard(onClick = onOpen, modifier = Modifier.testTag("home-budget")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Ring(spent.toFloat() / total, color, Modifier.size(78.dp), 8.dp) {
                Text("${(spent * 100 / total).coerceAtMost(999)}%", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(if (data.budgetCycle == "monthly") "Monthly budget" else "This ${if (data.budgetCycle == "weekly") "week" else "pay period"}", fontSize = 12.sp, color = Muted)
                AmountText(
                    if (left >= 0) "${displayMoney(left, data.currency)} left" else "${displayMoney(-left, data.currency)} over",
                    Modifier.fillMaxWidth(),
                    fontSize = 19.sp,
                    color = if (left >= 0) TextPrimary else ExpenseRed,
                )
                Text("${displayMoney(spent, data.currency)} of ${displayMoney(total, data.currency)}", fontSize = 12.sp, color = Muted, maxLines = 1)
                if (left > 0)
                    Text(
                        "≈ ${displayMoney(left / daysLeft, data.currency)}/day for $daysLeft day${if (daysLeft == 1) "" else "s"}",
                        fontSize = 12.sp,
                        color = Lime,
                        maxLines = 1,
                    )
            }
        }
    }
}

@Composable
private fun UpcomingCard(data: BudgetData, onTools: (String) -> Unit, onPay: (String) -> Unit) {
    val upcoming = data.recurring.filter { it.active }.sortedBy { it.nextDate }.take(3)
    if (upcoming.isEmpty()) return
    Column {
        SectionHeader("Upcoming", "View all", { onTools("Payments") })
        Spacer(Modifier.height(6.dp))
        SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
            upcoming.forEachIndexed { i, payment ->
                if (i > 0) RowDivider()
                val due = payment.nextDate <= today().toString()
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    IconBadge(Icons.Outlined.Repeat, if (payment.type == "income") IncomeGreen else categoryColor(payment.category))
                    Column(Modifier.weight(1f)) {
                        Text(payment.title, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(dueLabel(payment.nextDate), fontSize = 12.sp, color = if (due) Orange else Muted)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        AmountText(
                            (if (payment.type == "income") "+" else "−") + displayMoney(payment.amount, data.currency),
                            Modifier.widthIn(max = 120.dp),
                            fontSize = 14.sp,
                            color = if (payment.type == "income") IncomeGreen else TextPrimary,
                        )
                        if (due)
                            Text(
                                if (payment.type == "income") "Record" else "Mark paid",
                                Modifier.clip(CircleShape)
                                    .clickable(role = Role.Button) { onPay(payment.id) }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                fontSize = 12.sp,
                                color = Lime,
                                fontWeight = FontWeight.SemiBold,
                            )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Activity
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TransactionsScreen(
    data: BudgetData,
    month: String,
    onAdd: () -> Unit,
    onEdit: (Entry) -> Unit,
    query: String,
    filter: String,
    category: String?,
    onQueryChange: (String) -> Unit,
    onFilterChange: (String) -> Unit,
    onCategoryChange: (String?) -> Unit,
    onBulkCategory: suspend (Set<String>, String) -> Unit = { _, _ -> },
    onBulkDelete: (Set<String>) -> Unit = {},
    onMonth: (String) -> Unit = {},
) {
    var advanced by rememberSaveable { mutableStateOf(false) }
    var account by rememberSaveable { mutableStateOf("") }
    var from by rememberSaveable { mutableStateOf("") }
    var to by rememberSaveable { mutableStateOf("") }
    var minAmount by rememberSaveable { mutableStateOf("") }
    var maxAmount by rememberSaveable { mutableStateOf("") }
    var appliedFrom by rememberSaveable { mutableStateOf("") }
    var appliedTo by rememberSaveable { mutableStateOf("") }
    var appliedMin by rememberSaveable { mutableStateOf<Long?>(null) }
    var appliedMax by rememberSaveable { mutableStateOf<Long?>(null) }
    var sort by rememberSaveable { mutableStateOf("Newest") }
    var status by rememberSaveable { mutableStateOf("All") }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(arrayListOf<String>()) }
    var bulkCategory by rememberSaveable { mutableStateOf(data.activeCategories().first()) }
    var deleting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var bulkBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope { kotlinx.coroutines.Dispatchers.Main.immediate }
    val listState = rememberLazyListState()
    val dateRange = appliedFrom.isNotEmpty() || appliedTo.isNotEmpty()
    val advancedCount =
        listOf(account.isNotEmpty(), dateRange, appliedMin != null || appliedMax != null, status != "All", sort != "Newest")
            .count { it }
    val filtered =
        query.isNotEmpty() ||
            filter != "all" ||
            category != null ||
            account.isNotEmpty() ||
            dateRange ||
            appliedMin != null ||
            appliedMax != null ||
            status != "All"
    fun resetFilters() {
        onQueryChange("")
        onFilterChange("all")
        onCategoryChange(null)
        account = ""
        from = ""
        to = ""
        minAmount = ""
        maxAmount = ""
        appliedFrom = ""
        appliedTo = ""
        appliedMin = null
        appliedMax = null
        status = "All"
        sort = "Newest"
        error = null
    }
    val signature =
        "$month|$query|$filter|$category|$account|$appliedFrom|$appliedTo|$appliedMin|$appliedMax|$sort|$status"
    var lastSearch by rememberSaveable { mutableStateOf(signature) }
    LaunchedEffect(signature) {
        if (signature != lastSearch) {
            listState.scrollToItem(0)
            lastSearch = signature
        }
        selected = arrayListOf()
    }
    LaunchedEffect(data.transactions) {
        selected = ArrayList(selected.filter { id -> data.transactions.any { it.id == id } })
    }
    val smart = remember(query, data.categorySettings, data.currency) { data.parseSmartQuery(query) }
    val rows =
        remember(data.transactions, signature) {
            val base =
                filteredTransactions(data, if (dateRange || smart.hasDates) "" else month, "", filter, category).filter {
                    it.matches(smart, data) &&
                    (account.isEmpty() || it.accountId == account || it.targetAccountId == account) &&
                        (appliedFrom.isEmpty() || it.date >= appliedFrom) &&
                        (appliedTo.isEmpty() || it.date <= appliedTo) &&
                        (appliedMin == null || it.amount >= appliedMin!!) &&
                        (appliedMax == null || it.amount <= appliedMax!!) &&
                        (status == "All" || it.cleared == (status == "Cleared"))
                }
            when (sort) {
                "Oldest" -> base.sortedBy { it.date }
                "Highest amount" -> base.sortedByDescending { it.amount }
                "Lowest amount" -> base.sortedBy { it.amount }
                else -> base
            }
        }
    val moneyIn = rows.filter { it.type == "income" }.sumOf { it.amount }
    val moneyOut = rows.filter { it.type == "expense" }.sumOf { it.amount } + rows.sumOf { it.fee?.amount ?: 0L }
    val groups =
        remember(rows) {
            if (sort == "Newest" || sort == "Oldest")
                rows.groupBy { it.date }.toList()
            else listOf("" to rows)
        }
    LazyColumn(
        Modifier.fillMaxSize().testTag("transaction-list"),
        state = listState,
        contentPadding = PaddingValues(bottom = ScreenBottom),
    ) {
        item {
            ScreenHeader("Activity") {
                TextButton({
                    selecting = !selecting
                    selected = arrayListOf()
                }) {
                    Text(if (selecting) "Done" else "Select", fontSize = 14.sp)
                }
                Spacer(Modifier.width(4.dp))
                RoundAction(Icons.Outlined.Add, "New transaction", onAdd, tint = OnAccent, container = Lime)
            }
            if (!dateRange && !smart.hasDates) MonthBar(month, onMonth)
            else if (dateRange)
                Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Pill(
                        "${appliedFrom.ifEmpty { "Start" }.let { if (validDate(it)) friendlyDate(it) else it }} – ${appliedTo.ifEmpty { "Today" }.let { if (validDate(it)) friendlyDate(it) else it }}",
                        Lime,
                    )
                }
        }
        item {
            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    query,
                    { onQueryChange(it.take(200)) },
                    placeholder = { Text("Search or try “kplc over 1k”", fontSize = 14.sp, maxLines = 1) },
                    leadingIcon = { Icon(Icons.Outlined.Search, null, Modifier.size(18.dp), Muted) },
                    trailingIcon = {
                        if (query.isNotEmpty())
                            IconButton({ onQueryChange("") }, Modifier.size(28.dp)) {
                                Icon(Icons.Outlined.Close, "Clear search", Modifier.size(16.dp))
                            }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f).testTag("transaction-search"),
                )
                RoundAction(
                    Icons.Outlined.Filter,
                    if (advanced) "Hide filters" else "More filters",
                    { advanced = !advanced },
                    tint = if (advancedCount > 0 || advanced) Lime else TextPrimary,
                    size = 50.dp,
                    badge = advancedCount,
                )
            }
            AnimatedVisibility(smart.chips.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 2.dp).testTag("smart-chips"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Sparkle, null, Modifier.size(14.dp), Lime)
                    smart.chips.forEach { Pill(it, Lime) }
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("all" to "All", "expense" to "Expenses", "income" to "Income", "transfer" to "Transfers").forEach { (value, label) ->
                    FilterChip(filter == value, { onFilterChange(value) }, label = { Text(label, fontSize = 13.sp) })
                }
                if (category != null)
                    InputChip(
                        true,
                        { onCategoryChange(null) },
                        { Text(category, fontSize = 13.sp) },
                        { Icon(Icons.Outlined.Close, "Remove category filter", Modifier.size(14.dp)) },
                    )
            }
        }
        if (advanced)
            item {
                SurfaceCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Filters", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        ChoiceField(
                            "Account",
                            if (account.isEmpty()) "All accounts" else data.accountName(account),
                            listOf("All accounts") + data.accounts.map { it.name },
                            { value -> account = data.accounts.find { it.name == value }?.id.orEmpty() },
                        )
                        ChoiceField("Sort", sort, listOf("Newest", "Oldest", "Highest amount", "Lowest amount"), { sort = it })
                        ChoiceField("Statement status", status, listOf("All", "Cleared", "Pending"), { status = it })
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.weight(1f)) { DateField("From", from, { from = it }) }
                            Box(Modifier.weight(1f)) { DateField("To", to, { to = it }) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.weight(1f)) { Field("Min amount", minAmount, { minAmount = it.take(32) }) }
                            Box(Modifier.weight(1f)) { Field("Max amount", maxAmount, { maxAmount = it.take(32) }) }
                        }
                        Text("A date range shows results across months.", fontSize = 12.sp, color = Muted)
                        if (error != null) Text(error!!, color = ErrorColor, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SecondaryButton("Reset", { resetFilters() }, Modifier.weight(1f))
                            Button(
                                {
                                    try {
                                        require(from.isBlank() || validDate(from)) { "Use YYYY-MM-DD for the start date." }
                                        require(to.isBlank() || validDate(to)) { "Use YYYY-MM-DD for the end date." }
                                        require(from.isBlank() || to.isBlank() || from <= to) { "Start date must come before end date." }
                                        fun bound(v: String): Long? =
                                            if (v.isBlank()) null
                                            else if (Regex("0+(?:[.,]0{0,2})?").matches(v.trim())) 0L
                                            else parseAmount(v)
                                        val low = bound(minAmount)
                                        val high = bound(maxAmount)
                                        require(low == null || high == null || low <= high) { "Minimum must not exceed maximum." }
                                        appliedFrom = from.trim()
                                        appliedTo = to.trim()
                                        appliedMin = low
                                        appliedMax = high
                                        advanced = false
                                        error = null
                                    } catch (e: Exception) {
                                        error = e.message
                                    }
                                },
                                Modifier.weight(1f).heightIn(min = 50.dp),
                                containerColor = Lime,
                                shape = RoundedCornerShape(16.dp),
                            ) {
                                Text("Apply filters", color = OnAccent, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        if (selecting)
            item {
                SurfaceCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${selected.size} selected", Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            TextButton({ selected = ArrayList(rows.map { it.id }) }) { Text("Select all ${rows.size}", fontSize = 13.sp) }
                        }
                        ChoiceField("Move to category", bulkCategory, data.activeCategories(), { bulkCategory = it })
                        Text(
                            "Recategorizing assigns the whole amount to one category and removes splits. Transfers are unchanged.",
                            fontSize = 12.sp,
                            color = Muted,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SecondaryButton(
                                "Apply category",
                                {
                                    if (!bulkBusy) {
                                        bulkBusy = true
                                        scope.launch {
                                            try {
                                                onBulkCategory(selected.toSet(), bulkCategory)
                                                selected = arrayListOf()
                                                error = null
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                error = e.message
                                            } finally {
                                                bulkBusy = false
                                            }
                                        }
                                    }
                                },
                                Modifier.weight(1f),
                                enabled = selected.isNotEmpty() && !bulkBusy,
                            )
                            SecondaryButton(
                                "Delete selected",
                                { deleting = true },
                                Modifier.weight(1f),
                                enabled = selected.isNotEmpty() && !bulkBusy,
                                tint = ExpenseRed,
                            )
                        }
                    }
                }
            }
        item {
            Row(
                Modifier.fillMaxWidth().padding(start = 22.dp, end = 12.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${rows.size} transaction${if (rows.size == 1) "" else "s"}",
                    Modifier.weight(1f),
                    fontSize = 12.sp,
                    color = Muted,
                    maxLines = 1,
                )
                if (filtered && rows.isNotEmpty())
                    TextButton(::resetFilters) { Text("Clear", fontSize = 12.sp) }
            }
            if (rows.isNotEmpty() && !data.hideBalances)
                Row(Modifier.padding(start = 22.dp, end = 16.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    AmountText("In +${money(moneyIn, data.currency)}", Modifier.weight(1f, fill = false), fontSize = 12.sp, color = IncomeGreen, weight = FontWeight.Normal)
                    Text("   ", fontSize = 12.sp)
                    AmountText("Out −${money(moneyOut, data.currency)}", Modifier.weight(1f, fill = false), fontSize = 12.sp, color = Muted, weight = FontWeight.Normal)
                }
        }
        if (rows.isEmpty())
            item {
                SurfaceCard(Modifier.padding(16.dp)) {
                    EmptyState(
                        "No transactions found",
                        if (filtered) "Clear your filters or try another month."
                        else "Nothing recorded for ${monthLabel(month)} yet.",
                        Icons.Outlined.Search,
                        action = if (filtered) "Clear filters" else "Add a transaction",
                        onAction = if (filtered) ::resetFilters else onAdd,
                    )
                }
            }
        groups.forEachIndexed { groupIndex, (date, entries) ->
            item(key = "header-$date-$groupIndex") {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    if (date.isNotEmpty())
                        DayHeader(
                            date,
                            entries.sumOf {
                                when (it.type) {
                                    "income" -> it.amount
                                    "expense" -> -it.amount
                                    else -> 0L
                                } - (it.fee?.amount ?: 0L)
                            },
                            data.currency,
                        )
                    else Spacer(Modifier.height(10.dp))
                }
            }
            // One lazy item per row keeps long days virtualized.
            itemsIndexed(entries, key = { _, e -> e.id }) { index, entry ->
                val top = if (index == 0) 22.dp else 0.dp
                val bottom = if (index == entries.lastIndex) 22.dp else 0.dp
                val shape = RoundedCornerShape(top, top, bottom, bottom)
                Column(
                    Modifier.padding(horizontal = 16.dp)
                        .clip(shape)
                        .background(Card)
                ) {
                    if (index > 0) RowDivider(if (selecting) 108.dp else 68.dp)
                    EntryRow(
                        entry,
                        data.currency,
                        { e ->
                            if (selecting) selected = ArrayList(if (e.id in selected) selected - e.id else selected + e.id)
                            else onEdit(e)
                        },
                        Modifier.testTag("transaction-${entry.id}"),
                        showDate = date.isEmpty(),
                        leading =
                            if (selecting) {
                                {
                                    Checkbox(
                                        entry.id in selected,
                                        { checked -> selected = ArrayList(if (checked) selected + entry.id else selected - entry.id) },
                                        Modifier.size(28.dp),
                                    )
                                }
                            } else null,
                    )
                }
            }
        }
    }
    if (deleting)
        AlertDialog(
            { deleting = false },
            { Text("Delete ${selected.size} transactions?") },
            {
                Text(
                    "You can undo right after deleting. Deleted entries also stay in More › Recently deleted for 30 days."
                )
            },
            {
                TextButton({
                    onBulkDelete(selected.toSet())
                    deleting = false
                }) {
                    Text("Delete", color = ExpenseRed)
                }
            },
            { TextButton({ deleting = false }) { Text("Cancel") } },
        )
}

/** Date text field with a calendar picker. */
@Composable
fun DateField(label: String, value: String, onChange: (String) -> Unit, tag: String = "") {
    var calendar by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value,
        { onChange(it.take(10)) },
        label = { Text(label) },
        placeholder = { Text("YYYY-MM-DD", fontSize = 13.sp) },
        singleLine = true,
        trailingIcon = {
            IconButton({
                focus.clearFocus()
                calendar = true
            }, Modifier.size(32.dp)) {
                Icon(Icons.Outlined.Calendar, "Choose $label date", Modifier.size(18.dp), Muted)
            }
        },
        modifier = Modifier.fillMaxWidth().then(if (tag.isNotEmpty()) Modifier.testTag(tag) else Modifier),
    )
    if (calendar)
        BudgetDatePicker(
            value.ifBlank { today().toString() },
            { calendar = false },
            {
                onChange(it)
                calendar = false
            },
        )
}

// ---------------------------------------------------------------------------------------------
// Budgets
// ---------------------------------------------------------------------------------------------

@Composable
fun BudgetsScreen(
    data: BudgetData,
    month: String,
    onSet: (String) -> Unit,
    onCopyPrevious: (() -> Unit)? = null,
    onMonth: (String) -> Unit = {},
    onCategory: (String) -> Unit = {},
    onPeriodSettings: () -> Unit = {},
) {
    var anchor by
        rememberSaveable(month) {
            mutableStateOf(
                (if (month == currentMonth()) today()
                    else LocalDate.parse("$month-${data.payday.toString().padStart(2, '0')}"))
                    .toString()
            )
        }
    val period = data.period(LocalDate.parse(anchor))
    val limits = data.limitsFor(period)
    val total = limits.values.sum()
    val spent = limits.keys.sumOf { data.periodSpending(period, it) }
    val unplanned =
        data.allCategories()
            .filter { it !in limits }
            .associateWith { data.periodSpending(period, it) }
            .filterValues { it > 0 }
    val isCurrent = today().toString().let { period.contains(it) }
    val daysLeft = (period.end.toEpochDays() - today().toEpochDays()).toInt()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("budgets-scroll"),
    ) {
        ScreenHeader(
            "Budgets",
            when (data.budgetCycle) {
                "weekly" -> "Weekly plan"
                "payday" -> "Pay-period plan · from day ${data.payday}"
                else -> "Monthly plan"
            },
        ) {
            RoundAction(Icons.Outlined.Tune, "Budget period settings", onPeriodSettings)
        }
        if (data.budgetCycle == "monthly") MonthBar(month, onMonth)
        else
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                    .clip(CircleShape)
                    .background(CardHigh)
                    .border(1.dp, Hairline, CircleShape),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton({ anchor = period.start.minus(1, DateTimeUnit.DAY).toString() }, Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.ChevronLeft, "Previous budget period", Modifier.size(16.dp))
                }
                Text(period.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                IconButton({ anchor = period.end.toString() }, Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.ChevronRight, "Next budget period", Modifier.size(16.dp))
                }
            }
        Column(
            Modifier.padding(horizontal = 16.dp).padding(top = 12.dp, bottom = ScreenBottom),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Summary
            SurfaceCard(Modifier.reveal(0)) {
                val color = budgetColor(spent, total, Lime)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Ring(if (total > 0) spent.toFloat() / total else 0f, color, Modifier.size(104.dp), 10.dp) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(if (total > 0) "${(spent * 100 / total).coerceAtMost(999)}%" else "—", fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                            Text("used", fontSize = 11.sp, color = Muted)
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Spent", fontSize = 12.sp, color = Muted)
                        RollingAmount(spent, data.currency, Modifier.fillMaxWidth(), fontSize = 26.sp)
                        Text("of ${displayMoney(total, data.currency)} planned", fontSize = 13.sp, color = Muted)
                    }
                }
                if (total > 0) {
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatTile(
                            if (spent > total) "Over plan" else "Remaining",
                            displayMoney(abs(total - spent), data.currency),
                            Modifier.weight(1f),
                            valueColor = if (spent > total) ExpenseRed else TextPrimary,
                        )
                        if (isCurrent && daysLeft > 0 && spent < total)
                            StatTile("Safe per day", displayMoney((total - spent) / daysLeft, data.currency), Modifier.weight(1f), valueColor = Lime)
                        else StatTile("Categories", limits.size.toString(), Modifier.weight(1f))
                    }
                }
            }

            Column {
                SectionHeader("Categories", if (limits.isEmpty()) null else "Edit limits", { onSet(period.key) })
                Spacer(Modifier.height(6.dp))
                if (limits.isEmpty())
                    SurfaceCard {
                        EmptyState(
                            "No budget for this period",
                            "Set a limit for groceries, transport, or anything else and track it as you spend.",
                            Icons.Outlined.ReceiptLong,
                            action = "Create a budget",
                            onAction = { onSet(period.key) },
                        )
                        if (onCopyPrevious != null)
                            SecondaryButton("Use last month's limits", onCopyPrevious, Modifier.fillMaxWidth(), icon = Icons.Outlined.ContentCopy)
                    }
                else
                    SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
                        limits.entries.sortedByDescending { (c, l) -> data.periodSpending(period, c).toDouble() / l }.forEachIndexed { index, (category, limit) ->
                            if (index > 0) RowDivider(16.dp)
                            BudgetRow(data, category, data.periodSpending(period, category), limit) { onSet(period.key) }
                        }
                    }
            }

            if (unplanned.isNotEmpty())
                Column {
                    SectionHeader("Not budgeted")
                    Spacer(Modifier.height(6.dp))
                    SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
                        unplanned.entries.sortedByDescending { it.value }.forEachIndexed { i, (category, amount) ->
                            if (i > 0) RowDivider()
                            Row(
                                Modifier.fillMaxWidth().clickable { onCategory(category) }.padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CategoryMark(category)
                                Text(category, Modifier.weight(1f), fontSize = 14.sp)
                                AmountText(displayMoney(amount, data.currency), Modifier.widthIn(max = 130.dp), fontSize = 14.sp)
                            }
                        }
                    }
                }
        }
    }
}

@Composable
private fun BudgetRow(data: BudgetData, category: String, used: Long, limit: Long, onClick: () -> Unit) {
    val color = budgetColor(used, limit, Lime)
    Column(
        Modifier.fillMaxWidth()
            .testTag("budget-category-$category")
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CategoryMark(category)
            Column(Modifier.weight(1f)) {
                Text(category, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val usedText = displayMoney(used, data.currency)
                val limitText = displayMoney(limit, data.currency)
                if (usedText.length + limitText.length <= 26 && LocalDensity.current.fontScale < 1.3f)
                    AmountText(
                        "$usedText of $limitText",
                        Modifier.fillMaxWidth().testTag("budget-spent-$category"),
                        fontSize = 13.sp,
                        weight = FontWeight.Normal,
                        color = Muted,
                    )
                else {
                    // Long amounts get a line each so nothing is clipped at large text sizes.
                    AmountText(usedText, Modifier.fillMaxWidth().testTag("budget-spent-$category"), fontSize = 13.sp, weight = FontWeight.Normal, color = Muted, minFontSize = 7.sp)
                    AmountText("of $limitText", Modifier.fillMaxWidth(), fontSize = 12.sp, weight = FontWeight.Normal, color = Subtle, minFontSize = 7.sp)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                AmountText(
                    displayMoney(abs(limit - used), data.currency),
                    Modifier.widthIn(max = 120.dp),
                    fontSize = 14.sp,
                    color = if (used > limit) ExpenseRed else TextPrimary,
                )
                Text(if (used > limit) "over" else "left", fontSize = 11.sp, color = if (used > limit) ExpenseRed else Muted)
            }
        }
        Progress(used.toFloat() / limit, color = color)
    }
}

// ---------------------------------------------------------------------------------------------
// Insights
// ---------------------------------------------------------------------------------------------

@Composable
fun AnalyticsScreen(
    data: BudgetData,
    month: String,
    onEdit: (Entry) -> Unit,
    onAll: () -> Unit,
    onCategory: (String) -> Unit,
    onFees: () -> Unit = {},
    onMonth: (String) -> Unit = {},
    onTools: (String) -> Unit = {},
) {
    val totals = totals(data, month)
    val previous = totals(data, shiftMonth(month, -1))
    val expenses = data.index.month(month).filter { it.type == "expense" || (it.fee?.amount ?: 0) > 0 }
    val daily = dailyValues(data.index.month(month), month)
    val isCurrent = month == currentMonth()
    val elapsed = if (isCurrent) today().day else daily.size
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("analytics-scroll")) {
        ScreenHeader("Insights")
        MonthBar(month, onMonth)
        Column(
            Modifier.padding(horizontal = 16.dp).padding(top = 12.dp, bottom = ScreenBottom),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (today().day <= 10 && isCurrent) ReportTeaser(data, { onTools("Report") }, Modifier.reveal(0))
            SurfaceCard(Modifier.reveal(0)) {
                Text("Spending Overview", fontSize = 13.sp, color = Muted)
                RollingAmount(totals.spent, data.currency, Modifier.fillMaxWidth(), fontSize = 30.sp, tag = "analytics-total")
                if (previous.spent > 0) {
                    val change = ((totals.spent - previous.spent) * 100.0 / previous.spent).roundToInt()
                    Spacer(Modifier.height(6.dp))
                    Pill(
                        "${if (change > 0) "↑" else if (change < 0) "↓" else ""} ${abs(change)}% vs last month",
                        if (change > 0) ExpenseRed else IncomeGreen,
                    )
                }
                Spacer(Modifier.height(18.dp))
                val todayIndex = if (isCurrent) today().day - 1 else null
                DailyBars(daily, todayIndex, Modifier.fillMaxWidth().height(120.dp))
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth()) {
                    (0..4).map { (daily.lastIndex * it / 4.0).roundToInt() + 1 }.forEachIndexed { index, day ->
                        Text(
                            day.toString(),
                            Modifier.weight(1f).testTag("chart-day-$index"),
                            fontSize = 11.sp,
                            color = Subtle,
                            textAlign =
                                when (index) {
                                    0 -> TextAlign.Start
                                    4 -> TextAlign.End
                                    else -> TextAlign.Center
                                },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Daily average", displayMoney(if (elapsed > 0) totals.spent / elapsed else 0, data.currency), Modifier.weight(1f))
                    if (isCurrent && elapsed in 1 until daily.size && totals.spent > 0)
                        StatTile("Projected", displayMoney(totals.spent * daily.size / elapsed, data.currency), Modifier.weight(1f))
                    else StatTile("Last month", displayMoney(previous.spent, data.currency), Modifier.weight(1f))
                }
            }

            if (isCurrent) ForecastCard(data, Modifier.reveal(1)) { onTools("Payments") }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val net = totals.income - totals.spent
                StatTile("Income", displayMoney(totals.income, data.currency), Modifier.weight(1f), Icons.Outlined.SouthWest, IncomeGreen)
                StatTile(
                    "Net this month",
                    displayMoney(net, data.currency),
                    Modifier.weight(1f),
                    Icons.Outlined.Sparkle,
                    Lime,
                    valueColor = if (net < 0) ExpenseRed else IncomeGreen,
                )
            }
            if (totals.income > 0)
                Text(
                    "${(totals.spent * 100.0 / totals.income).roundToInt()}% of income spent" +
                        if (totals.income > totals.spent) " · you kept ${((totals.income - totals.spent) * 100.0 / totals.income).roundToInt()}%" else "",
                    Modifier.padding(horizontal = 6.dp),
                    fontSize = 12.sp,
                    color = Muted,
                )

            if (expenses.isNotEmpty()) {
                val shares =
                    data.allCategories()
                        .map { it to (totals.byCategory[it] ?: 0L) }
                        .filter { it.second > 0 }
                        .sortedByDescending { it.second }
                Column {
                    SectionHeader("Where it went")
                    Spacer(Modifier.height(6.dp))
                    SurfaceCard(padding = PaddingValues(top = 18.dp, bottom = 4.dp)) {
                        Donut(
                            shares.map { categoryColor(it.first) to it.second },
                            Modifier.size(150.dp).align(Alignment.CenterHorizontally),
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("${shares.size} categories", fontSize = 11.sp, color = Muted)
                                AmountText(displayMoney(totals.spent, data.currency), Modifier.widthIn(max = 104.dp), fontSize = 15.sp)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        shares.forEachIndexed { i, (category, amount) ->
                            if (i > 0) RowDivider()
                            Row(
                                Modifier.fillMaxWidth()
                                    .testTag("analytics-category-$category")
                                    .clickable(role = Role.Button) { onCategory(category) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CategoryMark(category)
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row {
                                        Text(category, Modifier.weight(1f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        AmountText(displayMoney(amount, data.currency), Modifier.widthIn(max = 130.dp), fontSize = 14.sp)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Progress(amount.toFloat() / totals.spent, Modifier.weight(1f), categoryColor(category), 4.dp)
                                        Text(
                                            "${(amount * 100.0 / totals.spent).roundToInt()}%",
                                            Modifier.width(44.dp),
                                            fontSize = 12.sp,
                                            color = Muted,
                                            textAlign = TextAlign.End,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SpendingCalendar(data, month, onEdit)
            TrendsCard(data, month)
            val feeRows = data.index.month(month).filter { it.fee != null }
            if (feeRows.isNotEmpty() || data.currency == "KES")
                SurfaceCard(onClick = onFees) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        IconBadge(Icons.Outlined.ReceiptLong, Orange)
                        Column(Modifier.weight(1f)) {
                            Text("Transaction fees", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                "${feeRows.size} with fees · ${feeRows.count { it.fee?.confirmed == false }} estimated",
                                fontSize = 12.sp,
                                color = Muted,
                            )
                        }
                        AmountText(displayMoney(feeRows.sumOf { it.fee?.amount ?: 0L }, data.currency), Modifier.widthIn(max = 120.dp), fontSize = 15.sp, color = ExpenseRed)
                    }
                }

            Column(Modifier.testTag("analytics-recent")) {
                SectionHeader("Largest expenses", "See all", onAll)
                Spacer(Modifier.height(6.dp))
                SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
                    if (expenses.isEmpty())
                        EmptyState("Nothing to analyse yet", "Add expenses to reveal your spending patterns.", Icons.Outlined.BarChart)
                    else EntryRows(expenses.sortedByDescending { it.amount + (it.fee?.amount ?: 0L) }.take(5), data.currency, onEdit)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// More
// ---------------------------------------------------------------------------------------------

@Composable
fun MoreScreen(data: BudgetData, onOpen: (String) -> Unit, showWidget: Boolean = false) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("settings-scroll")) {
        ScreenHeader("More")
        Column(
            Modifier.padding(horizontal = 16.dp).padding(top = 8.dp, bottom = ScreenBottom),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SurfaceCard(onClick = { onOpen("Profile") }, modifier = Modifier.testTag("settings-profile")) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.size(52.dp).clip(CircleShape).background(Lime.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
                        Text(data.name.take(1).uppercase(), fontSize = 20.sp, color = Lime, fontWeight = FontWeight.SemiBold)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(data.name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${data.currency} · ${data.transactions.size} transactions", fontSize = 12.sp, color = Muted)
                    }
                    Text("Edit", fontSize = 13.sp, color = Lime, fontWeight = FontWeight.SemiBold)
                }
            }
            GroupLabel("Money")
            SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
                NavRow(Icons.Outlined.Bank, "Accounts", "${data.accounts.count { !it.archived }} active · balances & transfers") { onOpen("Accounts") }
                RowDivider()
                NavRow(Icons.Outlined.Repeat, "Bills & recurring", if (data.recurring.isEmpty()) "Rent, subscriptions, salary" else "${data.recurring.count { it.active }} scheduled") { onOpen("Payments") }
                RowDivider()
                NavRow(Icons.Outlined.Target, "Savings goals", if (data.goals.isEmpty()) "Save towards something" else "${data.goals.size} goals") { onOpen("Goals") }
                RowDivider()
                NavRow(
                    Icons.Outlined.Bank,
                    "Debts & loans",
                    remember(data.debts) { data.debtSummary() }.let { s -> if (data.debts.isEmpty()) "Money lent or borrowed" else "${tr("Owed to you")} ${displayMoney(s.owedToMe, data.currency)} · ${tr("you owe")} ${displayMoney(s.iOwe, data.currency)}" },
                ) { onOpen("Debts") }
                RowDivider()
                NavRow(Icons.Outlined.Tag, "Categories", "Rename, reorder, archive") { onOpen("Categories") }
            }
            GroupLabel("Insights")
            SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
                val alerts = remember(data) { data.alerts().size }
                NavRow(Icons.Outlined.NotificationsNone, "Alerts", if (alerts == 0) "All clear" else "$alerts need attention") { onOpen("Alerts") }
                RowDivider()
                NavRow(Icons.Outlined.ReceiptLong, "Transaction fees", "M-Pesa and other fees by type") { onOpen("Fees") }
                RowDivider()
                NavRow(Icons.Outlined.Sparkle, "Monthly report", "${monthLabel(shiftMonth(currentMonth(), -1))} in review") { onOpen("Report") }
                RowDivider()
                NavRow(Icons.Outlined.Calculate, "Calculators", "Loans, can I afford it?, split a bill") { onOpen("Calculators") }
            }
            GroupLabel("Preferences")
            SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
                NavRow(
                    Icons.Outlined.Palette,
                    "Appearance",
                    when (data.theme) { "light" -> "Light"; "system" -> "Follows your phone"; else -> "Dark" } + " · accent color",
                ) { onOpen("Appearance") }
                RowDivider()
                NavRow(Icons.Outlined.Note, "Language · Lugha", if (data.language == "sw") "Kiswahili" else "English") { onOpen("Language") }
                RowDivider()
                NavRow(
                    Icons.Outlined.CalendarMonth,
                    "Budget period",
                    when (data.budgetCycle) {
                        "weekly" -> "Weekly"
                        "payday" -> "Payday · day ${data.payday}"
                        else -> "Monthly"
                    } + if (data.rollover) " · rollover on" else "",
                ) { onOpen("Period") }
                RowDivider()
                NavRow(Icons.Outlined.Shield, "Privacy & security", "App lock, hidden balances, reminders") { onOpen("Preferences") }
                if (showWidget) {
                    RowDivider()
                    NavRow(Icons.Outlined.GridView, "Quick-entry widget", "Add an expense shortcut to your home screen") { onOpen("Widget") }
                }
            }
            GroupLabel("Data")
            SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
                NavRow(
                    Icons.Outlined.Cloud,
                    "Backup & restore",
                    data.lastBackupDate?.let { "Last backup ${friendlyDate(it)}" } ?: "Export, import, CSV",
                ) { onOpen("Data") }
                RowDivider()
                NavRow(Icons.Outlined.Bookmark, "Templates", if (data.templates.isEmpty()) "Reuse common transactions" else "${data.templates.size} saved") { onOpen("Templates") }
                RowDivider()
                NavRow(Icons.Outlined.History, "Recently deleted", if (data.deleted.isEmpty()) "Nothing deleted" else "${data.deleted.size} recoverable") { onOpen("Deleted") }
                RowDivider()
                NavRow(
                    Icons.Outlined.Sparkle,
                    if (data.sampleMode) "Exit sample data" else "Sample data",
                    if (data.sampleMode) "Bring back your real ledger" else "Swap in a detailed sample balance to test with",
                    Orange,
                ) { onOpen("Sample") }
                RowDivider()
                NavRow(Icons.Outlined.Info, "Diagnostics", "Error log you can export") { onOpen("Diagnostics") }
            }
            SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
                NavRow(Icons.Outlined.DeleteOutline, "Reset all data", "Erase this ledger from the device", ExpenseRed, ExpenseRed) { onOpen("Reset") }
            }
            Text(
                "Verdant Budget 4.0 · stored privately on this device",
                fontSize = 11.sp,
                color = Subtle,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().testTag("settings-footer").padding(vertical = 12.dp),
            )
        }
    }
}


/** Eye button whose icon turns over as balances hide or reveal. */
@Composable
private fun PrivacyToggle(hidden: Boolean, onToggle: () -> Unit) {
    val reduced = LocalReducedMotion.current
    val haptic = LocalHaptic.current
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        Modifier.pressScale(interaction)
            .size(44.dp)
            .clip(CircleShape)
            .background(CardHigh)
            .border(1.dp, Hairline, CircleShape)
            .clickable(interaction, LocalIndication.current, role = Role.Button) {
                haptic()
                onToggle()
            }
            .semantics { contentDescription = if (hidden) "Show balances" else "Hide balances" },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            hidden,
            transitionSpec = {
                if (reduced) EnterTransition.None togetherWith ExitTransition.None
                else
                    (fadeIn(tween(220, 60)) + scaleIn(spring(.55f, 420f), initialScale = .6f)) togetherWith
                        (fadeOut(tween(120)) + scaleOut(tween(160), targetScale = .6f))
            },
            label = "Privacy icon",
        ) { isHidden ->
            Icon(
                if (isHidden) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                null,
                Modifier.size(20.dp),
                if (isHidden) Lime else TextPrimary,
            )
        }
    }
}
