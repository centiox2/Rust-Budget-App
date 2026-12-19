package com.centiox.verdant

import kotlin.test.Test
import kotlin.time.measureTime
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/** Times the work behind every save and every screen, for a typical and a heavy ledger. */
class PerformanceBenchmark {
    private fun heavy(): BudgetData {
        val start = LocalDate(2025, 1, 1)
        val base = richSampleData(BudgetData(name = "A", currency = "KES", onboarded = true))
        val rows =
            (0 until 10_000 - base.transactions.size).map {
                Entry(
                    "h$it",
                    "Payee ${it % 300}",
                    1000L + it,
                    if (it % 20 == 0) "income" else "expense",
                    categories[it % 8],
                    start.plus(it % 700, DateTimeUnit.DAY).toString(),
                    if (it % 2 == 0) "mpesa" else "bank",
                    fee = if (it % 3 == 0) TransactionFee(700, "Send to M-Pesa") else null,
                    note = if (it % 5 == 0) "Note $it" else "",
                )
            }
        return base.copy(transactions = base.transactions + rows)
    }

    private fun time(label: String, repeat: Int = 5, block: () -> Unit) {
        block() // warm up
        val t = measureTime { repeat(repeat) { block() } } / repeat
        println("BENCH ${label.padEnd(44)} ${t.inWholeMicroseconds / 1000.0} ms")
    }

    private fun run(name: String, data: BudgetData) {
        println("BENCH --- $name: ${data.transactions.size} transactions")
        val json = encodeLedger(data)
        println("BENCH stored size ${json.length / 1024} KB (pretty export ${encodeBackup(data).length / 1024} KB)")
        time("$name validate") { validate(data) }
        time("$name encode (save)") { encodeLedger(data) }
        time("$name decode backup (import)") { decodeBackup(json) }
        time("$name decode ledger (open)") { decodeLedger(json) }
        val storage =
            object : BudgetStorage {
                var text: String? = json
                override suspend fun read() = text
                override suspend fun write(json: String) {
                    text = json
                }
            }
        val repository = BudgetRepository(storage)
        runBlocking { repository.load() }
        var n = 0
        time("$name draft save") { runBlocking { repository.updateDraft(EntryDraft(title = "Lunch ${n++}", amount = "450")) } }
        time("$name full save (edit one entry)") { runBlocking { repository.update { it.copy(name = "A${n++}") } } }
        time("$name index rebuild + month totals") { val copy = data.copy(); totals(copy, currentMonth()) }
        time("$name alerts") { data.copy().alerts() }
        time("$name forecast") { data.copy().forecast() }
        time("$name bill suggestions") { data.copy().billSuggestions() }
        time("$name monthly report") { data.copy().monthlyReport(shiftMonth(currentMonth(), -1)) }
        time("$name 12-month trend") { data.copy().trend(null, 12) }
        time("$name needs review") { data.copy().needsReview() }
        time("$name activity month filter") { filteredTransactions(data.copy(), currentMonth()) }
    }

    @Test
    fun benchmark() {
        run("sample", richSampleData(BudgetData(name = "A", currency = "KES", onboarded = true)))
        run("heavy", heavy())
    }
}
