package com.centiox.verdant

import kotlin.random.Random
import kotlinx.datetime.*

/**
 * A detailed, realistic ledger for trying features: about four months of M-Pesa, bank, cash and
 * M-Shwari activity with real fees, bills, budgets, goals, debts and payments to review.
 * Deterministic, so screenshots and tests are stable. Keeps the owner's name and display settings.
 */
fun richSampleData(real: BudgetData, now: LocalDate = today()): BudgetData {
    val currency = real.currency
    // Amounts below are written in Kenyan shillings; other currencies get a scaled copy.
    val scale: (Long) -> Long = { kes -> if (currency in listOf("KES", "UGX", "TZS", "NGN", "INR")) kes * 100 else (kes * 100 / 130).coerceAtLeast(1) }
    val random = Random(2026)
    val start = LocalDate(now.year, now.month, 1).minus(3, DateTimeUnit.MONTH)
    val accounts =
        listOf(
            Account("mpesa", "M-Pesa", scale(8_000), kind = "M-Pesa"),
            Account("bank", "Equity Bank", scale(85_000), kind = "Bank"),
            Account("mshwari", "M-Shwari", scale(35_000), kind = "Savings"),
            Account("cash", "Cash", scale(1_500), kind = "Cash"),
        )
    val base =
        BudgetData(
            name = real.name.ifBlank { "Friend" },
            currency = currency,
            onboarded = true,
            accounts = accounts,
            backgroundColor = real.backgroundColor,
            animateBackground = real.animateBackground,
            reducedMotion = real.reducedMotion,
            haptics = real.haptics,
            theme = real.theme,
            language = real.language,
            lastAccountId = "mpesa",
        )
    val entries = mutableListOf<Entry>()
    var n = 0
    fun code(): String {
        val letters = "ABCDEFGHJKLMNPQRSTUVWXYZ"
        return "T" + (1..9).map { if (it % 3 == 0) ('0' + random.nextInt(10)) else letters[random.nextInt(letters.length)] }.joinToString("")
    }
    fun add(
        date: LocalDate,
        title: String,
        kes: Long,
        type: String,
        category: String,
        account: String,
        feeKind: String? = null,
        target: String? = null,
        mpesa: Boolean = account == "mpesa" || target == "mpesa",
        note: String = "",
    ) {
        if (date > now) return
        val amount = scale(kes)
        val fee =
            feeKind?.let { k ->
                if (currency == "KES") base.quoteFee(k, amount)?.copy(confirmed = true, tariff = "M-Pesa SMS", source = "Sample")
                else null
            }?.takeIf { it.amount > 0 || feeKind == "Buy Goods till" }
        val id = if (mpesa) "mpesa-${code().lowercase()}" else "sample-${n++}"
        entries += Entry(id, title, amount, type, category, date.toString(), account, target, cleared = date < now.minus(2, DateTimeUnit.DAY), note = note, fee = fee)
    }

    var day = start
    while (day <= now) {
        val dom = day.day
        // Monthly rhythm
        if (dom == 25) {
            add(day, "Salary · Acme Ltd", 110_000, "income", "Other", "bank")
            add(day, "To M-Pesa", 65_000, "transfer", "Other", "bank", target = "mpesa", mpesa = false)
            add(day, "To M-Shwari", 10_000, "transfer", "Other", "mpesa", target = "mshwari")
        }
        if (dom == 10) add(day, "To M-Pesa", 10_000, "transfer", "Other", "bank", target = "mpesa", mpesa = false)
        if (dom == 1) add(day, "Rent · Greenview Apts", 28_000, "expense", "Utilities", "bank", note = "House 4B")
        if (dom == 5) add(day, "Zuku Internet", 2_999, "expense", "Utilities", "mpesa", "Paybill · I pay")
        if (dom == 8) add(day, "Netflix", 1_100, "expense", "Entertainment", "bank")
        if (dom == 12) add(day, "KPLC Prepaid", listOf(1_500L, 2_000L, 1_800L)[random.nextInt(3)], "expense", "Utilities", "mpesa", "Paybill · I pay")
        if (dom == 15) add(day, "From M-Shwari", 6_000, "transfer", "Other", "mshwari", target = "mpesa")
        if (dom == 18) add(day, "Chama contribution", 3_000, "expense", "Other", "mpesa", "Send to M-Pesa")
        if (dom == 20 && random.nextBoolean()) add(day, "Freelance · Logo design", 15_000, "income", "Other", "mpesa")
        // Everyday spending
        if (random.nextInt(100) < 45) add(day, listOf("Naivas Supermarket", "Quickmart", "Carrefour")[random.nextInt(3)], 400L + random.nextInt(2_200), "expense", "Groceries", "mpesa", "Buy Goods till")
        if (random.nextInt(100) < 45) add(day, "Mama Mboga Stall", 150L + random.nextInt(450), "expense", if (day < now.minus(10, DateTimeUnit.DAY)) "Groceries" else "Other", "mpesa", "Pochi la Biashara")
        if (random.nextInt(100) < 50) add(day, listOf("Uber", "Bolt", "Matatu fare")[random.nextInt(3)], 150L + random.nextInt(750), "expense", "Transport", if (random.nextBoolean()) "mpesa" else "cash", "Buy Goods till")
        if (random.nextInt(100) < 18) add(day, listOf("Java House", "KFC", "Artcaffe")[random.nextInt(3)], 650L + random.nextInt(1_600), "expense", "Dining", "mpesa", "Buy Goods till")
        if (random.nextInt(100) < 18) add(day, "Safaricom Airtime", listOf(100L, 200L, 500L)[random.nextInt(3)], "expense", "Utilities", "mpesa")
        if (random.nextInt(100) < 8) add(day, "Goodlife Pharmacy", 400L + random.nextInt(2_000), "expense", "Health", "mpesa", "Paybill · I pay")
        if (random.nextInt(100) < 7) add(day, listOf("Jumia", "Mr Price", "Hotpoint")[random.nextInt(3)], 1_200L + random.nextInt(6_000), "expense", "Shopping", "bank")
        if (random.nextInt(100) < 10) add(day, listOf("Brian Otieno", "Mum", "Wanjiku")[random.nextInt(3)], 500L + random.nextInt(2_500), "expense", "Other", "mpesa", "Send to M-Pesa")
        if (random.nextInt(100) < 6) add(day, "Cash withdrawal · Agent", 2_000, "transfer", "Other", "mpesa", "Agent withdrawal", target = "cash")
        day = day.plus(1, DateTimeUnit.DAY)
    }
    val month = currentMonth()
    val limits =
        mapOf("Groceries" to 25_000L, "Transport" to 9_000L, "Dining" to 7_000L, "Utilities" to 36_000L, "Entertainment" to 2_500L, "Shopping" to 6_000L, "Health" to 3_000L)
            .mapValues { scale(it.value) }
    val budgets = (0..3).associate { shiftMonth(month, -it) to limits }
    val sample =
        base.copy(
            transactions = entries,
            budgets = budgets,
            recurring =
                listOf(
                    Recurring(title = "Rent · Greenview Apts", amount = scale(28_000), category = "Utilities", accountId = "bank", nextDate = LocalDate(now.year, now.month, 1).plus(1, DateTimeUnit.MONTH).toString()),
                    Recurring(title = "Netflix", amount = scale(1_100), category = "Entertainment", accountId = "bank", nextDate = nextOn(now, 8).toString()),
                    Recurring(title = "Salary · Acme Ltd", amount = scale(110_000), type = "income", category = "Other", accountId = "bank", nextDate = nextOn(now, 25).toString()),
                ),
            goals =
                listOf(
                    SavingsGoal(name = "Emergency fund", target = scale(150_000), dueDate = now.plus(10, DateTimeUnit.MONTH).toString(), contributions = (1..4).map { Contribution(amount = scale(10_000), date = now.minus(it, DateTimeUnit.MONTH).toString()) }),
                    SavingsGoal(name = "December holiday", target = scale(40_000), dueDate = now.plus(5, DateTimeUnit.MONTH).toString(), contributions = listOf(Contribution(amount = scale(12_500), date = now.minus(20, DateTimeUnit.DAY).toString()))),
                ),
            debts =
                listOf(
                    Debt(person = "Brian Otieno", lent = true, amount = scale(5_000), date = now.minus(40, DateTimeUnit.DAY).toString(), dueDate = now.plus(2, DateTimeUnit.DAY).toString(), payments = listOf(Contribution(amount = scale(2_000), date = now.minus(10, DateTimeUnit.DAY).toString()))),
                    Debt(person = "Sacco loan", lent = false, amount = scale(60_000), date = now.minus(3, DateTimeUnit.MONTH).toString(), dueDate = now.plus(9, DateTimeUnit.MONTH).toString(), note = "12% flat", payments = (1..3).map { Contribution(amount = scale(5_500), date = now.minus(it, DateTimeUnit.MONTH).toString()) }),
                ),
            templates = listOf(EntryTemplate(name = "Lunch", entry = Entry(title = "Lunch", amount = scale(450), type = "expense", category = "Dining", date = now.toString(), accountId = "mpesa"))),
            lastExpenseCategory = "Groceries",
        )
    // The M-Pesa balance the latest "SMS" would report, so the balance check has something to show.
    return sample.copy(mpesaReported = sample.accountBalance("mpesa"), mpesaReportedOn = now.toString())
}

private fun nextOn(now: LocalDate, day: Int): LocalDate {
    val thisMonth = LocalDate(now.year, now.month, day)
    return if (thisMonth > now) thisMonth else thisMonth.plus(1, DateTimeUnit.MONTH)
}
