@file:OptIn(kotlin.time.ExperimentalTime::class)

package com.centiox.verdant

import androidx.compose.foundation.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import org.jetbrains.compose.resources.decodeToImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.datetime.*

internal suspend fun finishSheet(hide: suspend () -> Unit, dismiss: () -> Unit) {
    try {
        hide()
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
    }
    dismiss()
}

@Composable
fun EntrySheet(
    entry: Entry?,
    initialType: String,
    month: String,
    onDismiss: () -> Unit,
    onSave: suspend (Entry) -> Unit,
    onDelete: () -> Unit,
    isNew: Boolean = entry == null,
    draft: EntryDraft? = null,
    onDraft: (EntryDraft?) -> Unit = {},
    onDuplicate: (Entry) -> Unit = {},
    onTemplate: (Entry) -> Unit = {},
) {
    val ledger = LocalLedger.current
    val restoring = draft?.takeIf { it.sourceId == if (isNew) null else entry?.id }
    val categories =
        (ledger.activeCategories() + listOfNotNull(entry?.category, restoring?.category)).distinct()
    val draftId = rememberSaveable(entry?.id) { entry?.id ?: restoring?.id ?: newId() }
    var type by
        rememberSaveable(entry?.id) {
            mutableStateOf(restoring?.type ?: entry?.type ?: initialType)
        }
    var title by
        rememberSaveable(entry?.id) { mutableStateOf(restoring?.title ?: entry?.title ?: "") }
    var amount by
        rememberSaveable(entry?.id) {
            mutableStateOf(
                restoring?.amount
                    ?: entry?.takeIf { it.amount > 0 }?.let { amountInput(it.amount) }
                    ?: ""
            )
        }
    var category by
        rememberSaveable(entry?.id) {
            mutableStateOf(
                restoring?.category
                    ?: entry?.category
                    ?: (if (initialType == "income") ledger.lastIncomeCategory
                        else ledger.lastExpenseCategory)
                        .takeIf { it in categories }
                    ?: categories.first()
            )
        }
    var date by
        rememberSaveable(entry?.id) {
            mutableStateOf(
                restoring?.date
                    ?: entry?.date
                    ?: if (month == currentMonth()) today().toString() else "$month-01"
            )
        }
    var account by
        rememberSaveable(entry?.id) {
            mutableStateOf(
                restoring?.accountId
                    ?: entry?.accountId
                    ?: ledger.accounts
                        .firstOrNull { it.id == ledger.lastAccountId && !it.archived }
                        ?.id
                    ?: ledger.accounts.first { !it.archived }.id
            )
        }
    var destination by
        rememberSaveable(entry?.id) {
            mutableStateOf(
                restoring?.targetAccountId
                    ?: entry?.targetAccountId
                    ?: ledger.accounts.firstOrNull { !it.archived && it.id != account }?.id
            )
        }
    var note by
        rememberSaveable(entry?.id) { mutableStateOf(restoring?.note ?: entry?.note.orEmpty()) }
    var cleared by
        rememberSaveable(entry?.id) {
            mutableStateOf(restoring?.cleared ?: entry?.cleared ?: false)
        }
    var splitCategories by
        rememberSaveable(entry?.id) {
            mutableStateOf(
                ArrayList(
                    restoring?.splits?.map { it.category }
                        ?: entry?.splits?.map { it.category }.orEmpty()
                )
            )
        }
    var splitAmounts by
        rememberSaveable(entry?.id) {
            mutableStateOf(
                ArrayList(
                    restoring?.splits?.map { it.amount }
                        ?: entry?.splits?.map { amountInput(it.amount) }.orEmpty()
                )
            )
        }
    var calculator by remember { mutableStateOf(false) }
    val platform = LocalPlatform.current
    var photos by rememberSaveable(entry?.id) { mutableStateOf(ArrayList(entry?.attachments.orEmpty())) }
    var viewing by remember { mutableStateOf<String?>(null) }
    var calculatorInput by remember { mutableStateOf("") }
    var feeEnabled by
        rememberSaveable(entry?.id) {
            mutableStateOf(
                restoring?.feeEnabled
                    ?: (entry?.fee != null ||
                        (isNew &&
                            ledger.currency == "KES" &&
                            initialType != "income" &&
                            (ledger.accounts.find { it.id == account }?.kind == "M-Pesa" ||
                                (ledger.mpesaFeesDefault &&
                                    ledger.accounts.find { it.id == account }?.kind == "General"))))
            )
        }
    var feeKind by
        rememberSaveable(entry?.id) {
            mutableStateOf(restoring?.feeKind ?: entry?.fee?.kind ?: ledger.lastMpesaFeeKind)
        }
    var feeInput by
        rememberSaveable(entry?.id) {
            mutableStateOf(restoring?.feeInput ?: entry?.fee?.amount?.let(::amountInput).orEmpty())
        }
    var feeAutomatic by
        rememberSaveable(entry?.id) {
            mutableStateOf(restoring?.feeAutomatic ?: (isNew && ledger.currency == "KES"))
        }
    var feeConfirmed by
        rememberSaveable(entry?.id) {
            mutableStateOf(restoring?.feeConfirmed ?: entry?.fee?.confirmed ?: false)
        }
    val principal = runCatching { parseAmount(amount) }.getOrNull()
    val quote =
        if (ledger.currency == "KES" && principal != null) ledger.quoteFee(feeKind, principal)
        else null
    var quoteSignature by
        rememberSaveable(entry?.id) {
            mutableStateOf(
                if (restoring?.feeAutomatic == true) "${restoring.feeKind}|${restoring.amount}"
                else ""
            )
        }
    LaunchedEffect(feeAutomatic, feeKind, amount) {
        if (feeAutomatic) {
            feeInput = quote?.amount?.let(::amountInput).orEmpty()
            if (quoteSignature != "$feeKind|$amount") feeConfirmed = false
            quoteSignature = "$feeKind|$amount"
        }
    }
    var feeTouched by rememberSaveable(entry?.id) { mutableStateOf(restoring != null || !isNew) }
    var feeSeen by remember { mutableStateOf("$account|$type") }
    LaunchedEffect(account, type) {
        // New entries follow the selected account: M-Pesa charges fees, bank and cash do not.
        if (feeSeen != "$account|$type" && !feeTouched && ledger.currency == "KES") {
            val kind = ledger.accounts.find { it.id == account }?.kind
            feeEnabled = type != "income" && (kind == "M-Pesa" || (ledger.mpesaFeesDefault && kind == "General"))
        }
        feeSeen = "$account|$type"
    }
    LaunchedEffect(type) {
        if (feeAutomatic && type == "income") feeKind = "Receive money"
        else if (feeAutomatic && feeKind == "Receive money") feeKind = ledger.lastMpesaFeeKind
    }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val completed = remember(entry?.id) { mutableStateOf(false) }
    LaunchedEffect(
        draftId,
        type,
        title,
        amount,
        category,
        date,
        account,
        destination,
        note,
        cleared,
        splitCategories,
        splitAmounts,
        busy,
        feeEnabled,
        feeKind,
        feeInput,
        feeAutomatic,
        feeConfirmed,
    ) {
        // Saved after a pause in typing, not on every keystroke.
        delay(1200)
        if (!busy && !completed.value && (title.isNotBlank() || amount.isNotBlank()))
            onDraft(
                EntryDraft(
                    draftId,
                    if (isNew) null else entry?.id,
                    type,
                    title,
                    amount,
                    category,
                    date,
                    account,
                    destination,
                    note,
                    splitCategories.mapIndexed { i, c -> SplitDraft(c, splitAmounts[i]) },
                    cleared,
                    feeEnabled,
                    feeKind,
                    feeInput,
                    feeAutomatic,
                    feeConfirmed,
                )
            )
    }
    val latestDraft by
        rememberUpdatedState(
            EntryDraft(
                draftId,
                if (isNew) null else entry?.id,
                type,
                title,
                amount,
                category,
                date,
                account,
                destination,
                note,
                splitCategories.mapIndexed { i, c -> SplitDraft(c, splitAmounts[i]) },
                cleared,
                feeEnabled,
                feeKind,
                feeInput,
                feeAutomatic,
                feeConfirmed,
            )
        )
    val latestBusy by rememberUpdatedState(busy)
    val draftCallback by rememberUpdatedState(onDraft)
    DisposableEffect(draftId) {
        onDispose {
            if (
                !latestBusy &&
                    !completed.value &&
                    (latestDraft.title.isNotBlank() || latestDraft.amount.isNotBlank())
            )
                draftCallback(latestDraft)
        }
    }
    var calendar by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope { kotlinx.coroutines.Dispatchers.Main.immediate }
    val focus = LocalFocusManager.current
    val sheetState = rememberSheetController()
    var details by rememberSaveable(entry?.id) {
        mutableStateOf(note.isNotBlank() || splitCategories.isNotEmpty() || entry?.attachments?.isNotEmpty() == true || (restoring?.cleared ?: entry?.cleared ?: false))
    }
    fun save() {
        if (busy) return
        error = null
        busy = true
        scope.launch {
            try {
                try {
                    val principalValue = parseAmount(amount)
                    val next =
                        Entry(
                            draftId,
                            title.trim().ifEmpty {
                                when (type) {
                                    "transfer" -> "Transfer"
                                    "income" -> category.takeIf { it != "Other" } ?: "Income"
                                    else -> category
                                }
                            },
                            principalValue,
                            type,
                            category,
                            date,
                            account,
                            if (type == "transfer") destination else null,
                            if (type == "expense") splitCategories.mapIndexed { i, c -> Split(c, parseAmount(splitAmounts[i])) } else emptyList(),
                            cleared,
                            note,
                            if (!feeEnabled) null
                            else if (feeAutomatic && quote != null) quote.copy(confirmed = feeConfirmed)
                            else if (
                                entry?.fee != null &&
                                    entry.amount == principalValue &&
                                    entry.fee.kind == feeKind &&
                                    entry.fee.amount == zeroOrAmount(feeInput)
                            )
                                entry.fee.copy(confirmed = feeConfirmed)
                            else manualFee(zeroOrAmount(feeInput), feeKind, principalValue, feeConfirmed),
                            attachments = photos.toList(),
                        )
                    validate(ledger.copy(transactions = listOf(next)))
                    onSave(next)
                    completed.value = true
                    entry?.attachments.orEmpty().filter { it !in photos }.forEach(platform.deletePhoto)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error =
                        if (e is IllegalArgumentException) e.message
                        else "Could not save this transaction. Your saved data is unchanged."
                    return@launch
                }
                focus.clearFocus()
                finishSheet({ sheetState.hide() }, onDismiss)
            } finally {
                busy = false
            }
        }
    }
    val typeColor =
        when (type) {
            "income" -> IncomeGreen
            "transfer" -> TransferBlue
            else -> ExpenseRed
        }
    SheetOverlay(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = Card,
        sheetState = sheetState,
        dismissEnabled = !busy,
    ) {
        Row(Modifier.padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (isNew) "New transaction" else "Edit transaction",
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                {
                    scope.launch {
                        focus.clearFocus()
                        finishSheet({ sheetState.hide() }, onDismiss)
                    }
                },
                enabled = !busy,
            ) {
                Icon(Icons.Outlined.Close, "Close", Modifier.size(20.dp))
            }
        }
        Column(
            Modifier.fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            SegmentedControl(
                listOf("expense" to "Expense", "income" to "Income", "transfer" to "Transfer"),
                type,
                { type = it },
                enabled = { value -> !busy && (value != "transfer" || ledger.accounts.count { !it.archived } > 1) },
                colorFor = {
                    when (it) {
                        "income" -> IncomeGreen
                        "transfer" -> TransferBlue
                        else -> ExpenseRed
                    }
                },
            )
            // Amount hero
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(ledger.currency, fontSize = 13.sp, color = Muted, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(40.dp))
                    BasicTextField(
                        amount,
                        { amount = it.take(32).filter { c -> c.isDigit() || c == '.' || c == ',' } },
                        enabled = !busy,
                        singleLine = true,
                        textStyle =
                            LocalTextStyle.current.copy(
                                fontSize = 44.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (amount.isEmpty()) Subtle else typeColor,
                                textAlign = TextAlign.Center,
                                letterSpacing = (-1).sp,
                            ),
                        cursorBrush = SolidColor(typeColor),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focus.moveFocus(FocusDirection.Down) }),
                        modifier = Modifier.weight(1f).testTag("entry-amount").semantics { contentDescription = "Amount" },
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.Center) {
                                if (amount.isEmpty())
                                    Text("0.00", fontSize = 44.sp, fontWeight = FontWeight.SemiBold, color = Subtle, letterSpacing = (-1).sp)
                                inner()
                            }
                        },
                    )
                    IconButton({
                        calculatorInput = amount
                        calculator = true
                    }, Modifier.size(40.dp)) {
                        Icon(Icons.Outlined.Calculate, "Amount calculator", Modifier.size(20.dp), Muted)
                    }
                }
                if (feeEnabled && principal != null) {
                    val enteredFee = runCatching { zeroOrAmount(feeInput) }.getOrNull()
                    if (enteredFee != null && enteredFee > 0)
                        Text(
                            "${if (type == "income") "You receive" else "Total from account"} ${money(if (type == "income") principal - enteredFee else principal + enteredFee, ledger.currency)}",
                            fontSize = 12.sp,
                            color = Muted,
                        )
                }
            }
            val tip = if (feeEnabled && principal != null && ledger.currency == "KES") ledger.feeTip(feeKind, principal) else null
            AnimatedVisibility(tip != null) {
                val shown = tip ?: FeeTip(0, 0, 0)
                Row(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Lime.copy(alpha = .1f))
                        .clickable { amount = amountInput(shown.amount) }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .testTag("fee-tip"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Outlined.Sparkle, null, Modifier.size(16.dp), Lime)
                    Text(
                        "Send ${money(shown.amount, ledger.currency)} instead and save ${money(shown.saving, ledger.currency)} in fees",
                        Modifier.weight(1f),
                        fontSize = 12.sp,
                        color = TextPrimary,
                    )
                    Text("Use", fontSize = 13.sp, color = Lime, fontWeight = FontWeight.SemiBold)
                }
            }
            val recents = remember(type) { if (isNew && type != "transfer") ledger.recentPayees(type) else emptyList() }
            if (recents.isNotEmpty() && title.isBlank())
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    recents.forEach { r ->
                        FilterChip(
                            false,
                            {
                                title = r.title
                                if (r.category in categories) category = r.category
                                if (amount.isBlank()) amount = amountInput(r.amount)
                                if (ledger.accounts.any { it.id == r.accountId && !it.archived }) account = r.accountId
                            },
                            { Text(r.title, fontSize = 13.sp, maxLines = 1) },
                            Modifier.semantics { contentDescription = "Repeat ${r.title}" },
                            leadingIcon = { Icon(categoryIcon(r.category), null, Modifier.size(16.dp), categoryColor(r.category)) },
                        )
                    }
                }
            OutlinedTextField(
                title,
                { title = it.take(100) },
                enabled = !busy,
                label = { Text(if (type == "transfer") "Description · optional" else "Description") },
                placeholder = {
                    Text(
                        when (type) {
                            "expense" -> "e.g. Weekly groceries"
                            "income" -> "e.g. Monthly salary"
                            else -> "e.g. Move to savings"
                        },
                        fontSize = 14.sp,
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth().testTag("entry-title"),
            )
            if (type != "transfer")
                ChipGroup("Category") {
                    categories.forEach { c ->
                        FilterChip(
                            category == c,
                            { category = c },
                            { Text(c, fontSize = 13.sp, maxLines = 1) },
                            Modifier.semantics { contentDescription = "Category $c" },
                            enabled = !busy,
                            leadingIcon = { Icon(categoryIcon(c), null, Modifier.size(16.dp), categoryColor(c)) },
                        )
                    }
                }
            val accounts = ledger.accounts.filter { !it.archived || it.id == account || it.id == destination }
            if (accounts.size > 1 || type == "transfer") {
                ChipGroup(if (type == "transfer") "From" else "Account") {
                    accounts.forEach { a ->
                        FilterChip(account == a.id, { account = a.id }, { Text(a.name, fontSize = 13.sp) }, enabled = !busy)
                    }
                }
                if (type == "transfer")
                    ChipGroup("To") {
                        accounts.filter { it.id != account }.forEach { a ->
                            FilterChip(destination == a.id, { destination = a.id }, { Text(a.name, fontSize = 13.sp) }, enabled = !busy)
                        }
                    }
            }
            ChipGroup("Date") {
                val todayText = today().toString()
                val yesterday = today().minus(1, DateTimeUnit.DAY).toString()
                FilterChip(date == todayText, { date = todayText }, { Text("Today", fontSize = 13.sp) }, enabled = !busy)
                FilterChip(date == yesterday, { date = yesterday }, { Text("Yesterday", fontSize = 13.sp) }, enabled = !busy)
                FilterChip(
                    date != todayText && date != yesterday,
                    {
                        focus.clearFocus()
                        calendar = true
                    },
                    { Text(if (date != todayText && date != yesterday && validDate(date)) friendlyDate(date) else "Pick date", fontSize = 13.sp) },
                    Modifier.testTag("entry-date"),
                    enabled = !busy,
                    leadingIcon = { Icon(Icons.Outlined.Calendar, null, Modifier.size(16.dp)) },
                )
            }
            // Fee card: always visible for M-Pesa users, collapsed to one line when off.
            if (ledger.currency == "KES" || feeEnabled)
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(CardHigh)
                        .border(1.dp, if (feeEnabled) Orange.copy(alpha = .35f) else Hairline, RoundedCornerShape(18.dp))
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Outlined.ReceiptLong, Orange, 34.dp, 17.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Transaction fee", fontSize = 14.sp)
                            Text(
                                if (!feeEnabled) "Off"
                                else
                                    runCatching { zeroOrAmount(feeInput) }.getOrNull()?.let {
                                        (if (it == 0L) "Free" else money(it, ledger.currency)) + " · " + feeKind + if (feeAutomatic && quote != null) " · auto" else ""
                                    } ?: "Enter the fee charged",
                                fontSize = 12.sp,
                                color = if (feeEnabled) Orange else Muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Switch(feeEnabled, { feeEnabled = it; feeTouched = true }, modifier = Modifier.testTag("toggle-Track transaction fee"))
                    }
                    AnimatedVisibility(feeEnabled) {
                        Column(Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val shown = (listOf("Send to M-Pesa", "Paybill · I pay", "Buy Goods till", "Pochi la Biashara", "Agent withdrawal", "Receive money") + feeKind).distinct()
                                shown.forEach { k ->
                                    FilterChip(feeKind == k, { feeKind = k }, { Text(k, fontSize = 12.sp) })
                                }
                            }
                            ChoiceField("Fee type", feeKind, feeKinds, { feeKind = it })
                            if (feeAutomatic && quote == null)
                                Text(
                                    "No rate for this type and amount. Enter the fee from your M-Pesa message.",
                                    fontSize = 12.sp,
                                    color = Orange,
                                )
                            Field(
                                "Fee charged · 0 if free",
                                feeInput,
                                {
                                    feeInput = it.take(32)
                                    feeAutomatic = false
                                    feeConfirmed = true
                                },
                            )
                            if (!feeAutomatic && ledger.currency == "KES")
                                TextButton({ feeAutomatic = true }, contentPadding = PaddingValues(0.dp)) {
                                    Text("Use my fee rates again", fontSize = 13.sp)
                                }
                            ToggleRow(
                                "Fee confirmed",
                                "Matches the charge on my M-Pesa message or statement.",
                                feeConfirmed,
                                { feeConfirmed = it },
                            )
                        }
                    }
                }
            // More details
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { details = !details }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("More details", Modifier.weight(1f), fontSize = 14.sp, color = Muted)
                val rotation by animateFloatAsState(if (details) 180f else 0f, label = "Details chevron")
                Icon(Icons.Outlined.ExpandMore, if (details) "Hide details" else "Show details", Modifier.size(18.dp).graphicsLayer { rotationZ = rotation }, Muted)
            }
            AnimatedVisibility(details) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Field("Note · optional", note, { note = it.take(1000) })
                    if (platform.pickPhoto != null || photos.isNotEmpty())
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Receipts", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(start = 4.dp))
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                photos.forEach { id ->
                                    Box {
                                        ReceiptThumb(id, 76.dp) { viewing = id }
                                        Box(
                                            Modifier.align(Alignment.TopEnd)
                                                .padding(4.dp)
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(Color.Black.copy(alpha = .6f))
                                                .clickable { photos = ArrayList(photos - id) }
                                                .semantics { contentDescription = "Remove receipt" },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(Icons.Outlined.Close, null, Modifier.size(12.dp), Color.White)
                                        }
                                    }
                                }
                                val pick = platform.pickPhoto
                                if (pick != null && photos.size < 10)
                                    Column(
                                        Modifier.size(76.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .border(1.dp, Hairline, RoundedCornerShape(14.dp))
                                            .background(CardHigh)
                                            .clickable { pick { id -> if (id != null) photos = ArrayList(photos + id) } }
                                            .semantics { contentDescription = "Add receipt photo" },
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        Icon(Icons.Outlined.Add, null, Modifier.size(20.dp), Lime)
                                        Text("Photo", fontSize = 11.sp, color = Muted)
                                    }
                            }
                        }
                    ToggleRow("Cleared", "This transaction matches your account statement.", cleared, { cleared = it })
                    if (type == "expense") {
                        splitCategories.forEachIndexed { i, c ->
                            SurfaceCard(color = CardHigh, padding = PaddingValues(12.dp)) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    ChoiceField(
                                        "Split ${i + 1} category",
                                        c,
                                        (categories + c).distinct(),
                                        { v -> splitCategories = ArrayList(splitCategories).also { it[i] = v } },
                                    )
                                    Field(
                                        "Split ${i + 1} amount",
                                        splitAmounts[i],
                                        { v -> splitAmounts = ArrayList(splitAmounts).also { it[i] = v.take(32) } },
                                    )
                                    TextButton({
                                        splitCategories = ArrayList(splitCategories).also { it.removeAt(i) }
                                        splitAmounts = ArrayList(splitAmounts).also { it.removeAt(i) }
                                    }) {
                                        Text("Remove split", color = ExpenseRed)
                                    }
                                }
                            }
                        }
                        SecondaryButton(
                            "Add category split",
                            {
                                if (splitCategories.size < 30) {
                                    splitCategories = ArrayList(splitCategories + category)
                                    splitAmounts = ArrayList(splitAmounts + "")
                                }
                            },
                            Modifier.fillMaxWidth(),
                            icon = Icons.Outlined.Split,
                        )
                        if (splitCategories.isNotEmpty())
                            Text("Split amounts must add up to the amount above.", fontSize = 12.sp, color = Muted)
                    }
                }
            }
            if (entry != null && !isNew)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Duplicate", { onDuplicate(entry) }, Modifier.weight(1f), icon = Icons.Outlined.ContentCopy)
                    SecondaryButton("Template", { onTemplate(entry) }, Modifier.weight(1f), icon = Icons.Outlined.Bookmark)
                    SecondaryButton("Delete", onDelete, Modifier.weight(1f), enabled = !busy, icon = Icons.Outlined.DeleteOutline, tint = ExpenseRed)
                }
        }
        // Pinned footer
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 18.dp)) {
            AnimatedVisibility(error != null) {
                Text(
                    error.orEmpty(),
                    color = ErrorColor,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 10.dp).testTag("form-error"),
                )
            }
            PrimaryButton(
                if (busy) "Saving…" else if (isNew) "Add transaction" else "Save changes",
                ::save,
                enabled = !busy,
                modifier = Modifier.testTag("save-entry"),
            )
        }
    }
    viewing?.let { id -> ReceiptViewer(id) { viewing = null } }
    val addedPhotos by rememberUpdatedState(photos.filter { it !in entry?.attachments.orEmpty() })
    DisposableEffect(Unit) {
        onDispose { if (!completed.value) addedPhotos.forEach(platform.deletePhoto) }
    }
    if (calculator)
        Editor(
            "Amount calculator",
            { calculator = false },
            { amount = amountInput(calculateAmount(calculatorInput)) },
            "Use result",
        ) {
            Field(
                "Expression · + − × ÷ and parentheses",
                calculatorInput,
                { calculatorInput = it.take(128) },
            )
            Text(
                "The final result is rounded to two decimal places.",
                fontSize = 11.sp,
                color = Muted,
            )
        }
    if (calendar)
        BudgetDatePicker(
            date,
            { calendar = false },
            {
                date = it
                calendar = false
            },
        )
}

@Composable
fun BudgetSheet(
    limits: Map<String, Long>,
    month: String,
    onDismiss: () -> Unit,
    onSave: suspend (Map<String, Long>) -> Unit,
) {
    val ledger = LocalLedger.current
    val categories = (ledger.activeCategories() + limits.keys).distinct()
    val lastSpent =
        remember(month, ledger.transactions) {
            val current = if ('|' in month) periodFromKey(month) else periodFromKey(month)
            val previous = ledger.period(current.start.minus(1, DateTimeUnit.DAY))
            categories.associateWith { ledger.periodSpending(previous, it) }
        }
    var values by
        rememberSaveable(month) {
            mutableStateOf(ArrayList(categories.map { limits[it]?.let(::amountInput) ?: "" }))
        }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope { kotlinx.coroutines.Dispatchers.Main.immediate }
    val focus = LocalFocusManager.current
    val sheetState = rememberSheetController()
    SheetOverlay(
        onDismissRequest = { if (!busy) onDismiss() },
        containerColor = Card,
        sheetState = sheetState,
        dismissEnabled = !busy,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Set your intentions.",
                    Modifier.weight(1f),
                    fontSize = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                IconButton(
                    {
                        scope.launch {
                            focus.clearFocus()
                            finishSheet({ sheetState.hide() }, onDismiss)
                        }
                    },
                    enabled = !busy,
                ) {
                    Icon(Icons.Outlined.Close, "Close")
                }
            }
            Text(
                "${if ('|' in month) "Limits for ${periodFromKey(month).label}" else "Monthly limits for ${monthLabel(month)}"}. Leave blank or enter zero to remove a limit.",
                fontSize = 12.sp,
                color = Muted,
            )
            categories.forEachIndexed { i, category ->
                OutlinedTextField(
                    values[i],
                    { next -> values = ArrayList(values).also { it[i] = next.take(32) } },
                    enabled = !busy,
                    label = { Text(category) },
                    supportingText =
                        lastSpent[category]?.takeIf { it > 0 }?.let { spent ->
                            {
                                Text(
                                    "Spent ${money(spent, ledger.currency)} in the previous period · tap to use",
                                    Modifier.clickable { values = ArrayList(values).also { it[i] = amountInput(spent) } },
                                    fontSize = 11.sp,
                                )
                            }
                        },
                    singleLine = true,
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction =
                                if (i == categories.lastIndex) ImeAction.Done else ImeAction.Next,
                        ),
                    keyboardActions =
                        KeyboardActions(
                            onNext = { focus.moveFocus(FocusDirection.Down) },
                            onDone = { focus.clearFocus() },
                        ),
                    shape = RoundedCornerShape(13.dp),
                    modifier = Modifier.fillMaxWidth().testTag("budget-$category"),
                )
            }
            if (error != null)
                Text(
                    error!!,
                    fontSize = 12.sp,
                    color = ErrorColor,
                    modifier = Modifier.testTag("budget-error"),
                )
            PrimaryButton(
                if (busy) "Saving…" else "Save budgets",
                {
                    if (busy) return@PrimaryButton
                    error = null
                    busy = true
                    scope.launch {
                        try {
                            try {
                                val next =
                                    categories
                                        .mapIndexedNotNull { i, c ->
                                            val text = values[i].trim().replace(',', '.')
                                            if (
                                                text.isBlank() ||
                                                    Regex("(?:0+(?:\\.0{0,2})?|\\.0{1,2})")
                                                        .matches(text)
                                            )
                                                null
                                            else
                                                c to
                                                    try {
                                                        parseAmount(text)
                                                    } catch (e: IllegalArgumentException) {
                                                        throw IllegalArgumentException(
                                                            "$c: ${e.message}"
                                                        )
                                                    }
                                        }
                                        .toMap()
                                onSave(next)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                error =
                                    if (e is IllegalArgumentException) e.message
                                    else "Could not save budgets. Your saved data is unchanged."
                                return@launch
                            }
                            focus.clearFocus()
                            finishSheet({ sheetState.hide() }, onDismiss)
                        } finally {
                            busy = false
                        }
                    }
                },
                enabled = !busy,
                modifier = Modifier.testTag("save-budgets"),
            )
        }
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipGroup(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, fontSize = 12.sp, color = Muted, modifier = Modifier.padding(start = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
        }
    }
}


@Composable
fun ReceiptThumb(id: String, size: Dp, onClick: () -> Unit) {
    val platform = LocalPlatform.current
    val bitmap by
        produceState<ImageBitmap?>(null, id) {
            value = runCatching { platform.loadPhoto?.invoke(id)?.decodeToImageBitmap() }.getOrNull()
        }
    Box(
        Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(CardHigh).clickable(onClick = onClick).semantics { contentDescription = "Receipt photo" },
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Outlined.ReceiptLong, null, Modifier.size(22.dp), Subtle)
    }
}

@Composable
fun ReceiptViewer(id: String, onDismiss: () -> Unit) {
    val platform = LocalPlatform.current
    val bitmap by produceState<ImageBitmap?>(null, id) { value = runCatching { platform.loadPhoto?.invoke(id)?.decodeToImageBitmap() }.getOrNull() }
    OverlayWindow(onDismiss) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .92f)).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
            val image = bitmap
            if (image != null) Image(image, "Receipt photo", Modifier.fillMaxWidth().padding(16.dp), contentScale = ContentScale.Fit)
            IconButton(onDismiss, Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp)) {
                Icon(Icons.Outlined.Close, "Close receipt", Modifier.size(22.dp), Color.White)
            }
        }
    }
}
