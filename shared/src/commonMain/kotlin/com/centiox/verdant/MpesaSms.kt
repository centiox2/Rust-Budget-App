package com.centiox.verdant

/** The kinds of M-Pesa confirmation messages Verdant understands. */
enum class MpesaKind {
    Send,
    Pochi,
    Paybill,
    BuyGoods,
    Received,
    Withdraw,
    Airtime,
    Deposit,
    /** M-Shwari savings → M-Pesa. */
    FromMshwari,
    /** M-Pesa → M-Shwari savings. */
    ToMshwari,
}

data class MpesaMessage(
    val code: String,
    val kind: MpesaKind,
    /** Minor units (cents). */
    val amount: Long,
    val counterparty: String,
    val account: String?,
    val date: String,
    /** Actual charge from the message, or null when the message does not state it. */
    val fee: Long?,
    val balance: Long?,
    /** M-Shwari balance reported by savings transfers. */
    val savingsBalance: Long? = null,
)

private val amountPattern = "Ksh\\.?\\s?([0-9][0-9,]*(?:\\.[0-9]{1,2})?)"
private val codePattern = Regex("^\\s*([A-Z0-9]{8,12})\\s+[Cc]onfirmed")
private val datePattern = Regex("[Oo]n\\s+(\\d{1,2})/(\\d{1,2})/(\\d{2,4})")
private val feePattern = Regex("Transaction cost,?\\s*$amountPattern")
private val balancePattern = Regex("M-?PESA balance is $amountPattern", RegexOption.IGNORE_CASE)
private val savingsPattern = Regex("M-?Shwari (?:saving account )?balance is $amountPattern", RegexOption.IGNORE_CASE)

private fun ksh(text: String): Long {
    val clean = text.replace(",", "")
    val parts = clean.split('.')
    return parts[0].toLong() * 100 + (parts.getOrNull(1)?.padEnd(2, '0')?.take(2)?.toLong() ?: 0)
}

/** Removes trailing phone numbers (full or masked) and normalises capitalisation. */
fun cleanPayee(raw: String): String {
    val name =
        raw.trim()
            .trimEnd('.', ' ')
            .replace(Regex("\\s+(\\+?254|0)[0-9*]{6,12}$"), "")
            .replace(Regex("\\s+[0-9*]{7,}$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    if (name.isEmpty()) return "M-Pesa"
    return name.split(' ')
        .joinToString(" ") { word ->
            if (word.uppercase() in acronyms) word.uppercase()
            else word.lowercase().replaceFirstChar { it.uppercase() }
        }
        .take(100)
}

private val acronyms =
    setOf("KPLC", "KCB", "NCBA", "DSTV", "GOTV", "NHIF", "SHA", "KRA", "ABSA", "IMB", "ATM", "DTB", "NSSF", "HELB", "KFC", "CBA", "LTD", "PLC", "II")

/** Parses a Safaricom M-Pesa confirmation SMS. Returns null for unsupported or failed messages. */
fun parseMpesaSms(body: String): MpesaMessage? {
    val text = body.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
    val code = codePattern.find(text)?.groupValues?.get(1) ?: return null
    val lower = text.lowercase()
    if ("reversed" in lower || "failed" in lower || "insufficient" in lower) return null
    val dateMatch = datePattern.find(text) ?: return null
    val (d, m, y) = dateMatch.destructured
    val year = if (y.length == 2) "20$y" else y
    val date = "$year-${m.padStart(2, '0')}-${d.padStart(2, '0')}"
    if (!validDate(date)) return null
    val fee = feePattern.find(text)?.groupValues?.get(1)?.let(::ksh)
    val balance = balancePattern.find(text)?.groupValues?.get(1)?.let(::ksh)

    fun result(kind: MpesaKind, amount: String, who: String, account: String? = null) =
        MpesaMessage(code, kind, ksh(amount), cleanPayee(who), account?.trim()?.trimEnd('.'), date, fee, balance)

    val savings = savingsPattern.find(text)?.groupValues?.get(1)?.let(::ksh)
    Regex("$amountPattern transferred from M-?Shwari", RegexOption.IGNORE_CASE).find(text)?.let {
        return result(MpesaKind.FromMshwari, it.groupValues[1], "M-Shwari").copy(savingsBalance = savings)
    }
    Regex("$amountPattern transferred to M-?Shwari", RegexOption.IGNORE_CASE).find(text)?.let {
        return result(MpesaKind.ToMshwari, it.groupValues[1], "M-Shwari").copy(savingsBalance = savings)
    }
    Regex("You have received $amountPattern from (.+?)\\s+on\\s+\\d", RegexOption.IGNORE_CASE).find(text)?.let {
        return result(MpesaKind.Received, it.groupValues[1], it.groupValues[2])
    }
    Regex("You bought $amountPattern of airtime", RegexOption.IGNORE_CASE).find(text)?.let {
        return result(MpesaKind.Airtime, it.groupValues[1], "Airtime")
    }
    Regex("Withdraw $amountPattern from (.+?)\\s+New M-?PESA", RegexOption.IGNORE_CASE).find(text)?.let {
        return result(MpesaKind.Withdraw, it.groupValues[1], it.groupValues[2].substringAfter(" - ").ifBlank { it.groupValues[2] })
    }
    Regex("Give $amountPattern cash to (.+?)\\s+New M-?PESA", RegexOption.IGNORE_CASE).find(text)?.let {
        return result(MpesaKind.Deposit, it.groupValues[1], it.groupValues[2])
    }
    Regex("$amountPattern sent to (.+?) for account (.+?)\\s+on\\s+\\d", RegexOption.IGNORE_CASE).find(text)?.let {
        return result(MpesaKind.Paybill, it.groupValues[1], it.groupValues[2], it.groupValues[3])
    }
    Regex("$amountPattern paid to (.+?)\\.?\\s+on\\s+\\d", RegexOption.IGNORE_CASE).find(text)?.let {
        return result(MpesaKind.BuyGoods, it.groupValues[1], it.groupValues[2])
    }
    Regex("$amountPattern sent to (.+?)\\s+on\\s+\\d", RegexOption.IGNORE_CASE).find(text)?.let {
        val who = it.groupValues[2]
        // Personal transfers include the recipient's phone number; Pochi la Biashara does not.
        val hasPhone = Regex("(\\+?254|0)[0-9*]{6,12}$").containsMatchIn(who.trim())
        return result(if (hasPhone) MpesaKind.Send else MpesaKind.Pochi, it.groupValues[1], who)
    }
    return null
}

fun MpesaKind.feeKind(): String =
    when (this) {
        MpesaKind.Send -> "Send to M-Pesa"
        MpesaKind.Pochi -> "Pochi la Biashara"
        MpesaKind.Paybill -> "Paybill · I pay"
        MpesaKind.BuyGoods -> "Buy Goods till"
        MpesaKind.Received -> "Receive money"
        MpesaKind.Withdraw -> "Agent withdrawal"
        MpesaKind.Airtime,
        MpesaKind.Deposit,
        MpesaKind.FromMshwari,
        MpesaKind.ToMshwari -> "Other / manual"
    }

private val categoryKeywords =
    listOf(
        "Utilities" to listOf("kplc", "kenya power", "water", "zuku", "safaricom home", "postpaid", "dstv", "gotv", "startimes", "airtime", "internet", "faiba", "wifi", "token"),
        "Groceries" to listOf("naivas", "quickmart", "quick mart", "carrefour", "chandarana", "magunas", "cleanshelf", "supermarket", "mini mart", "minimart", "grocer", "butchery", "greens"),
        "Transport" to listOf("uber", "bolt", "little cab", "shell", "totalenergies", "total ", "rubis", "ola ", "fuel", "petrol", "sacco", "matatu", "parking", "ntsa"),
        "Health" to listOf("hospital", "pharmacy", "chemist", "clinic", "medical", "nhif", "sha ", "dental", "lab"),
        "Dining" to listOf("restaurant", "cafe", "café", "java", "kfc", "pizza", "artcaffe", "chicken", "hotel", "eatery", "coffee", "bar ", "grill", "burger"),
        "Entertainment" to listOf("netflix", "showmax", "spotify", "cinema", "imax", "betika", "sportpesa", "games"),
        "Shopping" to listOf("jumia", "kilimall", "shop", "store", "boutique", "fashion", "electronics", "hardware"),
    )

/** Category for a payee: the user's past choice, then earlier records, then keywords. */
fun BudgetData.guessCategory(payee: String, kind: MpesaKind): String {
    val key = payee.lowercase()
    payeeCategories[key]?.takeIf { it in activeCategories() }?.let { return it }
    transactions
        .lastOrNull { it.title.equals(payee, true) && it.type != "transfer" }
        ?.category
        ?.takeIf { it in activeCategories() }
        ?.let { return it }
    if (kind == MpesaKind.Airtime) return "Utilities".takeIf { it in activeCategories() } ?: "Other"
    if (kind == MpesaKind.Received) return "Other"
    val match = categoryKeywords.firstOrNull { (_, words) -> words.any { "$key ".contains(it) } }?.first
    return match?.takeIf { it in activeCategories() } ?: "Other"
}

data class SmsImport(val data: BudgetData, val added: List<Entry>)

private fun uniqueName(existing: List<Account>, base: String): String {
    var name = base
    var n = 2
    while (existing.any { it.name.equals(name, true) }) name = "$base ${n++}"
    return name
}

/**
 * Records new M-Pesa confirmations. Each M-Pesa code becomes one transaction, so importing the
 * same message twice (live receiver + inbox scan) is harmless, and deleted records stay deleted.
 */
fun BudgetData.importMpesaMessages(bodies: List<String>, since: String? = smsSince): SmsImport =
    importMpesaParsed(bodies.mapNotNull(::parseMpesaSms), since)

fun BudgetData.importMpesaParsed(messages: List<MpesaMessage>, since: String? = smsSince): SmsImport {
    val parsed =
        messages
            .distinctBy { it.code }
            .filter { since == null || it.date >= since }
    val known = (transactions.map { it.id } + deleted.map { it.entry.id }).toSet()
    val fresh = parsed.filter { "mpesa-${it.code.lowercase()}" !in known }
    if (fresh.isEmpty()) return SmsImport(this, emptyList())

    var accounts = accounts
    // An untouched default account becomes the M-Pesa account instead of sitting empty.
    if (accounts.none { it.kind == "M-Pesa" && !it.archived }) {
        val idle =
            accounts.singleOrNull()?.takeIf { a ->
                a.kind == "General" && a.openingBalance == 0L && !a.archived &&
                    transactions.none { it.accountId == a.id || it.targetAccountId == a.id } &&
                    recurring.none { it.accountId == a.id }
            }
        if (idle != null) accounts = listOf(idle.copy(name = "M-Pesa", kind = "M-Pesa"))
    }
    val createdMpesa = accounts.firstOrNull { it.kind == "M-Pesa" && !it.archived }.let { it == null || it.openingBalance == 0L && transactions.none { e -> e.accountId == it.id || e.targetAccountId == it.id } }
    val mpesa =
        accounts.firstOrNull { it.kind == "M-Pesa" && !it.archived }
            ?: Account(newId(), uniqueName(accounts, "M-Pesa"), 0, false, "M-Pesa").also { accounts = accounts + it }
    fun cashAccount(): Account =
        accounts.firstOrNull { it.kind == "Cash" && !it.archived }
            ?: Account(newId(), uniqueName(accounts, "Cash"), 0, false, "Cash").also { accounts = accounts + it }

    val existingMshwari = accounts.firstOrNull { !it.archived && it.name.replace("-", "").contains("mshwari", true) }
    var createdMshwari: Account? = null
    fun mshwariAccount(): Account =
        existingMshwari
            ?: createdMshwari
            ?: Account(newId(), uniqueName(accounts, "M-Shwari"), 0, false, "Savings").also {
                createdMshwari = it
                accounts = accounts + it
            }

    var ledger = this.copy(accounts = accounts)
    val added = mutableListOf<Entry>()
    fresh.sortedBy { it.date }.forEach { msg ->
        if (msg.amount !in 1..MAX_AMOUNT) return@forEach
        val feeKind = msg.kind.feeKind()
        val fee =
            when {
                msg.kind == MpesaKind.Received && (msg.fee ?: 0L) == 0L -> null
                msg.fee != null ->
                    TransactionFee(msg.fee, feeKind, true, "M-Pesa SMS", msg.amount, msg.amount, "M-Pesa confirmation ${msg.code}")
                else -> ledger.quoteFee(feeKind, msg.amount)
            }
        val id = "mpesa-${msg.code.lowercase()}"
        val note = "M-Pesa ${msg.code}" + (msg.account?.let { " · account $it" } ?: "")
        val entry =
            when (msg.kind) {
                MpesaKind.Withdraw -> {
                    val cash = cashAccount()
                    ledger = ledger.copy(accounts = accounts)
                    Entry(id, "Cash withdrawal · ${msg.counterparty}".take(100), msg.amount, "transfer", "Other", msg.date, mpesa.id, cash.id, cleared = true, note = note, fee = fee)
                }
                MpesaKind.Deposit -> {
                    val cash = cashAccount()
                    ledger = ledger.copy(accounts = accounts)
                    Entry(id, "Cash deposit · ${msg.counterparty}".take(100), msg.amount, "transfer", "Other", msg.date, cash.id, mpesa.id, cleared = true, note = note, fee = fee)
                }
                MpesaKind.FromMshwari -> {
                    val savings = mshwariAccount()
                    ledger = ledger.copy(accounts = accounts)
                    Entry(id, "From M-Shwari", msg.amount, "transfer", "Other", msg.date, savings.id, mpesa.id, cleared = true, note = note, fee = fee?.takeIf { it.amount > 0 })
                }
                MpesaKind.ToMshwari -> {
                    val savings = mshwariAccount()
                    ledger = ledger.copy(accounts = accounts)
                    Entry(id, "To M-Shwari", msg.amount, "transfer", "Other", msg.date, mpesa.id, savings.id, cleared = true, note = note, fee = fee?.takeIf { it.amount > 0 })
                }
                MpesaKind.Received ->
                    Entry(id, msg.counterparty, msg.amount, "income", ledger.guessCategory(msg.counterparty, msg.kind), msg.date, mpesa.id, cleared = true, note = note, fee = fee)
                else ->
                    Entry(id, msg.counterparty, msg.amount, "expense", ledger.guessCategory(msg.counterparty, msg.kind), msg.date, mpesa.id, cleared = true, note = note, fee = fee)
            }
        if (ledger.transactions.size >= 10_000) return@forEach
        ledger = ledger.withEntry(entry)
        added += entry
    }
    // A brand-new M-Pesa account starts at the balance the latest message reports.
    if (createdMpesa) {
        val latest = fresh.lastOrNull { it.balance != null && added.any { e -> e.id == "mpesa-${it.code.lowercase()}" } }
        if (latest?.balance != null) {
            val computed = ledger.accountBalance(mpesa.id)
            val opening = (latest.balance - computed).coerceIn(-MAX_AMOUNT, MAX_AMOUNT)
            ledger = ledger.copy(accounts = ledger.accounts.map { if (it.id == mpesa.id) it.copy(openingBalance = opening) else it })
        }
    }
    // Remember the balance Safaricom last reported, for the Accounts balance check.
    fresh.sortedBy { it.date }.lastOrNull { it.balance != null }?.let { latest ->
        if (ledger.mpesaReportedOn == null || latest.date >= ledger.mpesaReportedOn!!)
            ledger = ledger.copy(mpesaReported = latest.balance, mpesaReportedOn = latest.date)
    }
    // A brand-new M-Shwari account starts at the savings balance the latest message reports.
    createdMshwari?.let { savings ->
        val latest = fresh.lastOrNull { it.savingsBalance != null && added.any { e -> e.id == "mpesa-${it.code.lowercase()}" } }
        if (latest?.savingsBalance != null) {
            val opening = (latest.savingsBalance - ledger.accountBalance(savings.id)).coerceIn(-MAX_AMOUNT, MAX_AMOUNT)
            ledger = ledger.copy(accounts = ledger.accounts.map { if (it.id == savings.id) it.copy(openingBalance = opening) else it })
        }
    }
    return SmsImport(ledger, added)
}

/** Short human summary for notifications and toasts. */
fun describeImport(entries: List<Entry>, currency: String): String =
    when (entries.size) {
        0 -> "No new M-Pesa transactions."
        1 -> {
            val e = entries.first()
            "${if (e.type == "income") "Received" else if (e.type == "transfer") "Moved" else "Spent"} ${money(e.amount, currency)} · ${e.title}" +
                (e.fee?.takeIf { it.amount > 0 }?.let { " · fee ${money(it.amount, currency)}" } ?: "")
        }
        else -> "${entries.size} M-Pesa transactions recorded · fees ${money(entries.sumOf { it.fee?.amount ?: 0L }, currency)}"
    }

/** M-Pesa records still filed under "Other" whose payee the user has not categorised yet. */
fun BudgetData.needsReview(): List<Entry> =
    transactions
        .filter {
            it.id.startsWith("mpesa-") &&
                it.type != "transfer" &&
                it.category == "Other" &&
                it.title.lowercase() !in payeeCategories
        }
        .sortedByDescending { it.date }

/** Files every record from this payee under [category] and remembers the choice. */
fun BudgetData.categorisePayee(payee: String, category: String): BudgetData {
    require(category in allCategories()) { "Choose an existing category." }
    val key = payee.lowercase().take(100)
    return copy(
        transactions =
            transactions.map {
                if (it.id.startsWith("mpesa-") && it.title.equals(payee, true) && it.type != "transfer" && it.category == "Other")
                    it.copy(category = category, splits = emptyList())
                else it
            },
        payeeCategories = (payeeCategories - key + (key to category)).entries.toList().takeLast(2000).associate { it.key to it.value },
    )
}

/** The account M-Pesa messages are recorded into, if any. */
fun BudgetData.mpesaAccount(): Account? = accounts.firstOrNull { it.kind == "M-Pesa" && !it.archived }

/** Difference between the app's M-Pesa balance and the last balance Safaricom reported. */
fun BudgetData.mpesaDrift(): Long? {
    val account = mpesaAccount() ?: return null
    val reported = mpesaReported ?: return null
    return reported - accountBalance(account.id)
}

data class FeeTip(val amount: Long, val fee: Long, val saving: Long)

/**
 * When an amount sits just above a fee band, sending the band's upper limit is cheaper.
 * Only suggests trims of up to 5% (minimum KES 20) of the amount.
 */
fun BudgetData.feeTip(kind: String, principal: Long): FeeTip? {
    val current = quoteFee(kind, principal) ?: return null
    if (current.amount == 0L || current.bandMin <= 100) return null
    val lower = current.bandMin - 100 // the previous band's upper limit, in cents
    val trim = principal - lower
    if (trim <= 0 || trim > maxOf(principal / 20, 2000)) return null
    val cheaper = quoteFee(kind, lower) ?: return null
    val saving = current.amount - cheaper.amount
    return if (saving > 0) FeeTip(lower, cheaper.amount, saving) else null
}

/** Frequent recent payees with their last amount and category, for one-tap entry. */
fun BudgetData.recentPayees(type: String, limit: Int = 6): List<Entry> =
    transactions
        .filter { it.type == type && daysBetween(it.date, today().toString()) in 0..90 }
        .groupBy { it.title.lowercase() }
        .values
        .sortedWith(compareByDescending<List<Entry>> { it.size }.thenByDescending { rows -> rows.maxOf { it.date } })
        .take(limit)
        .map { rows -> rows.maxBy { it.date } }
