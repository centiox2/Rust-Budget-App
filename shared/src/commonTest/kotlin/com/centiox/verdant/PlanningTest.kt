package com.centiox.verdant

import kotlin.test.*
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

class PlanningTest {
    private val now = LocalDate(2026, 12, 15)
    private fun e(id: String, title: String, amount: Long, date: String, type: String = "expense", category: String = "Other", fee: Long = 0) =
        Entry(id, title, amount, type, category, date, fee = if (fee > 0) TransactionFee(fee, "Send to M-Pesa", true) else null)

    private val base = BudgetData(name = "A", currency = "KES", onboarded = true)

    @Test
    fun smartSearchUnderstandsAmountsDatesCategoriesAndFees() {
        val q = base.parseSmartQuery("kplc over 5k last 3 months", now)
        assertEquals(listOf("kplc"), q.terms)
        assertEquals(500000, q.min)
        assertEquals("2026-09-16", q.from)
        assertEquals("2026-12-15", q.to)
        assertEquals(2, q.chips.size)

        val g = base.parseSmartQuery("groceries under 1,000 this week", now)
        assertEquals("Groceries", g.category)
        assertEquals(100000, g.max)
        assertEquals("2026-12-14", g.from)

        val f = base.parseSmartQuery("fees november", now)
        assertTrue(f.feesOnly)
        assertEquals("2026-11-01", f.from)
        assertEquals("2026-11-30", f.to)

        val b = base.parseSmartQuery("between 200 and 100 income", now)
        assertEquals(10000, b.min)
        assertEquals(20000, b.max)
        assertEquals("income", b.type)

        assertTrue(base.parseSmartQuery("   ", now).isEmpty)
        // Plain words stay text.
        assertEquals(listOf("mama", "mboga"), base.parseSmartQuery("Mama Mboga", now).terms)

        val data = base.copy(transactions = listOf(e("1", "KPLC Prepaid", 600000, "2026-11-02", fee = 1500), e("2", "KPLC Prepaid", 100000, "2026-11-03")))
        assertEquals(listOf("1"), data.transactions.filter { it.matches(q, data) }.map { it.id })
        assertEquals(listOf("1"), data.transactions.filter { it.matches(f, data) }.map { it.id })
    }

    @Test
    fun recurringPayeesBecomeBillSuggestions() {
        val rows =
            (1..4).map { m -> e("z$m", "Zuku Internet", 299900, now.minus(m, DateTimeUnit.MONTH).toString().take(8) + "05", category = "Utilities") } +
                (1..3).map { m -> e("r$m", "Random Shop", 1000L * m * m * 100, now.minus(m, DateTimeUnit.MONTH).toString().take(8) + "1$m") }
        val data = base.copy(transactions = rows)
        val suggestions = data.billSuggestions(now)
        assertEquals(listOf("Zuku Internet"), suggestions.map { it.payee })
        val s = suggestions.single()
        assertEquals(299900, s.amount)
        assertEquals("2027-01-05", s.nextDate)
        val accepted = data.acceptBill(s)
        validate(accepted)
        assertTrue(accepted.billSuggestions(now).isEmpty())
        assertTrue(data.dismissBill("Zuku Internet").billSuggestions(now).isEmpty())
    }

    @Test
    fun debtsTrackBothDirectionsAndRaiseAlerts() {
        val data =
            base.copy(
                debts =
                    listOf(
                        Debt("a", "Brian", lent = true, amount = 500000, date = "2026-10-01", dueDate = today().minus(1, DateTimeUnit.DAY).toString(), payments = listOf(Contribution("p", 200000, "2026-11-01"))),
                        Debt("b", "Chama", lent = false, amount = 300000, date = "2026-10-01"),
                    )
            )
        validate(data)
        val summary = data.debtSummary(today())
        assertEquals(300000, summary.owedToMe)
        assertEquals(300000, summary.iOwe)
        assertEquals(1, summary.overdue)
        assertTrue(data.alerts().any { it.first == "Brian owes you" })
        val future = Debt("c", "Bank", false, 1200000, "2026-12-01", now.plus(90, DateTimeUnit.DAY).toString())
        assertEquals(400000, future.monthlyToClear(now))
    }

    @Test
    fun monthlyReportComparesMonths() {
        val data =
            base.copy(
                transactions =
                    listOf(
                        e("1", "Salary", 5000000, "2026-11-01", "income"),
                        e("2", "Dinner", 300000, "2026-11-10", category = "Dining", fee = 2300),
                        e("3", "Dinner", 100000, "2026-10-10", category = "Dining"),
                        e("4", "Groceries", 200000, "2026-10-12", category = "Groceries"),
                    ),
                budgets = mapOf("2026-11" to mapOf("Dining" to 200000L)),
            )
        val r = data.monthlyReport("2026-11")
        assertEquals(302300, r.spent)
        assertEquals(300000, r.previousSpent)
        assertEquals("Dining", r.rise!!.category)
        assertEquals("Groceries", r.drop!!.category)
        assertEquals(listOf("Dining"), r.overBudget)
        assertEquals(2300, r.fees)
        assertTrue(r.tip.isNotBlank())
    }

    @Test
    fun forecastUsesBillsAndSpendingPace() {
        val data =
            base.copy(
                accounts = listOf(Account(openingBalance = 10_000_000)),
                transactions = (0 until 30).map { e("d$it", "Lunch", 50000, now.minus(it, DateTimeUnit.DAY).toString()) },
                recurring = listOf(Recurring(title = "Rent", amount = 2_000_000, nextDate = "2026-12-20"), Recurring(title = "Gig", amount = 500_000, type = "income", nextDate = "2026-12-28")),
            )
        val f = data.forecast(now)
        assertEquals(16, f.daysLeft)
        assertEquals(2_000_000, f.scheduledOut)
        assertEquals(500_000, f.scheduledIn)
        assertEquals(50000, f.dailyPace)
        assertEquals(data.accountBalance("main") + 500_000 - 2_000_000 - 50000 * 16, f.endBalance)
    }

    @Test
    fun trendsCalendarAndCalculators() {
        val data = base.copy(transactions = listOf(e("1", "A", 1000, "2026-11-03", category = "Dining"), e("2", "B", 2000, "2026-12-03", category = "Dining"), e("3", "C", 500, "2026-12-03")))
        assertEquals(listOf("2026-11" to 1000L, "2026-12" to 2000L), data.trend("Dining", 2, "2026-12"))
        assertEquals(listOf("2026-11" to 1000L, "2026-12" to 2500L), data.trend(null, 2, "2026-12"))
        assertEquals(listOf("3", "2"), data.dayEntries("2026-12-03").map { it.id })

        val loan = loanPayment(10_000_000, 12.0, 12, reducing = true)
        assertEquals(888_488, loan.monthly)
        val flat = loanPayment(10_000_000, 12.0, 12, reducing = false)
        assertEquals(1_200_000, flat.totalInterest)
        val split = splitBill(100_000, 3, 10)
        assertEquals(36_700, split.each)
        assertTrue(split.each * 3 >= split.total)
        assertFailsWith<IllegalArgumentException> { splitBill(100, 0, 0) }
    }

    @Test
    fun scanReportExplainsEveryMessage() {
        val sms =
            "TKL1ABCD2E Confirmed. Ksh1,000.00 sent to JOHN DOE 0712345678 on 21/11/26 at 3:45 PM. New M-PESA balance is Ksh2,345.50. Transaction cost, Ksh13.00."
        val old =
            "TKL0ABCD2E Confirmed. Ksh1,000.00 sent to JOHN DOE 0712345678 on 21/09/26 at 3:45 PM. New M-PESA balance is Ksh2,345.50. Transaction cost, Ksh13.00."
        val odd = "TKL5XXXX1Z Confirmed. Something new happened on 21/11/26 worth Ksh50.00"
        val reversed = "TKL7ABCD2E Confirmed. Transaction TKL1ABCD2E has been reversed. on 21/11/26"
        val data = base.copy(smsImport = true, smsSince = "2026-11-01")
        val first = data.scanMpesaInbox(listOf(sms, old, odd, reversed), now).data.lastSmsScan!!
        assertEquals(1, first.imported)
        assertEquals(1, first.beforeStart)
        assertEquals(1, first.notUnderstood)
        assertEquals(1, first.ignored)
        assertFalse(first.samples.single().contains("5"))
        val again = data.scanMpesaInbox(listOf(sms), now).data.scanMpesaInbox(listOf(sms), now).data.lastSmsScan!!
        assertEquals(1, again.alreadyRecorded)
    }

    @Test
    fun statementPdfTextAndCsvImport() {
        val text =
            """
            Receipt No. Completion Time Details Transaction Status Paid In Withdrawn Balance
            TKA1AAAA1A 2026-11-21 15:45:51 Customer Transfer to - 0712***678 JOHN DOE Completed -1,000.00 2,345.50
            TKA1AAAA1A 2026-11-21 15:45:51 Customer Transfer of Funds Charge Completed -13.00 2,332.50
            TKA2AAAA2A 2026-11-22 09:01:00 Pay Bill to 888880 - KPLC PREPAID
            Acc. 12345678 Completed -1,500.00 817.50
            TKA2AAAA2A 2026-11-22 09:01:00 Pay Bill Charge Completed -15.00 802.50
            TKA3AAAA3A 2026-11-23 10:00:00 Funds received from - 0798***432 JANE WANJIKU Completed 5,000.00 5,802.50
            TKA4AAAA4A 2026-11-24 11:00:00 OD Loan Repayment to 232323 - M-PESA Overdraw Completed -100.00 5,702.50
            TKA5AAAA5A 2026-11-25 12:00:00 Merchant Payment to 123456 - NAIVAS SUPERMARKET Completed -350.00 5,352.50
            """.trimIndent()
        val result = parseMpesaStatement(text)
        assertEquals(4, result.messages.size)
        assertEquals(1, result.skipped)
        val send = result.messages.first { it.code == "TKA1AAAA1A" }
        assertEquals(MpesaKind.Send, send.kind)
        assertEquals(100000, send.amount)
        assertEquals(1300, send.fee)
        assertEquals("John Doe", send.counterparty)
        val bill = result.messages.first { it.code == "TKA2AAAA2A" }
        assertEquals(MpesaKind.Paybill, bill.kind)
        assertEquals("KPLC Prepaid", bill.counterparty)
        assertEquals("12345678", bill.account)
        assertEquals(MpesaKind.Received, result.messages.first { it.code == "TKA3AAAA3A" }.kind)

        val (imported, _) = base.importMpesaStatement(text)
        validate(imported.data)
        assertEquals(4, imported.added.size)
        // Same codes from SMS are not duplicated.
        val sms = "TKA1AAAA1A Confirmed. Ksh1,000.00 sent to JOHN DOE 0712345678 on 21/11/26 at 3:45 PM. New M-PESA balance is Ksh2,345.50. Transaction cost, Ksh13.00."
        assertTrue(imported.data.importMpesaMessages(listOf(sms), since = null).added.isEmpty())

        val csv =
            "Receipt No.,Completion Time,Details,Transaction Status,Paid In,Withdrawn,Balance\n" +
                "TKB1BBBB1B,2026-11-21 15:45:51,Customer Transfer to - 0712***678 JOHN DOE,Completed,,1000.00,2345.50\n" +
                "TKB1BBBB1B,2026-11-21 15:45:51,Customer Transfer of Funds Charge,Completed,,13.00,2332.50\n" +
                "TKB2BBBB2B,2026-11-22 10:00:00,M-Shwari Withdraw,Completed,5000.00,,7332.50\n"
        val c = parseMpesaStatement(csv)
        assertEquals(2, c.messages.size)
        assertEquals(1300, c.messages.first().fee)
        assertEquals(MpesaKind.FromMshwari, c.messages.last().kind)
        assertFailsWith<IllegalArgumentException> { base.importMpesaStatement("nothing here") }
    }

    @Test
    fun errorLogKeepsRecentEntries() {
        ErrorLog.clear()
        repeat(250) { ErrorLog.add("line $it") }
        assertEquals(200, ErrorLog.entries().size)
        assertEquals("line 249", ErrorLog.entries().last())
        assertTrue(ErrorLog.report(base, "test").startsWith("Verdant diagnostics"))
        ErrorLog.clear()
    }

    @Test
    fun largeLedgersStayFast() {
        val accounts = listOf(Account(), Account("mpesa", "M-Pesa", kind = "M-Pesa"))
        val start = LocalDate(2025, 1, 1)
        val rows =
            (0 until 10_000).map {
                Entry(
                    "p$it",
                    "Payee ${it % 300}",
                    1000L + it,
                    if (it % 20 == 0) "income" else "expense",
                    categories[it % 8],
                    start.plus(it % 700, DateTimeUnit.DAY).toString(),
                    if (it % 2 == 0) "main" else "mpesa",
                    fee = if (it % 3 == 0) TransactionFee(700, "Send to M-Pesa") else null,
                )
            }
        val data = base.copy(accounts = accounts, transactions = rows, budgets = mapOf("2026-11" to categories.take(8).associateWith { 500000L }), rollover = true)
        validate(data)
        val began = kotlin.time.TimeSource.Monotonic.markNow()
        repeat(3) {
            (0 until 24).forEach { m -> totals(data, shiftMonth("2026-11", -m)) }
            data.alerts()
            data.forecast(LocalDate(2026, 11, 20))
            data.billSuggestions(LocalDate(2026, 11, 20))
            data.monthlyReport("2026-11")
            data.trend(null, 12, "2026-11")
            val p = data.periodForMonth("2026-11")
            data.limitsFor(p).keys.forEach { c -> data.periodSpending(p, c) }
            data.parseSmartQuery("payee 12 over 1k").let { q -> data.transactions.count { it.matches(q, data) } }
        }
        val elapsed = began.elapsedNow().inWholeMilliseconds
        assertTrue(elapsed < 4000, "Heavy screens took $elapsed ms on 10,000 records")
        // A ledger at the 10,000-record limit must save and reload intact.
        val stored = encodeLedger(data)
        assertEquals(data, decodeLedger(stored))
        assertEquals(data, decodeBackup(encodeBackup(data)))
        // The cached index agrees with a direct calculation.
        val direct = rows.filter { it.date.startsWith("2026-11") && it.type == "expense" }.sumOf { it.amount } + rows.filter { it.date.startsWith("2026-11") }.sumOf { it.fee?.amount ?: 0L }
        assertEquals(direct, totals(data, "2026-11").spent)
    }

    @Test
    fun richSampleIsValidAndExercisesFeatures() {
        val real = base.copy(name = "Wanjiru", transactions = listOf(e("real", "Real entry", 100, "2026-12-01")))
        val sample = richSampleData(real, now)
        validate(sample)
        assertEquals("Wanjiru", sample.name)
        assertTrue(sample.transactions.size > 150)
        assertTrue(sample.transactions.none { it.date > now.toString() })
        assertTrue(sample.needsReview().isNotEmpty())
        assertTrue(sample.billSuggestions(now).any { it.payee == "Zuku Internet" })
        assertTrue(sample.debts.isNotEmpty() && sample.goals.isNotEmpty())
        assertTrue(sample.accounts.all { sample.accountBalance(it.id) > 0 }, "Sample balances should look healthy: " + sample.accounts.map { it.name to sample.accountBalance(it.id) })
        assertEquals(sample.mpesaDrift(), 0)
    }

    @Test
    fun sampleModeSetsTheRealLedgerAsideAndRestoresIt() = kotlinx.coroutines.test.runTest {
        class Memory : BudgetStorage {
            var text: String? = null
            override suspend fun read() = text
            override suspend fun write(json: String) { text = json }
            override suspend fun delete() { text = null }
        }
        val main = Memory()
        val stash = Memory()
        val real = base.copy(name = "Wanjiru", transactions = listOf(e("real", "Real entry", 100, "2026-12-01")))
        main.text = encodeBackup(real)
        val repository = BudgetRepository(main, stash)
        repository.load()
        repository.enterSample { richSampleData(it, now) }
        assertTrue(repository.data.value.sampleMode)
        assertTrue(repository.data.value.transactions.none { it.id == "real" })
        assertFailsWith<IllegalArgumentException> { repository.enterSample { it } }
        repository.update { it.copy(name = "Changed in sample") }
        repository.exitSample()
        assertEquals(real.transactions, repository.data.value.transactions)
        assertEquals("Wanjiru", repository.data.value.name)
        assertFalse(repository.data.value.sampleMode)
        assertNull(stash.text)
    }
}
