package com.centiox.verdant

/**
 * Reads Safaricom M-Pesa statements: text extracted from the statement PDF, or the CSV/Excel
 * export (Receipt No., Completion Time, Details, Transaction Status, Paid In, Withdrawn, Balance).
 * Charge rows share their transaction's receipt number and become that transaction's fee.
 */
data class StatementResult(val messages: List<MpesaMessage>, val skipped: Int, val rows: Int)

private val rowStart = Regex("^([A-Z0-9]{10})\\s+(\\d{4}-\\d{2}-\\d{2})\\s+\\d{1,2}:\\d{2}(?::\\d{2})?\\s+(.*)$")
private val tail =
    Regex("^(.*?)\\s+(Completed|COMPLETED|Failed|FAILED|Cancelled|CANCELLED|Pending)\\s+(-?[0-9][0-9,]*\\.\\d{2})(?:\\s+(-?[0-9][0-9,]*\\.\\d{2}))?(?:\\s+(-?[0-9][0-9,]*\\.\\d{2}))?\\s*$")

private data class Row(val code: String, val date: String, val details: String, val completed: Boolean, val amount: Long, val signed: Boolean, val balance: Long?)

private fun cents(text: String): Long {
    val negative = text.startsWith("-")
    val clean = text.removePrefix("-").replace(",", "")
    val parts = clean.split('.')
    val value = parts[0].toLong() * 100 + (parts.getOrNull(1)?.padEnd(2, '0')?.take(2)?.toLong() ?: 0)
    return if (negative) -value else value
}

private fun counterparty(details: String): String {
    val after = details.substringAfter(" - ", details)
    return after
        .substringBefore(" Acc.")
        .substringBefore(" acc.")
        .replace(Regex("^[0-9*•]{4,}\\s*"), "")
        .replace(Regex("^(\\+?254|0)[0-9*]{6,12}\\s*"), "")
        .trim()
        .ifBlank { details.substringBefore(" - ").trim() }
}

private fun incoming(d: String) =
    listOf("funds received", "received from", "business payment from", "promotion payment", "m-shwari withdraw", "deposit of funds", "customer deposit", "reversal").any { it in d }

private fun classify(row: Row): Pair<MpesaKind, String>? {
    val d = row.details.lowercase()
    val out = if (row.signed) row.amount < 0 else !incoming(d)
    return when {
        "fuliza" in d || "od loan" in d || "overdraft" in d || "overdraw" in d -> null
        "m-shwari" in d || "mshwari" in d -> (if (out) MpesaKind.ToMshwari else MpesaKind.FromMshwari) to "M-Shwari"
        "airtime" in d -> MpesaKind.Airtime to "Airtime"
        "pay bill" in d || "paybill" in d -> MpesaKind.Paybill to counterparty(row.details)
        "merchant payment" in d || "buy goods" in d || "till" in d && "withdraw" !in d -> MpesaKind.BuyGoods to counterparty(row.details)
        "withdraw" in d -> MpesaKind.Withdraw to counterparty(row.details)
        "small business" in d || "pochi" in d -> MpesaKind.Pochi to counterparty(row.details)
        "deposit" in d && !out -> MpesaKind.Deposit to counterparty(row.details)
        !out -> MpesaKind.Received to counterparty(row.details)
        "transfer" in d || "send money" in d -> MpesaKind.Send to counterparty(row.details)
        else -> null
    }
}

private fun rowsFromText(text: String): List<Row> {
    // Join wrapped "Details" lines back onto the row they belong to.
    val lines = mutableListOf<String>()
    text.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
        if (rowStart.matches(line) || lines.isEmpty()) lines += line else lines[lines.lastIndex] = lines.last() + " " + line
    }
    return lines.mapNotNull { line ->
        val start = rowStart.find(line) ?: return@mapNotNull null
        val (code, date, rest) = start.destructured
        val end = tail.find(rest) ?: return@mapNotNull null
        val numbers = listOfNotNull(end.groupValues[3], end.groupValues[4].ifEmpty { null }, end.groupValues[5].ifEmpty { null })
        // Last number is the running balance when there are two or more.
        val amountText = numbers.first()
        Row(
            code,
            date,
            end.groupValues[1].trim(),
            end.groupValues[2].equals("completed", true),
            cents(amountText),
            amountText.startsWith("-"),
            if (numbers.size >= 2) cents(numbers.last()) else null,
        )
    }
}

private fun rowsFromCsv(raw: String): List<Row>? {
    val table = runCatching { readCsv(raw) }.getOrNull() ?: return null
    val headerAt = table.indexOfFirst { r -> r.any { it.trim().equals("Receipt No.", true) || it.trim().equals("Receipt No", true) } }
    if (headerAt < 0) return null
    val header = table[headerAt].map { it.trim().lowercase() }
    fun col(vararg names: String) = header.indexOfFirst { h -> names.any { h.startsWith(it) } }
    val code = col("receipt")
    val time = col("completion time", "date")
    val details = col("details")
    val status = col("transaction status", "status")
    val paidIn = col("paid in")
    val withdrawn = col("withdrawn", "withdraw")
    val balance = col("balance")
    if (code < 0 || time < 0 || details < 0) return null
    return table.drop(headerAt + 1).mapNotNull { r ->
        val c = r.getOrNull(code)?.trim().orEmpty()
        if (!Regex("[A-Z0-9]{10}").matches(c)) return@mapNotNull null
        val date = r.getOrNull(time)?.trim()?.take(10).orEmpty()
        if (!validDate(date)) return@mapNotNull null
        val inText = r.getOrNull(paidIn)?.trim().orEmpty().replace(",", "")
        val outText = r.getOrNull(withdrawn)?.trim().orEmpty().replace(",", "")
        val signedAmount =
            when {
                inText.toDoubleOrNull()?.let { it != 0.0 } == true -> cents(inText.removePrefix("-"))
                outText.toDoubleOrNull()?.let { it != 0.0 } == true -> -cents(outText.removePrefix("-"))
                else -> return@mapNotNull null
            }
        Row(
            c,
            date,
            r.getOrNull(details)?.trim().orEmpty(),
            status < 0 || r.getOrNull(status)?.trim()?.equals("completed", true) == true,
            signedAmount,
            true,
            r.getOrNull(balance)?.trim()?.replace(",", "")?.toDoubleOrNull()?.let { (it * 100).toLong() },
        )
    }
}

fun parseMpesaStatement(raw: String): StatementResult {
    val rows = rowsFromCsv(raw) ?: rowsFromText(raw)
    var skipped = 0
    val messages =
        rows.groupBy { it.code }.mapNotNull { (code, group) ->
            val main = group.firstOrNull { "charge" !in it.details.lowercase() }
            if (main == null || !main.completed) {
                skipped++
                return@mapNotNull null
            }
            val kind = classify(main)
            if (kind == null) {
                skipped++
                return@mapNotNull null
            }
            val fee = group.filter { it !== main && "charge" in it.details.lowercase() && it.completed }.sumOf { kotlin.math.abs(it.amount) }
            val account = Regex("\\bacc\\.?\\s*([A-Za-z0-9-]+)", RegexOption.IGNORE_CASE).find(main.details)?.groupValues?.get(1)
            MpesaMessage(
                code,
                kind.first,
                kotlin.math.abs(main.amount),
                cleanPayee(kind.second),
                account,
                main.date,
                fee,
                (group.lastOrNull { it.balance != null } ?: main).balance,
            )
        }
    return StatementResult(messages, skipped, rows.size)
}

/** Imports a statement; the import is idempotent with SMS-recorded transactions (same codes). */
fun BudgetData.importMpesaStatement(raw: String): Pair<SmsImport, StatementResult> {
    val parsed = parseMpesaStatement(raw)
    require(parsed.rows > 0) {
        "No M-Pesa statement rows were found. Use the statement PDF from the M-Pesa app or its CSV export."
    }
    return importMpesaParsed(parsed.messages, since = null) to parsed
}
