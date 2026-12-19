package com.centiox.verdant

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlinx.datetime.*

class PlatformServices(
    val supportsLock: Boolean = false,
    val authenticate: ((Boolean) -> Unit) -> Unit = { it(false) },
    val update: (BudgetData) -> Unit = {},
    val haptic: () -> Unit = {},
    val pinWidget: (() -> Unit)? = null,
    val saveDraft: ((EntryDraft?) -> Unit)? = null,
    val openNotificationSettings: (() -> Unit)? = null,
    /** True on Android, where M-Pesa confirmations can be read from SMS. */
    val smsSupported: Boolean = false,
    val requestSmsAccess: ((Boolean) -> Unit) -> Unit = { it(false) },
    /** Reads the inbox and records any new M-Pesa messages. */
    val scanMpesaInbox: (suspend () -> Unit)? = null,
    /** Picks a receipt photo and stores it privately; returns its id. */
    val pickPhoto: (((String?) -> Unit) -> Unit)? = null,
    val loadPhoto: (suspend (String) -> ByteArray?)? = null,
    val deletePhoto: (String) -> Unit = {},
    /** Renders and saves a PDF statement. */
    val exportPdf: ((StatementDoc) -> Unit)? = null,
    /** Picks an M-Pesa statement (PDF or CSV) and returns its text. */
    val importStatement: (((String?) -> Unit) -> Unit)? = null,
    val name: String = "Desktop",
)

val LocalPlatform = androidx.compose.runtime.staticCompositionLocalOf { PlatformServices() }

@Composable
fun ToolRow(
    title: String,
    description: String,
    action: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    SurfaceCard(onClick = action, padding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                if (description.isNotEmpty()) Text(description, fontSize = 12.sp, color = Muted, lineHeight = 17.sp)
            }
            if (action != null) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), Subtle)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.height(2.dp))
            content()
        }
    }
}

@Composable
fun Field(label: String, value: String, change: (String) -> Unit, tag: String = "") {
    OutlinedTextField(
        value,
        { change(it.take(1000)) },
        Modifier.fillMaxWidth().testTag(tag.ifEmpty { "field-$label" }),
        label = { Text(label) },
        singleLine = true,
    )
}

@Composable
fun ToggleRow(label: String, detail: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 58.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 14.sp)
            Text(detail, fontSize = 12.sp, color = Muted, lineHeight = 17.sp)
        }
        Switch(value, change, modifier = Modifier.testTag("toggle-$label"))
    }
}

@Composable
fun Editor(
    title: String,
    onDismiss: () -> Unit,
    onSave: suspend () -> Unit,
    saveLabel: String = "Save",
    content: @Composable ColumnScope.() -> Unit,
) {
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope { kotlinx.coroutines.Dispatchers.Main.immediate }
    val sheetState = rememberSheetController()
    SheetOverlay({ if (!busy) onDismiss() }, Card, sheetState, !busy) {
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                IconButton({
                    if (!busy) scope.launch { finishSheet({ sheetState.hide() }, onDismiss) }
                }) {
                    Icon(Icons.Outlined.Close, "Close editor")
                }
            }
            content()
            if (error != null)
                Text(
                    error!!,
                    color = ErrorColor,
                    fontSize = 12.sp,
                    modifier = Modifier.testTag("tool-error"),
                )
            PrimaryButton(
                if (busy) "Saving…" else saveLabel,
                {
                    if (!busy) {
                        busy = true
                        scope.launch {
                            try {
                                onSave()
                                finishSheet({ sheetState.hide() }, onDismiss)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                error = e.message ?: "Could not save."
                            } finally {
                                busy = false
                            }
                        }
                    }
                },
                enabled = !busy,
            )
        }
    }
}

val planningTitles =
    mapOf(
        "Alerts" to "Alerts",
        "Accounts" to "Accounts",
        "Categories" to "Categories",
        "Payments" to "Bills & recurring",
        "Goals" to "Savings goals",
        "Fees" to "Transaction fees",
        "FeeRates" to "M-Pesa fee rates",
        "Sms" to "M-Pesa SMS",
        "Data" to "Backup & restore",
        "Tools" to "Backup & restore",
        "Appearance" to "Appearance",
        "Templates" to "Templates",
        "Deleted" to "Recently deleted",
        "Review" to "Categorise payments",
        "Debts" to "Debts & loans",
        "Report" to "Monthly report",
        "Calculators" to "Calculators",
        "Diagnostics" to "Diagnostics",
    )

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanningScreen(
    initial: String,
    data: BudgetData,
    update: suspend ((BudgetData) -> BudgetData) -> Unit,
    onClose: () -> Unit,
    onNew: (Entry) -> Unit,
    onExport: (String) -> Unit,
    onImportCsv: () -> Unit,
    onProtectedExport: () -> Unit,
    onRestore: () -> Unit,
    platform: PlatformServices,
    onBackup: () -> Unit = { onExport(encodeBackup(data)) },
    onMessage: (String) -> Unit = {},
    onImportStatement: (() -> Unit)? = null,
    onSample: (() -> Unit)? = null,
    onCategory: (String) -> Unit = {},
) {
    var statementEditor by remember { mutableStateOf(false) }
    val start = if (initial == "Tools") "Data" else initial
    var tab by rememberSaveable(start) { mutableStateOf(start) }
    var editor by rememberSaveable { mutableStateOf<String?>(null) }
    var entity by rememberSaveable { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope { kotlinx.coroutines.Dispatchers.Main.immediate }
    fun act(operation: suspend () -> Unit) {
        scope.launch {
            try {
                operation()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = e.message ?: "Could not complete that action."
            }
        }
    }
    fun edit(kind: String, id: String? = null) {
        entity = id
        editor = kind
    }
    fun back() = if (tab != start) tab = start else onClose()
    val contentScroll = rememberSaveable(tab, saver = ScrollState.Saver) { ScrollState(0) }
    Column(
        Modifier.fillMaxSize()
            .background(Canvas)
            .pointerInput(Unit) { detectTapGestures {} }
            .testTag("planning-screen")
    ) {
        DetailHeader(planningTitles[tab] ?: tab, ::back, "Close tools")
        Column(
            Modifier.weight(1f)
                .verticalScroll(contentScroll)
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (message != null)
                SurfaceCard(color = ExpenseRed.copy(alpha = .1f)) {
                    Text(message!!, color = ErrorColor, fontSize = 13.sp)
                    TextButton({ message = null }) { Text("Dismiss") }
                }
            when (tab) {
                "Alerts" -> {
                    val alerts = data.alerts()
                    if (alerts.isEmpty())
                        SurfaceCard { EmptyState("All clear", "There are no budget or payment alerts right now.", Icons.Outlined.Check) }
                    alerts.forEach { (title, detail) ->
                        SurfaceCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                IconBadge(Icons.Outlined.NotificationsNone, if ("over" in title) ExpenseRed else Orange)
                                Column(Modifier.weight(1f)) {
                                    Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text(detail, fontSize = 12.sp, color = Muted)
                                }
                            }
                        }
                    }
                    SecondaryButton("View bills & recurring", { tab = "Payments" }, Modifier.fillMaxWidth(), icon = Icons.Outlined.Repeat)
                }
                "Accounts" -> {
                    val active = data.accounts.filter { !it.archived }
                    SurfaceCard {
                        Text("Net worth across accounts", fontSize = 12.sp, color = Muted)
                        AmountText(displayMoney(data.accounts.sumOf { data.accountBalance(it.id) }, data.currency), Modifier.fillMaxWidth(), fontSize = 28.sp)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PrimaryButton("Add account", { edit("account") }, Modifier.weight(1f))
                            SecondaryButton(
                                "Transfer",
                                {
                                    onNew(Entry(title = "Transfer", amount = 0, type = "transfer", category = "Other", date = today().toString()))
                                },
                                Modifier.weight(1f),
                                enabled = active.size > 1,
                            )
                        }
                    }
                    data.accounts.sortedBy { it.archived }.forEach { account ->
                        SurfaceCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                IconBadge(
                                    when (account.kind) {
                                        "Cash" -> Icons.Outlined.Payments
                                        "M-Pesa" -> Icons.Outlined.SwapHoriz
                                        "Savings" -> Icons.Outlined.Target
                                        else -> Icons.Outlined.Bank
                                    },
                                    if (account.archived) Subtle else Lime,
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(account.name + if (account.archived) " · archived" else "", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${account.kind} · ${data.transactions.count { it.accountId == account.id || it.targetAccountId == account.id }} transactions",
                                        fontSize = 12.sp,
                                        color = Muted,
                                    )
                                }
                                AmountText(displayMoney(data.accountBalance(account.id), data.currency), Modifier.widthIn(max = 140.dp), fontSize = 16.sp)
                            }
                            val drift = if (account.id == data.mpesaAccount()?.id) data.mpesaDrift() else null
                            if (drift != null && data.mpesaReportedOn != null)
                                Column(
                                    Modifier.padding(top = 10.dp)
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (drift == 0L) IncomeGreen.copy(alpha = .08f) else Orange.copy(alpha = .1f))
                                        .padding(12.dp)
                                        .testTag("mpesa-balance-check"),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        if (drift == 0L) "Matches your last M-Pesa message (${friendlyDate(data.mpesaReportedOn)})"
                                        else "Your M-Pesa message on ${friendlyDate(data.mpesaReportedOn)} says ${displayMoney(data.mpesaReported ?: 0, data.currency)} — ${displayMoney(kotlin.math.abs(drift), data.currency)} ${if (drift > 0) "more" else "less"} than here.",
                                        fontSize = 12.sp,
                                        color = if (drift == 0L) IncomeGreen else Orange,
                                    )
                                    if (drift != 0L)
                                        TextButton(
                                            {
                                                act {
                                                    update { d ->
                                                        d.copy(accounts = d.accounts.map { if (it.id == account.id) it.copy(openingBalance = (it.openingBalance + (d.mpesaDrift() ?: 0)).coerceIn(-MAX_AMOUNT, MAX_AMOUNT)) else it })
                                                    }
                                                }
                                            },
                                            contentPadding = PaddingValues(0.dp),
                                        ) {
                                            Text("Match M-Pesa balance", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                }
                            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp)) {
                                TextButton({ edit("account", account.id) }) { Text("Edit") }
                                TextButton({ edit("reconcile", account.id) }) { Text("Reconcile") }
                                TextButton({
                                    act {
                                        update { d ->
                                            d.copy(accounts = d.accounts.map { if (it.id == account.id) it.copy(archived = !it.archived) else it })
                                        }
                                    }
                                }) {
                                    Text(if (account.archived) "Restore" else "Archive")
                                }
                            }
                        }
                    }
                }
                "Categories" -> {
                    PrimaryButton("Add category", { edit("category") }, icon = Icons.Outlined.Add)
                    SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
                        data.allCategories().forEachIndexed { index, name ->
                            if (index > 0) RowDivider()
                            val setting = data.categorySettings.find { it.name == name }
                            val archived = setting?.archived == true
                            Row(
                                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CategoryMark(name, 38.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(name + if (archived) " · archived" else "", fontSize = 14.sp, color = if (archived) Muted else TextPrimary)
                                    Text(
                                        "${data.transactions.count { e -> e.category == name || e.splits.any { it.category == name } }} transactions",
                                        fontSize = 12.sp,
                                        color = Muted,
                                    )
                                }
                                IconButton({
                                    act {
                                        update { d ->
                                            val all =
                                                d.allCategories()
                                                    .map { c -> d.categorySettings.find { it.name == c } ?: CategorySetting(c, if (c in categories) c else "Other") }
                                                    .toMutableList()
                                            val i = all.indexOfFirst { it.name == name }
                                            if (i > 0) all.add(i - 1, all.removeAt(i))
                                            d.copy(categorySettings = all)
                                        }
                                    }
                                }, Modifier.size(40.dp)) {
                                    Icon(Icons.Outlined.ExpandMore, "Move $name up", Modifier.size(18.dp).graphicsLayer { rotationZ = 180f }, Muted)
                                }
                                TextButton({ edit("category", name) }) { Text("Edit") }
                                TextButton({
                                    act {
                                        update { d ->
                                            val old = d.categorySettings.find { it.name == name } ?: CategorySetting(name, if (name in categories) name else "Other")
                                            d.copy(categorySettings = d.categorySettings.filterNot { it.name == name } + old.copy(archived = !old.archived))
                                        }
                                    }
                                }) {
                                    Text(if (archived) "Restore" else "Archive")
                                }
                            }
                        }
                    }
                }
                "Payments" -> {
                    BillSuggestions(data, update, ::act)
                    PrimaryButton("Add bill or income", { edit("recurring") }, icon = Icons.Outlined.Add)
                    Text(
                        "Scheduled items don't change your balance until you mark them paid.",
                        Modifier.padding(horizontal = 4.dp),
                        fontSize = 12.sp,
                        color = Muted,
                    )
                    if (data.recurring.isEmpty())
                        SurfaceCard { EmptyState("Plan the predictable", "Add your rent, subscriptions, salary, or another repeating payment.", Icons.Outlined.Repeat) }
                    data.recurring.sortedBy { it.nextDate }.forEach { payment ->
                        val due = payment.active && payment.nextDate <= today().toString()
                        SurfaceCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                IconBadge(Icons.Outlined.Repeat, if (!payment.active) Subtle else if (payment.type == "income") IncomeGreen else categoryColor(payment.category))
                                Column(Modifier.weight(1f)) {
                                    Text(payment.title + if (!payment.active) " · paused" else "", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${dueLabel(payment.nextDate)} · ${payment.frequency}",
                                        fontSize = 12.sp,
                                        color = if (due) Orange else Muted,
                                    )
                                }
                                AmountText(
                                    displayMoney(payment.amount, data.currency),
                                    Modifier.widthIn(max = 130.dp),
                                    fontSize = 15.sp,
                                    color = if (payment.type == "income") IncomeGreen else TextPrimary,
                                )
                            }
                            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp)) {
                                if (due)
                                    TextButton({ act { update { it.payScheduled(payment.id) } } }) {
                                        Text(if (payment.type == "income") "Record received" else "Mark paid")
                                    }
                                TextButton({ edit("recurring", payment.id) }) { Text("Edit") }
                                TextButton({
                                    act {
                                        update { d -> d.copy(recurring = d.recurring.map { if (it.id == payment.id) it.copy(active = !it.active) else it }) }
                                    }
                                }) {
                                    Text(if (payment.active) "Pause" else "Resume")
                                }
                            }
                        }
                    }
                }
                "Goals" -> {
                    PrimaryButton("Create savings goal", { edit("goal") }, icon = Icons.Outlined.Add)
                    Text(
                        "Goals track money you set aside. Contributions don't create expenses or move money between accounts.",
                        Modifier.padding(horizontal = 4.dp),
                        fontSize = 12.sp,
                        color = Muted,
                    )
                    if (data.goals.isEmpty())
                        SurfaceCard { EmptyState("Save for what matters", "An emergency fund, a trip, a new phone — set a target and track it.", Icons.Outlined.Target) }
                    data.goals.forEach { goal ->
                        val saved = goal.contributions.sumOf { it.amount }
                        SurfaceCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Ring(saved.toFloat() / goal.target, if (saved >= goal.target) IncomeGreen else Lime, Modifier.size(64.dp), 7.dp) {
                                    Text("${(saved * 100 / goal.target).coerceAtMost(999)}%", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(goal.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    AmountText("${displayMoney(saved, data.currency)} of ${displayMoney(goal.target, data.currency)}", Modifier.fillMaxWidth(), fontSize = 13.sp, weight = FontWeight.Normal, color = Muted)
                                    goal.dueDate?.let { due ->
                                        val remaining = (goal.target - saved).coerceAtLeast(0)
                                        val months = ((daysBetween(today().toString(), due).coerceAtLeast(1) + 29) / 30).coerceAtLeast(1)
                                        Text(
                                            if (remaining == 0L) "Goal reached"
                                            else if (due < today().toString()) "Deadline passed · ${displayMoney(remaining, data.currency)} to go"
                                            else "${displayMoney((remaining + months - 1) / months, data.currency)}/month until ${friendlyDate(due)}",
                                            fontSize = 12.sp,
                                            color = if (remaining == 0L) IncomeGreen else Lime,
                                        )
                                    }
                                }
                            }
                            Row(Modifier.padding(top = 6.dp)) {
                                TextButton({ edit("contribute", goal.id) }) { Text("Add money") }
                                TextButton({ edit("goal", goal.id) }) { Text("Edit goal") }
                            }
                            goal.contributions.takeLast(5).reversed().forEach { c ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("${friendlyDate(c.date)} · ${displayMoney(c.amount, data.currency)}", Modifier.weight(1f), fontSize = 12.sp, color = Muted)
                                    TextButton({
                                        act {
                                            update { d ->
                                                d.copy(goals = d.goals.map { if (it.id == goal.id) it.copy(contributions = it.contributions.filterNot { old -> old.id == c.id }) else it })
                                            }
                                        }
                                    }) {
                                        Text("Remove", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
                "Fees" -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SecondaryButton("Fee rates", { tab = "FeeRates" }, Modifier.weight(1f), icon = Icons.Outlined.Tune)
                        SecondaryButton("SMS import", { tab = "Sms" }, Modifier.weight(1f), icon = Icons.Outlined.Note)
                    }
                    FeeReport(data, onExport)
                }
                "Review" -> ReviewPage(data, update, ::act)
                "Debts" -> DebtsPage(data, update, ::act)
                "Report" -> ReportPage(data, onCategory)
                "Calculators" -> CalculatorsPage(data, onNew)
                "Diagnostics" -> DiagnosticsPage(data, platform, onExport)
                "FeeRates" -> FeeRatesPage(data, update, ::act)
                "Sms" -> SmsPage(data, update, platform, onMessage, ::act, onImportStatement)
                "Appearance" -> {
                    SurfaceCard { ThemePicker(data) { theme -> act { update { it.copy(theme = theme) } } } }
                    SurfaceCard {
                        AppearancePanel(data, false) { hex, moving ->
                            act { update { it.copy(backgroundColor = hex, animateBackground = moving) } }
                        }
                    }
                }
                "Data" -> {
                    SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
                        NavRow(Icons.Outlined.FileDownload, "Export backup", data.lastBackupDate?.let { "Last backup ${friendlyDate(it)}" } ?: "Full JSON copy of everything", onClick = onBackup)
                        RowDivider()
                        NavRow(Icons.Outlined.Shield, "Protected backup", "Password-encrypted portable copy", onClick = onProtectedExport)
                        RowDivider()
                        NavRow(Icons.Outlined.FileUpload, "Restore a backup", "Preview before replacing your ledger", onClick = onRestore)
                    }
                    GroupLabel("Spreadsheets")
                    SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
                        NavRow(Icons.Outlined.FileDownload, "CSV export", "All transactions for Excel or Sheets") { onExport(exportCsv(data)) }
                        RowDivider()
                        NavRow(Icons.Outlined.FileUpload, "CSV import", "Map columns and review duplicates", onClick = onImportCsv)
                    }
                    GroupLabel("M-Pesa & statements")
                    SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
                        if (onImportStatement != null) {
                            NavRow(Icons.Outlined.FileUpload, "Import M-Pesa statement", "PDF or CSV from the M-Pesa app — fills in past months", onClick = onImportStatement)
                            RowDivider()
                        }
                        NavRow(Icons.Outlined.ReceiptLong, "PDF statement", if (platform.exportPdf != null) "A month's statement to share or print" else "Available in the Android app") {
                            if (platform.exportPdf != null) statementEditor = true
                        }
                    }
                    if (onSample != null) {
                        GroupLabel("Testing")
                        SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
                            NavRow(Icons.Outlined.Sparkle, if (data.sampleMode) "Exit sample data" else "Sample data", if (data.sampleMode) "Bring back your real ledger" else "Try every feature with a detailed sample balance", Orange, onClick = onSample)
                        }
                    }
                    Text(
                        "Backups contain readable financial records unless protected. Keep them somewhere private.",
                        Modifier.padding(horizontal = 4.dp),
                        fontSize = 12.sp,
                        color = Muted,
                    )
                }
                "Templates" -> {
                    Text("Save any transaction as a template from its edit screen, then reuse it here.", Modifier.padding(horizontal = 4.dp), fontSize = 12.sp, color = Muted)
                    if (data.templates.isEmpty())
                        SurfaceCard { EmptyState("No templates yet", "Open a transaction and choose Save as template.", Icons.Outlined.Bookmark) }
                    data.templates.forEach { template ->
                        SurfaceCard {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                CategoryMark(template.entry.category)
                                Column(Modifier.weight(1f)) {
                                    Text(template.name, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    Text("${displayMoney(template.entry.amount, data.currency)} · ${template.entry.category}", fontSize = 12.sp, color = Muted)
                                }
                            }
                            Row(Modifier.padding(top = 6.dp)) {
                                TextButton({ onNew(template.entry.copy(id = newId(), date = today().toString(), cleared = false)) }) { Text("Use template") }
                                TextButton({ act { update { d -> d.copy(templates = d.templates.filterNot { it.id == template.id }) } } }) { Text("Remove") }
                            }
                        }
                    }
                }
                "Deleted" -> {
                    Text("Kept for 30 days, up to the 200 most recent entries.", Modifier.padding(horizontal = 4.dp), fontSize = 12.sp, color = Muted)
                    if (data.deleted.isEmpty())
                        SurfaceCard { EmptyState("Nothing here", "Deleted transactions appear here so you can bring them back.", Icons.Outlined.History) }
                    else
                        SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
                            data.deleted.asReversed().take(50).forEachIndexed { i, deleted ->
                                if (i > 0) RowDivider()
                                Row(
                                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CategoryMark(deleted.entry.category, 38.dp)
                                    Column(Modifier.weight(1f)) {
                                        Text(deleted.entry.title, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${displayMoney(deleted.entry.amount, data.currency)} · deleted ${friendlyDate(deleted.deletedOn)}", fontSize = 12.sp, color = Muted)
                                    }
                                    TextButton({ act { update { it.undoDelete(setOf(deleted.entry.id)) } } }) { Text("Restore") }
                                }
                            }
                        }
                }
            }
        }
    }
    if (statementEditor)
        StatementEditor(data, { statementEditor = false }) { doc -> platform.exportPdf?.invoke(doc) }
    when (editor) {
        "account",
        "reconcile" -> AccountEditor(data, entity, editor == "reconcile", { editor = null }, update)
        "category" -> CategoryEditor(data, entity, { editor = null }, update)
        "recurring" -> RecurringEditor(data, entity, { editor = null }, update)
        "goal",
        "contribute" -> GoalEditor(data, entity, editor == "contribute", { editor = null }, update)
        "period" -> PeriodEditor(data, { editor = null }, update)
        "preferences" -> PreferencesEditor(data, platform, { editor = null }, update)
    }
}

@Composable
private fun FeeRatesPage(
    data: BudgetData,
    update: suspend ((BudgetData) -> BudgetData) -> Unit,
    act: (suspend () -> Unit) -> Unit,
) {
    var kind by rememberSaveable { mutableStateOf(tariffKinds.first()) }
    var editing by remember { mutableStateOf<TariffBand?>(null) }
    var adding by remember { mutableStateOf(false) }
    val edited = data.customTariff.any { it.kind == kind }
    val bands = data.effectiveTariff().filter { it.kind == kind }.sortedBy { it.minimum }
    SurfaceCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconBadge(Icons.Outlined.ReceiptLong, Lime)
            Column(Modifier.weight(1f)) {
                Text("Charges applied automatically", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "New KES transactions add the matching fee from these tables. When Safaricom changes its tariff, edit a band here — past records keep the fee they were saved with.",
                    fontSize = 12.sp,
                    color = Muted,
                    lineHeight = 17.sp,
                )
            }
        }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tariffKinds.forEach { k ->
            FilterChip(kind == k, { kind = k }, { Text(k, fontSize = 13.sp) })
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
        Text(kind, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Pill(if (edited) "Edited" else "Safaricom rates", if (edited) Orange else Lime)
    }
    SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("Amount (KES)", Modifier.weight(1f), fontSize = 12.sp, color = Subtle)
            Text("Fee", fontSize = 12.sp, color = Subtle)
        }
        bands.forEachIndexed { i, band ->
            RowDivider(16.dp)
            Row(
                Modifier.fillMaxWidth()
                    .clickable { editing = band }
                    .padding(horizontal = 16.dp, vertical = 13.dp)
                    .testTag("fee-band-$i"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${grouped(band.minimum)} – ${grouped(band.maximum)}", Modifier.weight(1f), fontSize = 14.sp)
                Text(if (band.fee == 0L) "Free" else "KES ${grouped(band.fee)}", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (band.fee == 0L) IncomeGreen else TextPrimary)
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Outlined.ChevronRight, null, Modifier.size(14.dp), Subtle)
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SecondaryButton("Add band", { adding = true }, Modifier.weight(1f), icon = Icons.Outlined.Add)
        if (edited)
            SecondaryButton(
                "Reset to Safaricom",
                { act { update { d -> d.copy(customTariff = d.customTariff.filterNot { it.kind == kind }) } } },
                Modifier.weight(1f),
                tint = Orange,
            )
    }
    Text(
        "Default rates: Safaricom consumer tariff as published for 2026 (sending free up to KES 100, capped at KES 108). " +
            "Messages from M-Pesa always use the exact charge Safaricom reports.",
        Modifier.padding(horizontal = 4.dp),
        fontSize = 12.sp,
        color = Muted,
        lineHeight = 17.sp,
    )
    val target = editing
    if (target != null || adding)
        FeeBandEditor(
            kind,
            target,
            { editing = null; adding = false },
        ) { replacement ->
            update { d ->
                val current = d.effectiveTariff().filter { it.kind == kind }
                val next =
                    (if (target == null) current else current.filterNot { it == target }) + listOfNotNull(replacement)
                validateTariff(next)
                d.copy(customTariff = d.customTariff.filterNot { it.kind == kind } + next.sortedBy { it.minimum })
            }
        }
}

private fun grouped(value: Long) = value.toString().reversed().chunked(3).joinToString(",").reversed()

@Composable
private fun FeeBandEditor(
    kind: String,
    band: TariffBand?,
    dismiss: () -> Unit,
    save: suspend (TariffBand?) -> Unit,
) {
    var min by rememberSaveable { mutableStateOf(band?.minimum?.toString().orEmpty()) }
    var max by rememberSaveable { mutableStateOf(band?.maximum?.toString().orEmpty()) }
    var fee by rememberSaveable { mutableStateOf(band?.fee?.toString().orEmpty()) }
    var remove by remember { mutableStateOf(false) }
    Editor(
        if (band == null) "New fee band" else "Edit fee band",
        dismiss,
        {
            if (remove) save(null)
            else {
                fun whole(label: String, text: String) =
                    text.trim().replace(",", "").toLongOrNull() ?: throw IllegalArgumentException("Enter a whole number for $label.")
                save(TariffBand(kind, whole("the minimum", min), whole("the maximum", max), whole("the fee", fee)))
            }
        },
        saveLabel = "Save rate",
    ) {
        Text(kind, fontSize = 13.sp, color = Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { Field("From KES", min, { min = it.take(9) }, "band-min") }
            Box(Modifier.weight(1f)) { Field("To KES", max, { max = it.take(9) }, "band-max") }
        }
        Field("Fee in KES · 0 for free", fee, { fee = it.take(7) }, "band-fee")
        if (band != null)
            ToggleRow("Delete this band", "Amounts in this range will need a fee entered by hand.", remove, { remove = it })
    }
}

@Composable
private fun SmsPage(
    data: BudgetData,
    update: suspend ((BudgetData) -> BudgetData) -> Unit,
    platform: PlatformServices,
    onMessage: (String) -> Unit,
    act: (suspend () -> Unit) -> Unit,
    onImportStatement: (() -> Unit)? = null,
) {
    var pasted by rememberSaveable { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val imported = data.transactions.filter { it.id.startsWith("mpesa-") }.sortedByDescending { it.date }
    SurfaceCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconBadge(Icons.Outlined.Note, Lime, 48.dp, 24.dp)
            Column(Modifier.weight(1f)) {
                Text("Record M-Pesa automatically", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Send Money, Paybill, Buy Goods, Pochi, withdrawals, airtime, M-Shwari transfers and money received are added from Safaricom's confirmation messages — with the exact transaction cost.",
                    fontSize = 12.sp,
                    color = Muted,
                    lineHeight = 17.sp,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (platform.smsSupported)
            ToggleRow(
                "Automatic recording",
                if (data.smsImport) "On · new M-Pesa messages are recorded as they arrive" else "Off",
                data.smsImport,
            ) { on ->
                if (!on) act { update { it.copy(smsImport = false) } }
                else
                    platform.requestSmsAccess { granted ->
                        if (granted)
                            act {
                                update {
                                    it.copy(
                                        smsImport = true,
                                        currency = if (it.transactions.isEmpty()) "KES" else it.currency,
                                        smsSince = it.smsSince ?: (currentMonth() + "-01"),
                                    )
                                }
                                platform.scanMpesaInbox?.invoke()
                            }
                        else onMessage("SMS permission is needed to read M-Pesa confirmations.")
                    }
            }
        else
            Text(
                "Automatic recording works in the Android app. Here you can paste a message below.",
                fontSize = 12.sp,
                color = Orange,
            )
    }
    if (platform.smsSupported) {
        GroupLabel("Import messages from")
        SegmentedControl(
            listOf(
                "month" to "1 month",
                "quarter" to "3 months",
                "year" to "12 months",
            ),
            when (data.smsSince) {
                null,
                currentMonth() + "-01" -> "month"
                shiftMonth(currentMonth(), -2) + "-01" -> "quarter"
                else -> "year"
            },
            { choice ->
                val since =
                    when (choice) {
                        "quarter" -> shiftMonth(currentMonth(), -2) + "-01"
                        "year" -> shiftMonth(currentMonth(), -11) + "-01"
                        else -> currentMonth() + "-01"
                    }
                act { update { it.copy(smsSince = since) } }
            },
        )
        SecondaryButton(
            if (scanning) "Scanning inbox…" else "Scan inbox now",
            {
                val scan = platform.scanMpesaInbox
                if (!scanning && scan != null)
                    platform.requestSmsAccess { granted ->
                        if (!granted) onMessage("SMS permission is needed to read M-Pesa confirmations.")
                        else
                            scope.launch {
                                scanning = true
                                try {
                                    scan()
                                } finally {
                                    scanning = false
                                }
                            }
                    }
            },
            Modifier.fillMaxWidth(),
            icon = Icons.Outlined.Search,
        )
    }
    data.lastSmsScan?.let { ScanSummaryCard(it) }
    if (onImportStatement != null)
        SurfaceCard(onClick = onImportStatement) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                IconBadge(Icons.Outlined.FileUpload, Lime)
                Column(Modifier.weight(1f)) {
                    Text("Import an M-Pesa statement", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("Fill in months before you turned this on. Get it in the M-Pesa app › Statements.", fontSize = 12.sp, color = Muted, lineHeight = 17.sp)
                }
                Icon(Icons.Outlined.ChevronRight, null, Modifier.size(16.dp), Subtle)
            }
        }
    GroupLabel("Paste a message")
    SurfaceCard {
        OutlinedTextField(
            pasted,
            { pasted = it.take(2000) },
            placeholder = { Text("TKL1ABCD2E Confirmed. Ksh1,000.00 sent to …", fontSize = 13.sp) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp).testTag("sms-paste"),
        )
        Spacer(Modifier.height(10.dp))
        PrimaryButton(
            "Record message",
            {
                val text = pasted
                act {
                    var added = emptyList<Entry>()
                    update { d ->
                        require(parseMpesaSms(text) != null) { "That doesn't look like an M-Pesa confirmation message." }
                        val result = d.importMpesaMessages(listOf(text), since = null)
                        added = result.added
                        result.data
                    }
                    pasted = ""
                    onMessage(if (added.isEmpty()) "Already recorded." else describeImport(added, data.currency))
                }
            },
            enabled = pasted.isNotBlank(),
        )
    }
    if (imported.isNotEmpty()) {
        GroupLabel("Recently recorded · ${imported.size}")
        SurfaceCard(padding = PaddingValues(vertical = 4.dp)) {
            imported.take(6).forEachIndexed { i, entry ->
                if (i > 0) RowDivider()
                EntryRow(entry, data.currency, {}, showDate = true)
            }
        }
    }
    Text(
        "Messages are read only on this device and never leave it. Verdant has no internet permission. Each M-Pesa code is recorded once, and records you delete are not re-added.",
        Modifier.padding(horizontal = 4.dp),
        fontSize = 12.sp,
        color = Muted,
        lineHeight = 17.sp,
    )
}

private fun signedAmount(text: String): Long {
    val s = text.trim().replace('−', '-')
    if (s in listOf("", "0", "0.00")) return 0
    return parseAmount(s.removePrefix("-")) * if (s.startsWith('-')) -1 else 1
}

@Composable
private fun AccountEditor(
    data: BudgetData,
    id: String?,
    reconcile: Boolean,
    dismiss: () -> Unit,
    update: suspend ((BudgetData) -> BudgetData) -> Unit,
) {
    val old = data.accounts.find { it.id == id }
    val draftId = rememberSaveable { old?.id ?: newId() }
    var kind by rememberSaveable { mutableStateOf(old?.kind ?: "General") }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var amount by rememberSaveable {
        mutableStateOf(
            if (reconcile) ""
            else
                old?.openingBalance?.let { if (it < 0) "-${amountInput(-it)}" else amountInput(it) }
                    ?: "0.00"
        )
    }
    Editor(
        if (reconcile) "Reconcile account" else if (old == null) "New account" else "Edit account",
        dismiss,
        {
            val balance = signedAmount(amount)
            update { d ->
                if (reconcile)
                    d.copy(
                        accounts =
                            d.accounts.map {
                                if (it.id == id)
                                    it.copy(
                                        openingBalance =
                                            it.openingBalance + balance - d.accountBalance(it.id)
                                    )
                                else it
                            }
                    )
                else {
                    require(name.trim().isNotEmpty()) { "Name the account." }
                    require(
                        d.accounts.none { it.id != draftId && it.name.equals(name.trim(), true) }
                    ) {
                        "That account name is already used."
                    }
                    val account =
                        Account(draftId, name.trim(), balance, old?.archived ?: false, kind)
                    d.copy(
                        accounts =
                            if (old == null) d.accounts + account
                            else d.accounts.map { if (it.id == id) account else it }
                    )
                }
            }
        },
    ) {
        if (!reconcile) {
            Field("Account name", name, { name = it.take(50) })
            ChoiceField(
                "Account type",
                kind,
                listOf("General", "Cash", "M-Pesa", "Bank", "Savings"),
                { kind = it },
            )
        }
        Field(
            if (reconcile) "Actual account balance" else "Opening balance",
            amount,
            { amount = it.take(32) },
        )
        Text(
            if (reconcile)
                "This adjusts the opening balance to match your actual balance without adding income or expenses."
            else "Use separate accounts for Cash, M-Pesa, Bank, or Savings.",
            fontSize = 12.sp,
            color = Muted,
        )
    }
}

@Composable
private fun CategoryEditor(
    data: BudgetData,
    name: String?,
    dismiss: () -> Unit,
    update: suspend ((BudgetData) -> BudgetData) -> Unit,
) {
    var title by rememberSaveable { mutableStateOf(name.orEmpty()) }
    var icon by rememberSaveable {
        mutableStateOf(name?.let(data::categoryIconKey)?.takeIf { it in categories } ?: "Other")
    }
    Editor(
        if (name == null) "New category" else "Edit category",
        dismiss,
        {
            update { d ->
                val next =
                    if (name != null) d.renameCategory(name, title)
                    else {
                        require(title.trim() !in d.allCategories()) { "That category exists." }
                        d.copy(
                            categorySettings =
                                d.categorySettings + CategorySetting(title.trim(), icon)
                        )
                    }
                next.copy(
                    categorySettings =
                        next.categorySettings.map {
                            if (it.name == title.trim()) it.copy(icon = icon) else it
                        }
                )
            }
        },
    ) {
        Field("Category name", title, { title = it.take(40) })
        ChoiceField("Icon", icon, categories, { icon = it })
        Icon(categoryIcon(icon), null, Modifier.size(28.dp), Lime)
        Text(
            "Renaming updates existing transactions, splits, budgets, and schedules. Archiving preserves history.",
            fontSize = 11.sp,
            color = Muted,
        )
    }
}

@Composable
private fun RecurringEditor(
    data: BudgetData,
    id: String?,
    dismiss: () -> Unit,
    update: suspend ((BudgetData) -> BudgetData) -> Unit,
) {
    val old = data.recurring.find { it.id == id }
    val draftId = rememberSaveable { old?.id ?: newId() }
    var title by rememberSaveable { mutableStateOf(old?.title.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(old?.amount?.let(::amountInput).orEmpty()) }
    var type by rememberSaveable { mutableStateOf(old?.type ?: "expense") }
    var category by rememberSaveable { mutableStateOf(old?.category ?: "Other") }
    var account by rememberSaveable { mutableStateOf(old?.accountId ?: data.lastAccountId) }
    var date by rememberSaveable { mutableStateOf(old?.nextDate ?: today().toString()) }
    var frequency by rememberSaveable { mutableStateOf(old?.frequency ?: "monthly") }
    var feeEnabled by rememberSaveable { mutableStateOf(old?.fee != null) }
    var feeKind by rememberSaveable { mutableStateOf(old?.fee?.kind ?: "Send to M-Pesa") }
    var feeInput by rememberSaveable {
        mutableStateOf(old?.fee?.amount?.let(::amountInput).orEmpty())
    }
    Editor(
        "Scheduled payment",
        dismiss,
        {
            val r =
                Recurring(
                    draftId,
                    title.trim(),
                    parseAmount(amount),
                    type,
                    category,
                    account,
                    date,
                    frequency,
                    date.takeLast(2).toIntOrNull() ?: 0,
                    old?.active ?: true,
                    if (feeEnabled)
                        manualFee(zeroOrAmount(feeInput), feeKind, parseAmount(amount), false)
                    else null,
                )
            update { d ->
                d.copy(
                    recurring =
                        if (old == null) d.recurring + r
                        else d.recurring.map { if (it.id == id) r else it }
                )
            }
        },
    ) {
        Field("Title", title, { title = it.take(100) })
        Field("Amount", amount, { amount = it.take(32) })
        SegmentedControl(
            listOf("expense" to "Expense", "income" to "Income"),
            type,
            { type = it },
            colorFor = { if (it == "income") IncomeGreen else ExpenseRed },
        )
        ChoiceField(
            "Category",
            category,
            (data.activeCategories() + category).distinct(),
            { category = it },
        )
        AccountChoice(data, account, { account = it })
        DateField("Next due date", date, { date = it })
        SegmentedControl(
            listOf("weekly" to "Weekly", "monthly" to "Monthly", "yearly" to "Yearly"),
            frequency,
            { frequency = it },
        )
        ToggleRow(
            "Include transaction fee",
            "Expected fees are recorded as estimates until checked.",
            feeEnabled,
            { feeEnabled = it },
        )
        if (feeEnabled) {
            ChoiceField("M-Pesa transaction type", feeKind, feeKinds, { feeKind = it })
            if (data.currency == "KES")
                TextButton({
                    val quote =
                        runCatching { data.quoteFee(feeKind, parseAmount(amount)) }.getOrNull()
                    if (quote != null) feeInput = amountInput(quote.amount)
                }) {
                    Text("Use reference estimate")
                }
            Field("Expected fee", feeInput, { feeInput = it.take(32) })
            Text(
                "Check the actual fee after marking this payment paid. No reference quote is available for some types and amounts.",
                fontSize = 11.sp,
                color = Muted,
            )
        }
    }
}

@Composable
fun AccountChoice(
    data: BudgetData,
    selected: String,
    onChange: (String) -> Unit,
    label: String = "Account",
) {
    val accounts = data.accounts.filter { !it.archived || it.id == selected }
    ChoiceField(
        label,
        data.accountName(selected),
        accounts.map { it.name },
        { value -> onChange(accounts.first { it.name == value }.id) },
    )
}

@Composable
private fun GoalEditor(
    data: BudgetData,
    id: String?,
    contribution: Boolean,
    dismiss: () -> Unit,
    update: suspend ((BudgetData) -> BudgetData) -> Unit,
) {
    val old = data.goals.find { it.id == id }
    val draftId = rememberSaveable { old?.id ?: newId() }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var amount by rememberSaveable {
        mutableStateOf(if (contribution) "" else old?.target?.let(::amountInput).orEmpty())
    }
    var date by rememberSaveable {
        mutableStateOf(if (contribution) today().toString() else old?.dueDate.orEmpty())
    }
    Editor(
        if (contribution) "Add contribution" else "Savings goal",
        dismiss,
        {
            val value = parseAmount(amount)
            update { d ->
                if (contribution)
                    d.copy(
                        goals =
                            d.goals.map {
                                if (it.id == id)
                                    it.copy(
                                        contributions =
                                            it.contributions +
                                                Contribution(amount = value, date = date)
                                    )
                                else it
                            }
                    )
                else {
                    val goal =
                        SavingsGoal(
                            draftId,
                            name.trim(),
                            value,
                            date.ifBlank { null },
                            old?.contributions.orEmpty(),
                        )
                    d.copy(
                        goals =
                            if (old == null) d.goals + goal
                            else d.goals.map { if (it.id == id) goal else it }
                    )
                }
            }
        },
    ) {
        if (!contribution) Field("Goal name", name, { name = it.take(60) })
        Field(
            if (contribution) "Contribution amount" else "Target amount",
            amount,
            { amount = it.take(32) },
        )
        DateField(if (contribution) "Date" else "Target date · optional", date, { date = it })
    }
}

@Composable
internal fun PeriodEditor(
    data: BudgetData,
    dismiss: () -> Unit,
    update: suspend ((BudgetData) -> BudgetData) -> Unit,
) {
    var cycle by rememberSaveable { mutableStateOf(data.budgetCycle) }
    var day by rememberSaveable { mutableStateOf(data.payday.toString()) }
    var rollover by rememberSaveable { mutableStateOf(data.rollover) }
    Editor(
        "Budget periods",
        dismiss,
        {
            val payday = day.toIntOrNull() ?: error("Enter a day between 1 and 28.")
            update { it.copy(budgetCycle = cycle, payday = payday, rollover = rollover) }
        },
    ) {
        SegmentedControl(
            listOf("monthly" to "Monthly", "weekly" to "Weekly", "payday" to "Payday"),
            cycle,
            { cycle = it },
        )
        if (cycle == "payday") Field("Payday · day 1–28", day, { day = it.take(2) })
        ToggleRow(
            "Carry remaining money forward",
            "Unused limits roll into the next planned period of the same cycle.",
            rollover,
            { rollover = it },
        )
        Text(
            "Each cycle has its own limits. Existing monthly budgets remain stored when you switch cycles.",
            fontSize = 11.sp,
            color = Muted,
        )
    }
}

@Composable
internal fun PreferencesEditor(
    data: BudgetData,
    platform: PlatformServices,
    dismiss: () -> Unit,
    update: suspend ((BudgetData) -> BudgetData) -> Unit,
) {
    var hide by rememberSaveable { mutableStateOf(data.hideBalances) }
    var reduced by rememberSaveable { mutableStateOf(data.reducedMotion) }
    var haptics by rememberSaveable { mutableStateOf(data.haptics) }
    var reminders by rememberSaveable { mutableStateOf(data.reminders) }
    var backup by rememberSaveable { mutableStateOf(data.backupReminder) }
    var lock by rememberSaveable { mutableStateOf(data.appLock) }
    var mpesa by rememberSaveable { mutableStateOf(data.mpesaFeesDefault) }
    Editor(
        "Preferences & privacy",
        dismiss,
        {
            if (lock && !data.appLock) {
                val accepted =
                    suspendCancellableCoroutine<Boolean> { c ->
                        platform.authenticate { if (c.isActive) c.resumeWith(Result.success(it)) }
                    }
                require(accepted) {
                    "Device authentication was not completed. App lock is unchanged."
                }
            }
            update {
                it.copy(
                    hideBalances = hide,
                    reducedMotion = reduced,
                    haptics = haptics,
                    reminders = reminders,
                    backupReminder = backup,
                    appLock = lock,
                    mpesaFeesDefault = mpesa,
                )
            }
        },
    ) {
        ToggleRow(
            "Automatic M-Pesa fees",
            "Add the M-Pesa charge to new KES entries using your fee rates. You can override any fee.",
            mpesa,
            { mpesa = it },
        )
        ToggleRow(
            "Hide balances",
            "Hide monetary values in summaries and transaction lists.",
            hide,
            { hide = it },
        )
        ToggleRow(
            "Reduce motion",
            "Use still headers and immediate page/control changes.",
            reduced,
            { reduced = it },
        )
        ToggleRow(
            "Haptic feedback",
            "Light feedback on supported devices.",
            haptics,
            { haptics = it },
        )
        ToggleRow(
            "Payment & budget reminders",
            "Optional Android notifications. Alerts are always available in the app.",
            reminders,
            { reminders = it },
        )
        if (platform.openNotificationSettings != null) {
            Text(
                "Android must also allow notifications. Delivery follows Android battery and background scheduling rules.",
                fontSize = 11.sp,
                color = Muted,
            )
            TextButton(platform.openNotificationSettings) { Text("Android notification settings") }
        }
        ToggleRow(
            "Backup reminder",
            "Remind me to make a backup after seven days.",
            backup,
            { backup = it },
        )
        if (platform.supportsLock)
            ToggleRow(
                "App lock",
                "Use your device biometric or screen-lock credential. Re-lock after leaving the app.",
                lock,
                { lock = it },
            )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileEditor(
    data: BudgetData,
    dismiss: () -> Unit,
    update: suspend ((BudgetData) -> BudgetData) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(data.name) }
    var currency by rememberSaveable { mutableStateOf(data.currency) }
    Editor(
        "Profile",
        dismiss,
        {
            update { it.copy(name = name.trim().ifEmpty { "Friend" }, currency = currency) }
        },
        saveLabel = "Save preferences",
    ) {
        OutlinedTextField(
            name,
            { name = it.take(50) },
            singleLine = true,
            label = { Text("Name") },
            modifier = Modifier.fillMaxWidth().testTag("settings-name"),
        )
        Text("Display currency", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(start = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            currencies.forEach { code ->
                FilterChip(currency == code, { currency = code }, { Text(code, fontSize = 13.sp) })
            }
        }
        Text(
            "Changing currency changes the symbol only. Amounts are not converted.",
            fontSize = 12.sp,
            color = Muted,
        )
    }
}


@Composable
private fun ReviewPage(
    data: BudgetData,
    update: suspend ((BudgetData) -> BudgetData) -> Unit,
    act: (suspend () -> Unit) -> Unit,
) {
    val pending = data.needsReview()
    val payees = pending.groupBy { it.title.lowercase() }.values.toList()
    Text(
        "Tap a category for each payee. Every payment to that payee — now and in future — goes there.",
        Modifier.padding(horizontal = 4.dp),
        fontSize = 12.sp,
        color = Muted,
        lineHeight = 17.sp,
    )
    if (payees.isEmpty())
        SurfaceCard { EmptyState("All caught up", "Every M-Pesa payment has a category.", Icons.Outlined.Check) }
    payees.forEach { rows ->
        val latest = rows.first()
        SurfaceCard(Modifier.testTag("review-${latest.id}")) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconBadge(if (latest.type == "income") Icons.Outlined.SouthWest else Icons.Outlined.NorthEast, if (latest.type == "income") IncomeGreen else ExpenseRed)
                Column(Modifier.weight(1f)) {
                    Text(latest.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${rows.size} payment${if (rows.size == 1) "" else "s"} · last ${relativeDay(latest.date)}",
                        fontSize = 12.sp,
                        color = Muted,
                    )
                }
                AmountText(displayMoney(rows.sumOf { it.amount }, data.currency), Modifier.widthIn(max = 120.dp), fontSize = 15.sp)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (data.activeCategories().filter { it != FEE_CATEGORY && it != "Other" } + "Other").forEach { c ->
                    FilterChip(
                        false,
                        { act { update { it.categorisePayee(latest.title, c) } } },
                        { Text(if (c == "Other") "Keep as Other" else c, fontSize = 13.sp) },
                        Modifier.semantics { contentDescription = "File ${latest.title} under $c" },
                        leadingIcon = { Icon(categoryIcon(c), null, Modifier.size(16.dp), categoryColor(c)) },
                    )
                }
            }
        }
    }
}
