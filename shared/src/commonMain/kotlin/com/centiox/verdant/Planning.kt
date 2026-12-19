package com.centiox.verdant

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlinx.datetime.*
import kotlinx.serialization.Serializable

// =============================================================================================
// Smart search (23)
// =============================================================================================

data class SmartQuery(
    val terms: List<String> = emptyList(),
    val min: Long? = null,
    val max: Long? = null,
    val from: String? = null,
    val to: String? = null,
    val type: String? = null,
    val category: String? = null,
    val feesOnly: Boolean = false,
    /** Human-readable description of each understood filter. */
    val chips: List<String> = emptyList(),
) {
    val hasDates: Boolean
        get() = from != null || to != null

    val isEmpty: Boolean
        get() = terms.isEmpty() && min == null && max == null && !hasDates && type == null && category == null && !feesOnly
}

private val monthNames =
    listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")

private fun smartAmount(token: String): Long? {
    val t = token.lowercase().replace(",", "").removePrefix("kes").removePrefix("ksh").trim()
    val multiplier =
        when {
            t.endsWith("k") -> 1_000.0
            t.endsWith("m") -> 1_000_000.0
            else -> 1.0
        }
    val number = t.trimEnd('k', 'm').toDoubleOrNull() ?: return null
    if (number < 0 || number * multiplier > MAX_AMOUNT / 100) return null
    return (number * multiplier * 100).roundToLong()
}

/**
 * Understands searches like "kplc last 3 months", "over 5k", "fees november", "dining this week",
 * "between 1000 and 2000". Anything not understood is searched as text.
 */
fun BudgetData.parseSmartQuery(raw: String, now: LocalDate = today()): SmartQuery {
    var words = raw.lowercase().replace(Regex("\\s+"), " ").trim().split(' ').filter { it.isNotBlank() }.toMutableList()
    if (words.isEmpty()) return SmartQuery()
    var q = SmartQuery()
    val chips = mutableListOf<String>()
    fun take(n: Int, at: Int) = repeat(n) { words.removeAt(at) }

    // Categories, longest names first so "transaction fees" wins over "fees".
    val text = words.joinToString(" ")
    allCategories().sortedByDescending { it.length }.firstOrNull { c -> Regex("(^| )${Regex.escape(c.lowercase())}( |$)").containsMatchIn(text) }?.let { c ->
        val parts = c.lowercase().split(' ')
        val at = (0..words.size - parts.size).firstOrNull { i -> words.subList(i, i + parts.size) == parts }
        if (at != null) {
            take(parts.size, at)
            q = q.copy(category = c)
            chips += c
        }
    }
    var i = 0
    while (i < words.size) {
        val w = words[i]
        val next = words.getOrNull(i + 1)
        val third = words.getOrNull(i + 2)
        when {
            (w == "over" || w == "above" || w == "min") && next != null && smartAmount(next) != null -> {
                q = q.copy(min = smartAmount(next)); chips += "Over ${money(q.min!!, currency)}"; take(2, i)
            }
            (w == "under" || w == "below" || w == "max") && next != null && smartAmount(next) != null -> {
                q = q.copy(max = smartAmount(next)); chips += "Under ${money(q.max!!, currency)}"; take(2, i)
            }
            (w == "more" || w == "less") && next == "than" && third != null && smartAmount(third) != null -> {
                q = if (w == "more") q.copy(min = smartAmount(third)) else q.copy(max = smartAmount(third))
                chips += (if (w == "more") "Over " else "Under ") + money(smartAmount(third)!!, currency)
                take(3, i)
            }
            w.startsWith(">") && smartAmount(w.drop(1)) != null -> {
                q = q.copy(min = smartAmount(w.drop(1))); chips += "Over ${money(q.min!!, currency)}"; take(1, i)
            }
            w.startsWith("<") && smartAmount(w.drop(1)) != null -> {
                q = q.copy(max = smartAmount(w.drop(1))); chips += "Under ${money(q.max!!, currency)}"; take(1, i)
            }
            w == "between" && next != null && third == "and" && words.getOrNull(i + 3)?.let(::smartAmount) != null && smartAmount(next) != null -> {
                val a = smartAmount(next)!!
                val b = smartAmount(words[i + 3])!!
                q = q.copy(min = minOf(a, b), max = maxOf(a, b))
                chips += "${money(minOf(a, b), currency)}–${money(maxOf(a, b), currency)}"
                take(4, i)
            }
            w == "today" -> { q = q.copy(from = now.toString(), to = now.toString()); chips += "Today"; take(1, i) }
            w == "yesterday" -> {
                val d = now.minus(1, DateTimeUnit.DAY).toString(); q = q.copy(from = d, to = d); chips += "Yesterday"; take(1, i)
            }
            (w == "this" || w == "last") && next in listOf("week", "month", "year") -> {
                val start =
                    when (next) {
                        "week" -> now.minus(now.dayOfWeek.ordinal, DateTimeUnit.DAY)
                        "month" -> LocalDate(now.year, now.month, 1)
                        else -> LocalDate(now.year, 1, 1)
                    }
                val unit = when (next) { "week" -> DateTimeUnit.WEEK; "month" -> DateTimeUnit.MONTH; else -> DateTimeUnit.YEAR }
                if (w == "this") q = q.copy(from = start.toString(), to = now.toString())
                else q = q.copy(from = start.minus(1, unit).toString(), to = start.minus(1, DateTimeUnit.DAY).toString())
                chips += "${w.replaceFirstChar { it.uppercase() }} $next"
                take(2, i)
            }
            (w == "last" || w == "past") && next?.toIntOrNull() != null && third?.trimEnd('s') in listOf("day", "week", "month", "year") -> {
                val n = next.toInt().coerceIn(1, 120)
                val unit = when (third!!.trimEnd('s')) { "day" -> DateTimeUnit.DAY; "week" -> DateTimeUnit.WEEK; "month" -> DateTimeUnit.MONTH; else -> DateTimeUnit.YEAR }
                q = q.copy(from = now.minus(n, unit).plus(1, DateTimeUnit.DAY).toString(), to = now.toString())
                chips += "Last $n ${third.trimEnd('s')}${if (n == 1) "" else "s"}"
                take(3, i)
            }
            monthNames.any { it == w || it.take(3) == w } || w == "sept" -> {
                val m = monthNames.indexOfFirst { it == w || it.take(3) == w.take(3) } + 1
                val year =
                    next?.toIntOrNull()?.takeIf { it in 2000..2100 }
                        ?: if (m > now.month.ordinal + 1) now.year - 1 else now.year
                val first = LocalDate(year, m, 1)
                q = q.copy(from = first.toString(), to = first.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY).toString())
                chips += monthLabel(first.toString().take(7))
                take(if (next?.toIntOrNull() in 2000..2100) 2 else 1, i)
            }
            w in listOf("fee", "fees", "charges", "charge", "cost", "costs") -> { q = q.copy(feesOnly = true); chips += "With fees"; take(1, i) }
            w in listOf("income", "received", "earned") -> { q = q.copy(type = "income"); chips += "Income"; take(1, i) }
            w in listOf("expense", "expenses", "spent", "spending", "paid") -> { q = q.copy(type = "expense"); chips += "Expenses"; take(1, i) }
            w in listOf("transfer", "transfers", "moved") -> { q = q.copy(type = "transfer"); chips += "Transfers"; take(1, i) }
            else -> i++
        }
    }
    return q.copy(terms = words.filter { it.length > 0 }, chips = chips)
}

fun Entry.matches(q: SmartQuery, data: BudgetData): Boolean {
    if (q.type != null && type != q.type) return false
    if (q.category != null && category != q.category && splits.none { it.category == q.category } &&
        !(q.category == FEE_CATEGORY && (fee?.amount ?: 0) > 0)) return false
    if (q.min != null && amount < q.min) return false
    if (q.max != null && amount > q.max) return false
    if (q.from != null && date < q.from) return false
    if (q.to != null && date > q.to) return false
    if (q.feesOnly && (fee?.amount ?: 0L) <= 0L) return false
    if (q.terms.isEmpty()) return true
    val haystack =
        "$title $category $note ${data.accountName(accountId)} ${targetAccountId?.let(data::accountName).orEmpty()} ${splits.joinToString { it.category }} ${amountInput(amount)}"
            .lowercase()
    return q.terms.all { it in haystack }
}

// =============================================================================================
// Bill detection (10)
// =============================================================================================

data class BillSuggestion(
    val payee: String,
    val amount: Long,
    val category: String,
    val accountId: String,
    val nextDate: String,
    val months: Int,
)

/** Payees paid at a similar amount in at least three different months (or two, same day). */
fun BudgetData.billSuggestions(now: LocalDate = today()): List<BillSuggestion> {
    val since = now.minus(6, DateTimeUnit.MONTH).toString()
    val known = recurring.map { it.title.lowercase() }.toSet() + dismissedBills.toSet()
    return index.range(since, now.plus(1, DateTimeUnit.DAY).toString())
        .filter { it.type == "expense" && it.title.isNotBlank() }
        .groupBy { it.title.lowercase() }
        .filterKeys { it !in known }
        .mapNotNull { (_, rows) ->
            val grouped = rows.groupBy { it.date.take(7) }
            // Bills are paid about once a month; frequent everyday payees are not bills.
            if (grouped.values.any { it.size > 2 } || rows.size > grouped.size * 3 / 2) return@mapNotNull null
            val byMonth = grouped.mapValues { (_, r) -> r.maxBy { it.amount } }
            if (byMonth.size < 2) return@mapNotNull null
            val amounts = byMonth.values.map { it.amount }.sorted()
            val median = amounts[amounts.size / 2]
            if (amounts.any { abs(it - median) > median / 4 }) return@mapNotNull null
            val days = byMonth.values.map { it.date.takeLast(2).toInt() }.sorted()
            val sameDay = days.last() - days.first() <= 5
            if (byMonth.size < 3 && !sameDay) return@mapNotNull null
            // Only consecutive-ish activity counts as a monthly bill.
            val latest = byMonth.values.maxBy { it.date }
            if (daysBetween(latest.date, now.toString()) > 45) return@mapNotNull null
            val day = days[days.size / 2]
            var next = LocalDate.parse(latest.date.take(7) + "-01").plus(1, DateTimeUnit.MONTH)
            fun onDay(month: LocalDate): LocalDate {
                val last = month.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY).day
                return LocalDate(month.year, month.month, minOf(day, last))
            }
            while (onDay(next) < now) next = next.plus(1, DateTimeUnit.MONTH)
            BillSuggestion(latest.title, median, latest.category, latest.accountId, onDay(next).toString(), byMonth.size)
        }
        .sortedByDescending { it.months }
        .take(5)
}

fun BudgetData.acceptBill(s: BillSuggestion): BudgetData =
    copy(
        recurring =
            recurring +
                Recurring(
                    title = s.payee,
                    amount = s.amount,
                    category = s.category.takeIf { it in allCategories() } ?: "Other",
                    accountId = s.accountId.takeIf { id -> accounts.any { it.id == id } } ?: accounts.first { !it.archived }.id,
                    nextDate = s.nextDate,
                )
    )

fun BudgetData.dismissBill(payee: String): BudgetData =
    copy(dismissedBills = (dismissedBills + payee.lowercase().take(100)).distinct().takeLast(500))

// =============================================================================================
// Debts and loans (11)
// =============================================================================================

@Serializable
data class Debt(
    val id: String = newId(),
    val person: String,
    /** true: they owe me (I lent). false: I owe them (I borrowed). */
    val lent: Boolean,
    val amount: Long,
    val date: String,
    val dueDate: String? = null,
    val note: String = "",
    val payments: List<Contribution> = emptyList(),
) {
    val paid: Long
        get() = payments.sumOf { it.amount }

    val remaining: Long
        get() = (amount - paid).coerceAtLeast(0)

    val settled: Boolean
        get() = remaining == 0L
}

fun validateDebts(debts: List<Debt>) {
    require(debts.size <= 500 && debts.map { it.id }.distinct().size == debts.size) { "Invalid debts." }
    debts.forEach { d ->
        require(
            d.person.isNotBlank() && d.person.length <= 60 && d.amount in 1..MAX_AMOUNT && validDate(d.date) &&
                (d.dueDate == null || validDate(d.dueDate)) && d.note.length <= 500 && d.payments.size <= 1000 &&
                d.payments.all { it.amount in 1..MAX_AMOUNT && validDate(it.date) } && d.paid <= MAX_AMOUNT
        ) {
            "Invalid debt record."
        }
    }
}

data class DebtSummary(val owedToMe: Long, val iOwe: Long, val overdue: Int)

fun BudgetData.debtSummary(now: LocalDate = today()): DebtSummary =
    DebtSummary(
        debts.filter { it.lent }.sumOf { it.remaining },
        debts.filter { !it.lent }.sumOf { it.remaining },
        debts.count { !it.settled && it.dueDate != null && it.dueDate < now.toString() },
    )

/** Equal monthly payments that clear [debt] by its due date. */
fun Debt.monthlyToClear(now: LocalDate = today()): Long? {
    val due = dueDate ?: return null
    if (settled || due < now.toString()) return null
    val months = ((daysBetween(now.toString(), due) + 29) / 30).coerceAtLeast(1)
    return (remaining + months - 1) / months
}

// =============================================================================================
// Monthly report (14)
// =============================================================================================

data class CategoryChange(val category: String, val now: Long, val before: Long)

data class MonthlyReport(
    val month: String,
    val spent: Long,
    val previousSpent: Long,
    val income: Long,
    val fees: Long,
    val transactions: Int,
    val top: List<Pair<String, Long>>,
    val rise: CategoryChange?,
    val drop: CategoryChange?,
    val withinBudget: List<String>,
    val overBudget: List<String>,
    val saved: Long,
    val tip: String,
) {
    val net: Long
        get() = income - spent
}

fun BudgetData.monthlyReport(month: String): MonthlyReport {
    val now = totals(this, month)
    val before = totals(this, shiftMonth(month, -1))
    val changes =
        allCategories()
            .map { CategoryChange(it, now.byCategory[it] ?: 0, before.byCategory[it] ?: 0) }
            .filter { it.now > 0 || it.before > 0 }
    val rise = changes.filter { it.now > it.before }.maxByOrNull { it.now - it.before }
    val drop = changes.filter { it.now < it.before }.maxByOrNull { it.before - it.now }
    val limits = budgets[month].orEmpty()
    val period = periodFromKey(month)
    val within = limits.filter { (c, l) -> periodSpending(period, c) <= l }.keys.toList()
    val over = limits.keys.filter { it !in within }
    val rows = index.month(month)
    val fees = rows.sumOf { it.fee?.amount ?: 0L }
    val saved = goals.sumOf { g -> g.contributions.filter { it.date.startsWith(month) }.sumOf { it.amount } }
    val tip =
        when {
            now.income > 0 && now.spent > now.income ->
                "You spent ${money(now.spent - now.income, currency)} more than you earned. Pick one category to trim next month."
            over.isNotEmpty() -> "${over.first()} went over its limit. Raise the limit or watch it earlier in the month."
            fees >= 50_000 / 10 && currency == "KES" ->
                "M-Pesa fees cost you ${money(fees, currency)}. Sending fewer, larger amounts — and round figures just under a band — keeps them down."
            rise != null && rise.before > 0 && rise.now - rise.before >= rise.before / 4 ->
                "${rise.category} rose ${((rise.now - rise.before) * 100 / rise.before)}% from last month."
            limits.isEmpty() && now.spent > 0 -> "Set a budget for your top category, ${changes.maxByOrNull { it.now }?.category ?: "spending"}, to stay ahead."
            now.income > now.spent && now.income > 0 ->
                "You kept ${((now.income - now.spent) * 100 / now.income)}% of your income. Consider moving part of it to savings."
            else -> "Record every payment — turning on M-Pesa SMS import does it for you."
        }
    return MonthlyReport(
        month,
        now.spent,
        before.spent,
        now.income,
        fees,
        rows.size,
        allCategories().map { it to (now.byCategory[it] ?: 0L) }.filter { it.second > 0 }.sortedByDescending { it.second }.take(3),
        rise,
        drop,
        within,
        over,
        saved,
        tip,
    )
}

// =============================================================================================
// Cash-flow forecast (15)
// =============================================================================================

data class Forecast(
    val balanceNow: Long,
    val scheduledIn: Long,
    val scheduledOut: Long,
    val expectedSpending: Long,
    val dailyPace: Long,
    val daysLeft: Int,
    val monthEnd: String,
) {
    val endBalance: Long
        get() = balanceNow + scheduledIn - scheduledOut - expectedSpending
}

/** Projected month-end balance from upcoming bills/income and the recent everyday spending pace. */
fun BudgetData.forecast(now: LocalDate = today()): Forecast {
    val monthEnd = LocalDate(now.year, now.month, 1).plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)
    val daysLeft = (monthEnd.toEpochDays() - now.toEpochDays()).toInt()
    var inflow = 0L
    var outflow = 0L
    recurring.filter { it.active }.forEach { r ->
        var occurrence = r
        var guard = 0
        // Overdue items are assumed still to be paid this month.
        while (occurrence.nextDate <= monthEnd.toString() && guard++ < 40) {
            val value = occurrence.amount + (occurrence.fee?.amount ?: 0L)
            if (r.type == "income") inflow += value else outflow += value
            occurrence = occurrence.copy(nextDate = nextOccurrence(occurrence))
        }
    }
    val billTitles = recurring.map { it.title.lowercase() }.toSet()
    val window = 60
    val start = now.minus(window, DateTimeUnit.DAY).toString()
    val everyday =
        index.range(start, now.plus(1, DateTimeUnit.DAY).toString())
            .filter { it.type == "expense" && it.title.lowercase() !in billTitles && !it.id.startsWith("scheduled-") }
            .sumOf { it.amount + (it.fee?.amount ?: 0L) }
    val firstRecord = index.sorted.firstOrNull()?.date
    // Days observed, counting today and the first day.
    val observed = if (firstRecord == null) 1 else (daysBetween(maxOf(firstRecord, start), now.toString()) + 1).coerceIn(1, window + 1)
    val pace = everyday / observed
    return Forecast(
        accounts.sumOf { accountBalance(it.id) },
        inflow,
        outflow,
        pace * daysLeft,
        pace,
        daysLeft,
        monthEnd.toString(),
    )
}

// =============================================================================================
// Trends (17) and calendar (18)
// =============================================================================================

/** Spending per month for the last [months] months, oldest first. null category = all spending. */
fun BudgetData.trend(category: String?, months: Int, end: String = currentMonth()): List<Pair<String, Long>> =
    (months - 1 downTo 0).map { back ->
        val month = shiftMonth(end, -back)
        val t = totals(this, month)
        month to (if (category == null) t.spent else t.byCategory[category] ?: 0L)
    }

fun BudgetData.dayEntries(date: String): List<Entry> = index.range(date, LocalDate.parse(date).plus(1, DateTimeUnit.DAY).toString()).asReversed()

// =============================================================================================
// Calculators (30)
// =============================================================================================

data class LoanResult(val monthly: Long, val totalInterest: Long, val total: Long)

/** Monthly payment for [principal] over [months] at [annualRate]% — reducing balance or flat. */
fun loanPayment(principal: Long, annualRate: Double, months: Int, reducing: Boolean): LoanResult {
    require(principal in 1..MAX_AMOUNT && months in 1..600 && annualRate in 0.0..1000.0) { "Check the loan amount, rate and term." }
    if (!reducing || annualRate == 0.0) {
        val interest = (principal * annualRate / 100 * months / 12).roundToLong()
        val total = principal + interest
        return LoanResult((total + months - 1) / months, interest, total)
    }
    val r = annualRate / 100 / 12
    val payment = principal * r / (1 - (1 + r).pow(-months))
    val monthly = payment.roundToLong()
    val total = (payment * months).roundToLong()
    return LoanResult(monthly, total - principal, total)
}

data class SplitResult(val each: Long, val total: Long, val tip: Long)

/** Shares rounded up to the currency's whole unit so the bill is always covered. */
fun splitBill(amount: Long, people: Int, tipPercent: Int, wholeUnits: Boolean = true): SplitResult {
    require(amount in 1..MAX_AMOUNT && people in 1..100 && tipPercent in 0..100) { "Check the amount, people and tip." }
    val tip = amount * tipPercent / 100
    val total = amount + tip
    var each = (total + people - 1) / people
    if (wholeUnits) each = (each + 99) / 100 * 100
    return SplitResult(each, total, tip)
}

data class Affordability(
    val categoryLeft: Long?,
    val monthEndAfter: Long,
    val verdict: String,
    val ok: Boolean,
)

fun BudgetData.affordability(amount: Long, category: String?, now: LocalDate = today()): Affordability {
    val f = forecast(now)
    val after = f.endBalance - amount
    val period = period(now)
    val left = category?.let { c -> limitsFor(period)[c]?.let { it - periodSpending(period, c) } }
    val withinBudget = left == null || left >= amount
    val ok = after >= 0 && withinBudget
    val verdict =
        when {
            after < 0 -> "Not this month — you'd end the month ${money(-after, currency)} short."
            !withinBudget -> "You can pay for it, but it would push $category ${money(amount - (left ?: 0), currency)} over budget."
            after < f.dailyPace * 7 -> "Affordable, but it leaves only ${money(after, currency)} by month end."
            else -> "Yes — you'd still have about ${money(after, currency)} at month end."
        }
    return Affordability(left, after, verdict, ok)
}

// =============================================================================================
// Inbox scan report (5)
// =============================================================================================

@Serializable
data class ScanSummary(
    val date: String,
    val read: Int,
    val imported: Int,
    val alreadyRecorded: Int,
    val deletedByYou: Int,
    val beforeStart: Int,
    val notUnderstood: Int,
    val ignored: Int,
    /** Short, digit-masked starts of messages that could not be read. */
    val samples: List<String> = emptyList(),
)

private fun maskDigits(text: String) = text.replace(Regex("\\d"), "•").take(70)

/** Imports inbox messages and records what happened to each one. */
fun BudgetData.scanMpesaInbox(bodies: List<String>, now: LocalDate = today()): SmsImport {
    val since = smsSince
    val known = transactions.map { it.id }.toSet()
    val deletedIds = deleted.map { it.entry.id }.toSet()
    var ignored = 0
    var unknown = 0
    val samples = mutableListOf<String>()
    var older = 0
    var dup = 0
    var gone = 0
    bodies.distinct().forEach { body ->
        val lower = body.lowercase()
        val parsed = parseMpesaSms(body)
        when {
            parsed == null && ("reversed" in lower || "failed" in lower || "insufficient" in lower || "fuliza" in lower || "m-shwari loan" in lower) -> ignored++
            parsed == null -> {
                unknown++
                if (samples.size < 3 && "confirmed" in lower) samples += maskDigits(body)
            }
            since != null && parsed.date < since -> older++
            "mpesa-${parsed.code.lowercase()}" in known -> dup++
            "mpesa-${parsed.code.lowercase()}" in deletedIds -> gone++
        }
    }
    val result = importMpesaMessages(bodies)
    val summary = ScanSummary(now.toString(), bodies.size, result.added.size, dup, gone, older, unknown, ignored, samples)
    return SmsImport(result.data.copy(lastSmsScan = summary), result.added)
}

// =============================================================================================
// Offline diagnostics (32)
// =============================================================================================

/** In-memory error log; Android persists it to a private file and adds crash reports. */
object ErrorLog {
    private val lines = ArrayDeque<String>()
    var sink: ((String) -> Unit)? = null

    fun record(where: String, error: Throwable) =
        add("${kotlin.time.Clock.System.now()} · $where · ${error::class.simpleName}: ${error.message.orEmpty().take(300)}")

    fun add(line: String) {
        locked(this) {
            lines.addLast(line.take(2000))
            while (lines.size > 200) lines.removeFirst()
        }
        runCatching { sink?.invoke(line) }
    }

    fun load(previous: List<String>) = locked(this) {
        lines.clear()
        previous.takeLast(200).forEach { lines.addLast(it) }
    }

    fun entries(): List<String> = locked(this) { lines.toList() }

    fun clear() = locked(this) { lines.clear() }

    fun report(data: BudgetData, platform: String): String =
        buildString {
            appendLine("Verdant diagnostics")
            appendLine("Platform: $platform")
            appendLine("Transactions: ${data.transactions.size} · accounts: ${data.accounts.size} · SMS import: ${data.smsImport}")
            data.lastSmsScan?.let { appendLine("Last SMS scan ${it.date}: read ${it.read}, imported ${it.imported}, not understood ${it.notUnderstood}") }
            appendLine("No amounts, names or messages are included.")
            appendLine()
            entries().forEach { appendLine(it) }
        }
}

// =============================================================================================
// PDF statements (28)
// =============================================================================================

data class StatementRow(
    val date: String,
    val description: String,
    val detail: String,
    val moneyIn: Long,
    val moneyOut: Long,
    val fee: Long,
    val balance: Long?,
)

data class StatementDoc(
    val title: String,
    val owner: String,
    val period: String,
    val currency: String,
    val opening: Long?,
    val closing: Long?,
    val totalIn: Long,
    val totalOut: Long,
    val totalFees: Long,
    val rows: List<StatementRow>,
    val generated: String,
) {
    val fileName: String
        get() = "verdant-statement-${period.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')}.pdf"
}

/** A month's statement for one account (with running balance) or for all accounts. */
fun BudgetData.statement(month: String, accountId: String?): StatementDoc {
    val start = "$month-01"
    val end = LocalDate.parse(start).plus(1, DateTimeUnit.MONTH).toString()
    val rows = index.range(start, end)
    val account = accountId?.let { id -> accounts.firstOrNull { it.id == id } }
    /** Money in and out of the statement's scope (fees are listed separately). */
    fun effect(e: Entry): Pair<Long, Long> =
        when {
            account == null -> when (e.type) {
                "income" -> e.amount to 0L
                "expense" -> 0L to e.amount
                else -> 0L to 0L
            }
            e.type == "transfer" && e.targetAccountId == account.id && e.accountId != account.id -> e.amount to 0L
            e.accountId != account.id -> 0L to 0L
            e.type == "income" -> e.amount to 0L
            else -> 0L to e.amount
        }
    val relevant =
        rows.filter { e ->
            if (account == null) e.type != "transfer" || (e.fee?.amount ?: 0) > 0
            else e.accountId == account.id || e.targetAccountId == account.id
        }
    var running = account?.let { a -> a.openingBalance + index.range("0000-01-01", start).sumOf { e -> accountEffect(e, a.id) } }
    val opening = running
    val out =
        relevant.map { e ->
            val (i, o) = effect(e)
            val fee = if (account == null || e.accountId == account.id) e.fee?.amount ?: 0L else 0L
            if (running != null) running = running!! + accountEffect(e, account!!.id)
            StatementRow(
                e.date,
                e.title,
                listOfNotNull(
                    if (e.type == "transfer") "${accountName(e.accountId)} → ${accountName(e.targetAccountId ?: "")}" else e.category,
                    e.note.takeIf { it.isNotBlank() }?.take(60),
                ).joinToString(" · "),
                i,
                o,
                fee,
                running,
            )
        }
    return StatementDoc(
        "${account?.name ?: "All accounts"} statement",
        name,
        monthLabel(month),
        currency,
        opening,
        running,
        out.sumOf { it.moneyIn },
        out.sumOf { it.moneyOut },
        out.sumOf { it.fee },
        out,
        today().toString(),
    )
}

/** How one entry changes one account's balance. */
fun accountEffect(e: Entry, id: String): Long {
    val fee = e.fee?.amount ?: 0L
    return when {
        e.type == "transfer" && e.accountId == id -> -e.amount - fee
        e.type == "transfer" && e.targetAccountId == id -> e.amount
        e.accountId != id -> 0L
        e.type == "income" -> e.amount - fee
        else -> -e.amount - fee
    }
}
