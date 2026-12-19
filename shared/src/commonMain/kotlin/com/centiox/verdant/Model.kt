@file:OptIn(kotlin.time.ExperimentalTime::class)

package com.centiox.verdant

import kotlin.random.Random
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

val categories =
    listOf(
        "Groceries",
        "Dining",
        "Transport",
        "Shopping",
        "Utilities",
        "Health",
        "Entertainment",
        "Other",
        "Transaction fees",
    )
val currencies = listOf("KES", "USD", "EUR", "GBP", "INR", "UGX", "TZS", "NGN", "ZAR", "CAD", "AUD")
const val MAX_AMOUNT = 100_000_000_000L
const val DEFAULT_BACKGROUND = "#67A642"
const val MIN_MONTH = "0001-01"
const val MAX_MONTH = "9999-12"

fun today(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())

fun currentMonth(): String = today().toString().take(7)

fun newId(): String =
    Random.nextLong().toULong().toString(16) + Random.nextLong().toULong().toString(16)

fun monthLabel(month: String): String {
    val date = LocalDate.parse("$month-01")
    return "${date.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${date.year}"
}

fun shiftMonth(month: String, delta: Int): String {
    val date = LocalDate.parse("$month-01")
    val index = ((date.year - 1) * 12L + date.month.ordinal + delta).coerceIn(0, 9999 * 12L - 1)
    return "${(index / 12 + 1).toString().padStart(4, '0')}-${(index % 12 + 1).toString().padStart(2, '0')}"
}

@Serializable
data class Entry(
    val id: String = newId(),
    val title: String,
    val amount: Long,
    val type: String,
    val category: String,
    val date: String,
    val accountId: String = "main",
    val targetAccountId: String? = null,
    val splits: List<Split> = emptyList(),
    val cleared: Boolean = false,
    val note: String = "",
    val fee: TransactionFee? = null,
    /** Ids of receipt photos stored privately on the device (not included in backups). */
    val attachments: List<String> = emptyList(),
)

@Serializable
data class BudgetData(
    val version: Int = 2,
    val name: String = "",
    val currency: String = "USD",
    val onboarded: Boolean = false,
    val transactions: List<Entry> = emptyList(),
    val budgets: Map<String, Map<String, Long>> = emptyMap(),
    val backgroundColor: String = DEFAULT_BACKGROUND,
    val animateBackground: Boolean = true,
    val accounts: List<Account> = listOf(Account()),
    val categorySettings: List<CategorySetting> = emptyList(),
    val recurring: List<Recurring> = emptyList(),
    val goals: List<SavingsGoal> = emptyList(),
    val templates: List<EntryTemplate> = emptyList(),
    val deleted: List<DeletedEntry> = emptyList(),
    val budgetCycle: String = "monthly",
    val payday: Int = 1,
    val rollover: Boolean = false,
    val hideBalances: Boolean = false,
    val reducedMotion: Boolean = false,
    val haptics: Boolean = false,
    val appLock: Boolean = false,
    val reminders: Boolean = false,
    val backupReminder: Boolean = true,
    val lastBackupDate: String? = null,
    val lastExpenseCategory: String = "Other",
    val lastIncomeCategory: String = "Other",
    val lastAccountId: String = "main",
    val entryDraft: EntryDraft? = null,
    val mpesaFeesDefault: Boolean = true,
    val lastMpesaFeeKind: String = "Send to M-Pesa",
    /** Fee bands the user edited; kinds not listed here use [defaultTariff]. */
    val customTariff: List<TariffBand> = emptyList(),
    /** Record M-Pesa confirmation SMS messages automatically (Android). */
    val smsImport: Boolean = false,
    /** Messages dated before this day are ignored by the SMS importer. */
    val smsSince: String? = null,
    /** Payee name → category learned from the user's corrections. */
    val payeeCategories: Map<String, String> = emptyMap(),
    /** Latest M-Pesa balance stated in a confirmation SMS, and the day it was reported. */
    val mpesaReported: Long? = null,
    val mpesaReportedOn: String? = null,
    val debts: List<Debt> = emptyList(),
    /** "dark", "light" or "system". */
    val theme: String = "dark",
    /** "en" or "sw". */
    val language: String = "en",
    val lastSmsScan: ScanSummary? = null,
    /** Payees whose bill suggestion the user dismissed. */
    val dismissedBills: List<String> = emptyList(),
    /** True while a sample ledger is shown and the real one is set aside. */
    val sampleMode: Boolean = false,
)

data class Totals(
    val income: Long,
    val spent: Long,
    val balance: Long,
    val byCategory: Map<String, Long>,
)

/** A stable entry ID makes a retry after activity recreation idempotent. */
fun BudgetData.withEntry(entry: Entry): BudgetData =
    copy(
        transactions =
            if (transactions.any { it.id == entry.id })
                transactions.map { if (it.id == entry.id) entry else it }
            else transactions + entry
    )

fun parseAmount(text: String): Long {
    val value = text.trim().replace(',', '.')
    require(Regex("(?:[0-9]+(?:\\.[0-9]{0,2})?|\\.[0-9]{1,2})").matches(value)) {
        "Use a positive amount with up to 2 decimal places."
    }
    val parts = value.split('.')
    val whole = requireNotNull(parts[0].ifEmpty { "0" }.toLongOrNull()) { "Amount is too large." }
    require(whole <= MAX_AMOUNT / 100) { "Amount is too large." }
    val minor = parts.getOrElse(1) { "" }.padEnd(2, '0').toLong()
    val result = whole * 100 + minor
    require(result in 1..MAX_AMOUNT) { "Amount must be between 0.01 and 1 billion." }
    return result
}

fun amountInput(value: Long): String = "${value / 100}.${(value % 100).toString().padStart(2, '0')}"

fun currencySymbol(currency: String): String =
    when (currency) {
        "USD" -> "$"
        "EUR" -> "€"
        "GBP" -> "£"
        "INR" -> "₹"
        "NGN" -> "₦"
        "ZAR" -> "R\u00A0"
        "CAD" -> "CA$"
        "AUD" -> "A$"
        "UGX" -> "USh\u00A0"
        "TZS" -> "TSh\u00A0"
        else -> "KES\u00A0"
    }

fun money(value: Long, currency: String): String {
    val absolute = if (value < 0) -value else value
    val whole = (absolute / 100).toString().reversed().chunked(3).joinToString(",").reversed()
    return "${if (value < 0) "−" else ""}${currencySymbol(currency)}$whole.${(absolute % 100).toString().padStart(2, '0')}"
}

fun validate(data: BudgetData): BudgetData {
    require(Regex("#[0-9a-fA-F]{6}").matches(data.backgroundColor)) {
        "Invalid background color. Use a six-digit hex color."
    }
    require(
        data.version in 1..2 &&
            data.name.length <= 50 &&
            (!data.onboarded || data.name.isNotBlank()) &&
            data.currency in currencies
    ) {
        "Unsupported or invalid Verdant backup."
    }
    require(data.transactions.size <= 10_000) { "A ledger can contain up to 10,000 transactions." }
    require(data.transactions.mapTo(HashSet()) { it.id }.size == data.transactions.size) {
        "Duplicate transaction IDs."
    }
    val categorySet = data.allCategories().toHashSet()
    data.transactions.forEach {
        require(
            it.id.isNotBlank() &&
                it.id.length <= 80 &&
                it.title.isNotBlank() &&
                it.title.length <= 100 &&
                it.amount in 1..MAX_AMOUNT &&
                (it.type == "income" || it.type == "expense" || it.type == "transfer") &&
                it.category in categorySet
        ) {
            "Invalid transaction."
        }
        require(validDate(it.date)) { "Invalid transaction date." }
    }
    data.budgets.forEach { (month, limits) ->
        require(validBudgetKey(month)) { "Invalid budget month." }
        limits.forEach { (category, amount) ->
            require(category in categorySet && amount in 1..MAX_AMOUNT) {
                "Invalid category budget."
            }
        }
    }
    validateFeatures(data)
    return data
}

fun totals(data: BudgetData, month: String): Totals {
    val rows = data.index.month(month)
    return Totals(
        rows.filter { it.type == "income" }.sumOf { it.amount },
        rows.filter { it.type == "expense" }.sumOf { it.amount } +
            rows.sumOf { it.fee?.amount ?: 0 },
        data.accounts.sumOf { data.index.balances[it.id] ?: 0L },
        data.allCategories().associateWith { c -> rows.sumOf { it.spentIn(c) } },
    )
}

fun filteredTransactions(
    data: BudgetData,
    month: String,
    query: String = "",
    type: String = "all",
    category: String? = null,
): List<Entry> =
    (if (month.length == 7) data.index.month(month) else data.index.sorted)
        .asReversed()
        .filter {
            it.date.startsWith(month) &&
                (type == "all" || it.type == type) &&
                (category == null ||
                    it.category == category ||
                    it.splits.any { split -> split.category == category }) &&
                "${it.title} ${it.category} ${it.note} ${it.splits.joinToString { split -> split.category }}"
                    .contains(query.trim(), true)
        }

fun BudgetData.withPreviousMonthLimits(month: String): BudgetData {
    require(budgets[month].isNullOrEmpty()) { "This month already has budget limits." }
    val previous = budgets[shiftMonth(month, -1)]
    require(!previous.isNullOrEmpty()) { "There are no limits to copy from last month." }
    return copy(budgets = budgets + (month to previous.toMap()))
}

/** Exported backups are pretty-printed so people can read them. */
private val backupJson = Json {
    prettyPrint = true
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/** The on-device ledger is compact: about a third smaller and faster to write on every save. */
private val ledgerJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

private const val MAX_LEDGER_CHARS = 16_000_000

/** A readable backup file for export. */
fun encodeBackup(data: BudgetData): String {
    val text = backupJson.encodeToString(validate(data))
    require(text.length <= MAX_LEDGER_CHARS) {
        "This ledger is too large to export. Export and archive older records first."
    }
    return text
}

/** The private storage format written on every save. */
fun encodeLedger(data: BudgetData): String {
    val text = ledgerJson.encodeToString(validate(data))
    require(text.length <= MAX_LEDGER_CHARS) {
        "This ledger is too large to save. Export and archive older records first."
    }
    return text
}

/**
 * Reads the app's own storage file: a single streaming decode, still fully validated. Anything
 * unexpected (older formats, damaged files) falls back to the strict backup reader.
 */
fun decodeLedger(raw: String): BudgetData =
    try {
        validate(ledgerJson.decodeFromString(BudgetData.serializer(), raw)).copy(version = 2)
    } catch (_: Exception) {
        decodeBackup(raw)
    }

fun decodeBackup(raw: String): BudgetData {
    require(raw.length <= MAX_LEDGER_CHARS * 2) { "Backup is too large." }
    val cleaned = raw.trim().removePrefix("\uFEFF")
    val fields =
        try {
            backupJson.parseToJsonElement(cleaned).jsonObject
        } catch (_: Exception) {
            throw IllegalArgumentException("Choose a valid Verdant JSON backup.")
        }
    require(
        fields.keys.containsAll(
            listOf("version", "name", "currency", "onboarded", "transactions", "budgets")
        )
    ) {
        "This is not a complete Verdant backup."
    }
    val parsed =
        try {
            fields.getValue("transactions").jsonArray.forEach { item ->
                require(
                    item.jsonObject.keys.containsAll(
                        listOf("id", "title", "amount", "type", "category", "date")
                    )
                ) {
                    "Incomplete transaction."
                }
            }
            // Decode the already-parsed tree instead of parsing the text a second time.
            backupJson.decodeFromJsonElement(BudgetData.serializer(), kotlinx.serialization.json.JsonObject(fields))
        } catch (_: Exception) {
            throw IllegalArgumentException(
                "The backup contains an invalid or incomplete transaction."
            )
        }
    return validate(parsed).copy(version = 2)
}

interface BudgetStorage {
    suspend fun read(): String?

    suspend fun write(json: String)

    suspend fun delete() {}
}

class BudgetRepository(private val storage: BudgetStorage, private val stash: BudgetStorage? = null) {
    private val mutex = Mutex()
    private var initialized = false
    private val mutableData = MutableStateFlow(BudgetData())

    /** The ledger the interface shows. Its [BudgetData.entryDraft] is always null; see [draft]. */
    val data = mutableData.asStateFlow()

    /**
     * The unfinished transaction, kept apart from [data] so that typing in the entry form doesn't
     * make every screen recompose. It is still saved inside the ledger file.
     */
    private val mutableDraft = MutableStateFlow<EntryDraft?>(null)
    val draft = mutableDraft.asStateFlow()

    /** The ledger as stored: what the screens show plus the draft. */
    private fun stored() = mutableData.value.copy(entryDraft = mutableDraft.value)

    private fun publish(next: BudgetData) {
        mutableDraft.value = next.entryDraft
        mutableData.value = if (next.entryDraft == null) next else next.copy(entryDraft = null)
    }

    suspend fun load() = mutex.withLock { readCurrent() }

    /** Loads the ledger unless it is already in memory (avoids decoding it twice at start-up). */
    suspend fun ensureLoaded() = mutex.withLock { if (!initialized) readCurrent() }

    private suspend fun readCurrent() {
        val raw = storage.read()
        publish(withContext(Dispatchers.Default) { raw?.let(::decodeLedger) ?: BudgetData() })
        initialized = true
    }

    /**
     * Shows [next] straight away, then writes it. If the write fails the previous ledger comes back
     * and the error is reported, so the screen never shows data that isn't saved.
     */
    private suspend fun commit(next: BudgetData) {
        val encoded = withContext(Dispatchers.Default) { encodeLedger(next) }
        val before = stored()
        withContext(NonCancellable) {
            publish(next)
            initialized = true
            try {
                storage.write(encoded)
            } catch (e: Throwable) {
                publish(before)
                throw e
            }
        }
    }

    /** Also safe when an Android document result arrives before the new activity loads its UI. */
    suspend fun snapshot(): String =
        mutex.withLock {
            if (!initialized) readCurrent()
            withContext(Dispatchers.Default) { encodeBackup(stored()) }
        }

    /** The current ledger, loading it first if needed. */
    suspend fun current(): BudgetData =
        mutex.withLock {
            if (!initialized) readCurrent()
            mutableData.value
        }

    suspend fun update(transform: (BudgetData) -> BudgetData) =
        mutex.withLock {
            if (!initialized) readCurrent()
            val next = transform(stored())
            commit(
                next.copy(
                    deleted =
                        next.deleted
                            .filter { daysBetween(it.deletedOn, today().toString()) <= 30 }
                            .takeLast(200)
                )
            )
        }

    /** Saves the unfinished transaction without touching what the screens show. */
    suspend fun updateDraft(draft: EntryDraft?) =
        mutex.withLock {
            if (!initialized) readCurrent()
            val accepted = stored().acceptDraft(draft).entryDraft
            if (accepted == mutableDraft.value) return@withLock
            val encoded = withContext(Dispatchers.Default) { encodeLedger(mutableData.value.copy(entryDraft = accepted)) }
            val before = mutableDraft.value
            withContext(NonCancellable) {
                mutableDraft.value = accepted
                try {
                    storage.write(encoded)
                } catch (e: Throwable) {
                    mutableDraft.value = before
                    throw e
                }
            }
        }

    suspend fun restore(raw: String) {
        val imported = withContext(Dispatchers.Default) { decodeBackup(raw) }
        // A recovery restore must also work when the existing file cannot be decrypted.
        mutex.withLock {
            commit(imported.copy(appLock = false, sampleMode = false))
            stash?.delete()
        }
    }

    suspend fun reset() =
        mutex.withLock {
            commit(BudgetData())
            stash?.delete()
        }

    val supportsSampleMode: Boolean
        get() = stash != null

    /** Sets the real ledger aside and loads a detailed sample built from it. */
    suspend fun enterSample(build: (BudgetData) -> BudgetData) =
        mutex.withLock {
            val store = requireNotNull(stash) { "Sample mode isn't available here." }
            if (!initialized) readCurrent()
            val real = stored()
            require(!real.sampleMode) { "Sample data is already showing." }
            store.write(withContext(Dispatchers.Default) { encodeLedger(real) })
            commit(build(real).copy(sampleMode = true))
        }

    /** Brings back the real ledger exactly as it was before sample mode. */
    suspend fun exitSample() =
        mutex.withLock {
            val store = requireNotNull(stash) { "Sample mode isn't available here." }
            val raw = store.read() ?: error("Your saved ledger could not be found. Restore a backup if needed.")
            val real = withContext(Dispatchers.Default) { decodeBackup(raw) }
            commit(real.copy(sampleMode = false))
            store.delete()
        }
}

fun sampleData(name: String, currency: String): BudgetData {
    val now = today()
    val month = currentMonth()
    val previous = shiftMonth(month, -1)
    val scale = if (currency in listOf("KES", "UGX", "TZS", "NGN", "INR")) 100L else 1L
    var counter = 0
    fun entry(type: String, title: String, amount: Long, category: String, daysAgo: Int, account: String = "main", fee: Long = 0) =
        Entry(
            id = "sample-${counter++}",
            title = title,
            amount = amount * scale,
            type = type,
            category = category,
            date = now.minus(daysAgo, DateTimeUnit.DAY).toString(),
            accountId = account,
            cleared = daysAgo > 2,
            fee =
                if (currency == "KES" && fee > 0)
                    TransactionFee(fee * 100, "Send to M-Pesa", true, "M-Pesa SMS", amount * scale, amount * scale, "Sample")
                else null,
        )
    val limits =
        mapOf("Groceries" to 50000L, "Dining" to 20000L, "Transport" to 18000L, "Shopping" to 30000L, "Utilities" to 25000L)
            .mapValues { it.value * scale }
    val rows =
        listOf(
            entry("income", "Monthly salary", 4200_00, "Other", now.day - 1),
            entry("expense", "Fresh market", 68_40, "Groceries", 0, "mpesa", 7),
            entry("expense", "Coffee & company", 12_50, "Dining", 1, "mpesa"),
            entry("expense", "City commute", 24_00, "Transport", 2, "mpesa", 7),
            entry("expense", "Weekly groceries", 82_35, "Groceries", 4),
            entry("expense", "Internet bill", 59_99, "Utilities", 6, "mpesa", 13),
            entry("expense", "A little something", 89_00, "Shopping", 8),
            entry("income", "Freelance project", 650_00, "Other", 10, "mpesa"),
            entry("expense", "Dinner with friends", 46_50, "Dining", 12, "mpesa"),
            entry("expense", "Pharmacy", 18_20, "Health", 15, "mpesa", 7),
            entry("expense", "Cinema night", 22_00, "Entertainment", 19),
            entry("expense", "Fuel", 55_00, "Transport", 23),
            entry("expense", "Supermarket run", 120_45, "Groceries", 27, "mpesa", 23),
            entry("expense", "Electricity tokens", 40_00, "Utilities", 31, "mpesa", 7),
            entry("income", "Monthly salary", 4200_00, "Other", now.day + 30),
            entry("expense", "New shoes", 140_00, "Shopping", 36),
            entry("expense", "Brunch", 31_60, "Dining", 40),
        )
    return BudgetData(
        name = name,
        currency = currency,
        onboarded = true,
        accounts =
            listOf(
                Account("main", if (currency == "KES") "Bank" else "Main account", 1200_00 * scale, kind = if (currency == "KES") "Bank" else "General"),
                Account("mpesa", if (currency == "KES") "M-Pesa" else "Wallet", 150_00 * scale, kind = if (currency == "KES") "M-Pesa" else "Cash"),
            ),
        budgets = mapOf(month to limits, previous to limits),
        recurring =
            listOf(
                Recurring(title = "Rent", amount = 950_00 * scale, category = "Utilities", nextDate = now.plus(4, DateTimeUnit.DAY).toString()),
                Recurring(title = "Streaming", amount = 12_99 * scale, category = "Entertainment", nextDate = now.plus(9, DateTimeUnit.DAY).toString()),
            ),
        goals = listOf(SavingsGoal(name = "Emergency fund", target = 3000_00 * scale, contributions = listOf(Contribution(amount = 1150_00 * scale, date = now.toString())))),
        transactions = rows,
        lastAccountId = "main",
    )
}
