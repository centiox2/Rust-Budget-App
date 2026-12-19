package com.centiox.verdant

import kotlin.concurrent.Volatile

/**
 * Precomputed views of one immutable ledger snapshot. Every change produces a new [BudgetData],
 * so the index is rebuilt at most once per change and shared by every screen that reads it.
 * All members are computed lazily and are thread-safe (the SMS receiver may read off the UI
 * thread).
 */
class LedgerIndex(private val data: BudgetData) {
    /** Transactions sorted by date, then by insertion order. */
    val sorted: List<Entry> by lazy { data.transactions.withIndex().sortedWith(compareBy({ it.value.date }, { it.index })).map { it.value } }

    private val dates: List<String> by lazy { sorted.map { it.date } }

    val byMonth: Map<String, List<Entry>> by lazy { sorted.groupBy { it.date.take(7) } }

    val balances: Map<String, Long> by lazy {
        val result = data.accounts.associate { it.id to it.openingBalance }.toMutableMap()
        data.transactions.forEach {
            val fee = it.fee?.amount ?: 0L
            when {
                it.type == "transfer" -> {
                    result[it.accountId] = (result[it.accountId] ?: 0L) - it.amount - fee
                    it.targetAccountId?.let { t -> result[t] = (result[t] ?: 0L) + it.amount }
                }
                it.type == "income" -> result[it.accountId] = (result[it.accountId] ?: 0L) + it.amount - fee
                else -> result[it.accountId] = (result[it.accountId] ?: 0L) - it.amount - fee
            }
        }
        result
    }

    private fun lowerBound(key: String): Int {
        var low = 0
        var high = dates.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (dates[mid] < key) low = mid + 1 else high = mid
        }
        return low
    }

    /** Entries dated in [from, until). */
    fun range(from: String, until: String): List<Entry> =
        if (until <= from) emptyList() else sorted.subList(lowerBound(from), lowerBound(until))

    fun month(month: String): List<Entry> = byMonth[month].orEmpty()
}

private class IndexSlot(val data: BudgetData, val index: LedgerIndex)

@Volatile private var slot: IndexSlot? = null

/** The shared index for this snapshot (single-slot cache keyed by identity). */
val BudgetData.index: LedgerIndex
    get() {
        val current = slot
        if (current != null && current.data === this) return current.index
        return LedgerIndex(this).also { slot = IndexSlot(this, it) }
    }
