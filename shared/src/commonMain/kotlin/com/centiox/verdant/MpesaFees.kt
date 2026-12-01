package com.centiox.verdant

import kotlinx.serialization.Serializable

const val FEE_CATEGORY = "Transaction fees"
const val MPESA_TARIFF_REFERENCE = "Offline reference 2026-11-24; verify the actual charge"
const val MPESA_SOURCE = "https://www.safaricom.co.ke/personal/m-pesa/mpesa-charges"
val feeKinds =
    listOf(
        "Send to M-Pesa",
        "Send to other network",
        "Agent withdrawal",
        "ATM withdrawal",
        "Buy Goods till",
        "Buy Goods fuel station",
        "Paybill · I pay",
        "Paybill · shared",
        "Paybill · business pays",
        "Paybill · unknown tariff",
        "Pochi la Biashara",
        "Bank transfer",
        "Receive money",
        "Other / manual",
    )

@Serializable
data class TransactionFee(
    val amount: Long,
    val kind: String,
    val confirmed: Boolean = false,
    val tariff: String = MPESA_TARIFF_REFERENCE,
    val bandMin: Long = 0,
    val bandMax: Long = 0,
    val source: String = MPESA_SOURCE,
)

data class FeeBand(val minimum: Long, val maximum: Long, val send: Long, val agent: Long?)

/**
 * One editable row of a fee schedule. Bounds and fee are whole shillings; bounds are inclusive.
 * The user can change these when Safaricom updates its tariff.
 */
@Serializable
data class TariffBand(val kind: String, val minimum: Long, val maximum: Long, val fee: Long)

// Safaricom consumer tariff, verified against several published 2026 tables.
val mpesaBands =
    listOf(
        FeeBand(1, 49, 0, null),
        FeeBand(50, 100, 0, 11),
        FeeBand(101, 500, 7, 29),
        FeeBand(501, 1000, 13, 29),
        FeeBand(1001, 1500, 23, 29),
        FeeBand(1501, 2500, 33, 29),
        FeeBand(2501, 3500, 53, 52),
        FeeBand(3501, 5000, 57, 69),
        FeeBand(5001, 7500, 78, 87),
        FeeBand(7501, 10000, 90, 115),
        FeeBand(10001, 15000, 100, 167),
        FeeBand(15001, 20000, 105, 185),
        FeeBand(20001, 35000, 108, 197),
        FeeBand(35001, 50000, 108, 278),
        FeeBand(50001, 250000, 108, 309),
    )
private val paybillMax =
    listOf(
        49L, 100, 500, 1000, 1500, 2500, 3500, 5000, 7500, 10000, 15000, 20000, 25000, 30000,
        35000, 40000, 45000, 50000, 70000, 250000,
    )
private val paybillFull =
    listOf(0L, 0, 5, 10, 15, 20, 25, 34, 42, 48, 57, 62, 67, 72, 83, 99, 103, 108, 108, 108)
private val paybillShared =
    listOf(0L, 0, 5, 10, 10, 13, 16, 16, 17, 18, 18, 19, 20, 20, 21, 23, 23, 24, 24, 24)

/** Fee types whose bands can be edited. Other kinds always need an actual fee. */
val tariffKinds =
    listOf(
        "Send to M-Pesa",
        "Send to other network",
        "Pochi la Biashara",
        "Agent withdrawal",
        "ATM withdrawal",
        "Paybill · I pay",
        "Paybill · shared",
        "Buy Goods till",
    )

val defaultTariff: List<TariffBand> = buildList {
    listOf("Send to M-Pesa", "Send to other network", "Pochi la Biashara").forEach { kind ->
        mpesaBands.forEach { add(TariffBand(kind, it.minimum, it.maximum, it.send)) }
    }
    mpesaBands.filter { it.agent != null }.forEach {
        add(TariffBand("Agent withdrawal", it.minimum, it.maximum, it.agent!!))
    }
    listOf(Triple(200L, 2500L, 35L), Triple(2501L, 5000L, 69L), Triple(5001L, 10000L, 115L), Triple(10001L, 35000L, 203L))
        .forEach { (lo, hi, fee) -> add(TariffBand("ATM withdrawal", lo, hi, fee)) }
    paybillMax.forEachIndexed { i, hi ->
        val lo = if (i == 0) 1 else paybillMax[i - 1] + 1
        add(TariffBand("Paybill · I pay", lo, hi, paybillFull[i]))
        add(TariffBand("Paybill · shared", lo, hi, paybillShared[i]))
    }
    add(TariffBand("Buy Goods till", 1, 250000, 0))
}

/** The schedule in use: the user's edited kinds replace the defaults for those kinds. */
fun BudgetData.effectiveTariff(): List<TariffBand> {
    if (customTariff.isEmpty()) return defaultTariff
    val edited = customTariff.map { it.kind }.toSet()
    return defaultTariff.filterNot { it.kind in edited } + customTariff
}

fun quoteMpesaFee(
    kind: String,
    principal: Long,
    tariff: List<TariffBand> = defaultTariff,
    edited: Boolean = false,
): TransactionFee? {
    if (principal !in 1..25_000_000) return null
    when (kind) {
        "Receive money",
        "Paybill · business pays" -> return TransactionFee(0, kind, false, if (edited) CUSTOM_TARIFF else MPESA_TARIFF_REFERENCE, principal, principal)
    }
    val band =
        tariff
            .filter { it.kind == kind }
            .firstOrNull { principal >= it.minimum * 100 && principal <= it.maximum * 100 + 99 }
            ?: return null
    return TransactionFee(
        band.fee * 100,
        kind,
        false,
        if (edited) CUSTOM_TARIFF else MPESA_TARIFF_REFERENCE,
        band.minimum * 100,
        band.maximum * 100,
    )
}

const val CUSTOM_TARIFF = "Your edited fee rates"

/** Quote using the ledger's own (possibly edited) schedule. */
fun BudgetData.quoteFee(kind: String, principal: Long): TransactionFee? =
    quoteMpesaFee(kind, principal, effectiveTariff(), customTariff.any { it.kind == kind })

fun validateTariff(bands: List<TariffBand>) {
    require(bands.size <= 600) { "Too many fee bands." }
    bands.forEach {
        require(it.kind in tariffKinds) { "Unknown fee type ${it.kind}." }
        require(it.minimum in 0..250_000 && it.maximum in it.minimum..1_000_000) {
            "Each band needs a minimum no larger than its maximum."
        }
        require(it.fee in 0..100_000) { "Fees must be between 0 and 100,000." }
    }
    bands.groupBy { it.kind }.forEach { (kind, rows) ->
        val sorted = rows.sortedBy { it.minimum }
        sorted.zipWithNext().forEach { (a, b) ->
            require(b.minimum > a.maximum) { "$kind bands overlap at KES ${b.minimum}." }
        }
    }
}

fun manualFee(amount: Long, kind: String, principal: Long, confirmed: Boolean): TransactionFee {
    val band =
        mpesaBands.firstOrNull { principal >= it.minimum * 100 && principal <= it.maximum * 100 }
    return TransactionFee(
        amount,
        kind,
        confirmed,
        "Manually entered charge",
        band?.minimum?.times(100) ?: principal,
        band?.maximum?.times(100) ?: principal,
        "Receipt or statement",
    )
}

fun zeroOrAmount(text: String): Long =
    if (Regex("0+(?:[.,]0{0,2})?").matches(text.trim())) 0 else parseAmount(text)

data class FeeBucket(
    val kind: String,
    val minimum: Long,
    val maximum: Long,
    val count: Int,
    val principal: Long,
    val confirmed: Long,
    val estimated: Long,
) {
    val total
        get() = confirmed + estimated
}

fun feeBreakdown(entries: List<Entry>): List<FeeBucket> =
    entries
        .filter { it.fee != null }
        .groupBy { Triple(it.fee!!.kind, it.fee.bandMin, it.fee.bandMax) }
        .map { (key, rows) ->
            FeeBucket(
                key.first,
                key.second,
                key.third,
                rows.size,
                rows.sumOf { it.amount },
                rows.filter { it.fee!!.confirmed }.sumOf { it.fee!!.amount },
                rows.filterNot { it.fee!!.confirmed }.sumOf { it.fee!!.amount },
            )
        }
        .sortedWith(compareBy<FeeBucket> { it.kind }.thenBy { it.minimum })
