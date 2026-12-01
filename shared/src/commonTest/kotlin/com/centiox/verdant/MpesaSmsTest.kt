package com.centiox.verdant

import kotlin.test.*

class MpesaSmsTest {
    private val send =
        "TKL1ABCD2E Confirmed. Ksh1,000.00 sent to JOHN DOE 0712345678 on 21/11/26 at 3:45 PM. New M-PESA balance is Ksh2,345.50. Transaction cost, Ksh13.00. Amount you can transact within the day is 499,000.00."
    private val paybill =
        "TKL2BCDE3F Confirmed. Ksh2,500.00 sent to KPLC PREPAID for account 12345678 on 22/11/26 at 9:01 AM New M-PESA balance is Ksh1,000.00. Transaction cost, Ksh33.00."
    private val buyGoods =
        "TKL3CDEF4G Confirmed. Ksh350.00 paid to NAIVAS SUPERMARKET. on 23/11/26 at 6:10 PM.New M-PESA balance is Ksh650.00. Transaction cost, Ksh0.00."
    private val received =
        "TKL4DEFG5H Confirmed.You have received Ksh5,000.00 from JANE WANJIKU 0798765432 on 24/11/26 at 10:00 AM  New M-PESA balance is Ksh5,650.00."
    private val withdraw =
        "TKL5EFGH6I Confirmed.on 25/11/26 at 1:15 PMWithdraw Ksh2,000.00 from 123456 - MAMA SHOP AGENCY New M-PESA balance is Ksh3,621.00. Transaction cost, Ksh29.00."
    private val airtime =
        "TKL6FGHI7J confirmed.You bought Ksh100.00 of airtime on 26/11/26 at 8:00 AM.New M-PESA balance is Ksh3,521.00. Transaction cost, Ksh0.00."
    private val pochi =
        "TKL7GHIJ8K Confirmed. Ksh200.00 sent to MARY FRUITS on 27/11/26 at 4:00 PM. New M-PESA balance is Ksh3,314.00. Transaction cost, Ksh7.00."

    @Test
    fun parsesEveryCommonMessageType() {
        parseMpesaSms(send)!!.let {
            assertEquals(MpesaKind.Send, it.kind)
            assertEquals(100000, it.amount)
            assertEquals("John Doe", it.counterparty)
            assertEquals("2026-11-21", it.date)
            assertEquals(1300, it.fee)
            assertEquals(234550, it.balance)
        }
        parseMpesaSms(paybill)!!.let {
            assertEquals(MpesaKind.Paybill, it.kind)
            assertEquals("KPLC Prepaid", it.counterparty)
            assertEquals("12345678", it.account)
            assertEquals(3300, it.fee)
        }
        parseMpesaSms(buyGoods)!!.let {
            assertEquals(MpesaKind.BuyGoods, it.kind)
            assertEquals("Naivas Supermarket", it.counterparty)
            assertEquals(0, it.fee)
        }
        assertEquals(MpesaKind.Received, parseMpesaSms(received)!!.kind)
        assertEquals("Jane Wanjiku", parseMpesaSms(received)!!.counterparty)
        parseMpesaSms(withdraw)!!.let {
            assertEquals(MpesaKind.Withdraw, it.kind)
            assertEquals(2900, it.fee)
            assertEquals("Mama Shop Agency", it.counterparty)
        }
        assertEquals(MpesaKind.Airtime, parseMpesaSms(airtime)!!.kind)
        assertEquals(MpesaKind.Pochi, parseMpesaSms(pochi)!!.kind)
    }

    @Test
    fun ignoresUnrelatedOrFailedMessages() {
        assertNull(parseMpesaSms("Hello, your bundle has expired."))
        assertNull(
            parseMpesaSms(
                "TKL8HIJK9L Confirmed. Transaction TKL1ABCD2E has been reversed. New M-PESA balance is Ksh100.00 on 21/11/26"
            )
        )
        assertNull(parseMpesaSms("Failed. You do not have enough money in your M-PESA account."))
    }

    @Test
    fun importRecordsFeesOnceAndIsIdempotent() {
        val start = BudgetData(name = "A", currency = "KES", onboarded = true)
        val first = start.importMpesaMessages(listOf(send, paybill, buyGoods, received, withdraw, airtime, pochi))
        assertEquals(7, first.added.size)
        val ledger = first.data
        validate(ledger)
        val mpesa = ledger.accounts.single { it.kind == "M-Pesa" }
        assertTrue(ledger.accounts.any { it.kind == "Cash" })
        // Opening balance aligns the account with the latest SMS balance (Ksh3,314.00).
        assertEquals(331400, ledger.accountBalance(mpesa.id))
        assertEquals(1, ledger.accounts.count { it.kind == "M-Pesa" })
        assertFalse(ledger.accounts.any { it.name == "Main account" })
        val kplc = ledger.transactions.single { it.id == "mpesa-tkl2bcde3f" }
        assertEquals("Utilities", kplc.category)
        assertEquals(3300, kplc.fee!!.amount)
        assertTrue(kplc.fee!!.confirmed)
        assertEquals("Groceries", ledger.transactions.single { it.id == "mpesa-tkl3cdef4g" }.category)
        val cash = ledger.transactions.single { it.id == "mpesa-tkl5efgh6i" }
        assertEquals("transfer", cash.type)
        // Fees land in the fee category: 13 + 33 + 0 + 29 + 0 + 7.
        assertEquals(8200, totals(ledger, "2026-11").byCategory[FEE_CATEGORY])

        val again = ledger.importMpesaMessages(listOf(send, paybill))
        assertTrue(again.added.isEmpty())
        assertEquals(ledger.transactions.size, again.data.transactions.size)

        val deleted = ledger.deleteEntries(setOf("mpesa-tkl1abcd2e"))
        assertTrue(deleted.importMpesaMessages(listOf(send)).added.isEmpty())
    }

    @Test
    fun learnedPayeeCategoryWins() {
        val ledger =
            BudgetData(name = "A", currency = "KES", onboarded = true, payeeCategories = mapOf("john doe" to "Dining"))
        assertEquals("Dining", ledger.importMpesaMessages(listOf(send)).added.single().category)
    }

    @Test
    fun sinceDateSkipsOlderMessages() {
        val ledger = BudgetData(name = "A", currency = "KES", onboarded = true)
        assertEquals(1, ledger.importMpesaMessages(listOf(send, pochi), since = "2026-11-25").added.size)
    }

    @Test
    fun editedTariffOverridesDefaults() {
        val ledger =
            BudgetData(
                name = "A",
                currency = "KES",
                onboarded = true,
                customTariff = listOf(TariffBand("Send to M-Pesa", 1, 250000, 5)),
            )
        assertEquals(500, ledger.quoteFee("Send to M-Pesa", 100000)!!.amount)
        assertEquals(CUSTOM_TARIFF, ledger.quoteFee("Send to M-Pesa", 100000)!!.tariff)
        // Other kinds still use Safaricom's schedule.
        assertEquals(2900, ledger.quoteFee("Agent withdrawal", 100000)!!.amount)
        assertFailsWith<IllegalArgumentException> {
            validateTariff(listOf(TariffBand("Send to M-Pesa", 1, 100, 0), TariffBand("Send to M-Pesa", 50, 200, 1)))
        }
    }

    private val fromShwari =
        "TKM1ABCD2E Confirmed. Ksh5,000.00 transferred from M-Shwari account on 20/11/26 at 8:00 AM. M-Shwari balance is Ksh20,000.00 .M-PESA balance is Ksh5,100.00 .Transaction cost Ksh.0.00"
    private val toShwari =
        "TKM2BCDE3F Confirmed.Ksh2,000.00 transferred to M-Shwari account on 28/11/26 at 9:00 PM. M-PESA balance is Ksh1,314.00 .New M-Shwari saving account balance is Ksh22,000.00. Transaction cost Ksh.0.00"

    @Test
    fun mshwariMovesAreTransfersNotSpending() {
        parseMpesaSms(fromShwari)!!.let {
            assertEquals(MpesaKind.FromMshwari, it.kind)
            assertEquals(500000, it.amount)
            assertEquals(0, it.fee)
            assertEquals(2000000, it.savingsBalance)
        }
        assertEquals(MpesaKind.ToMshwari, parseMpesaSms(toShwari)!!.kind)
        val start = BudgetData(name = "A", currency = "KES", onboarded = true)
        val ledger = start.importMpesaMessages(listOf(fromShwari, send, toShwari)).data
        validate(ledger)
        val savings = ledger.accounts.single { it.name == "M-Shwari" }
        assertEquals("Savings", savings.kind)
        // Latest M-Shwari balance in the messages is Ksh22,000.00.
        assertEquals(2200000, ledger.accountBalance(savings.id))
        val mpesa = ledger.accounts.single { it.kind == "M-Pesa" }
        assertEquals(131400, ledger.accountBalance(mpesa.id))
        val month = totals(ledger, "2026-11")
        // Only the 1,000 send and its 13 fee count as spending; savings moves do not.
        assertEquals(101300, month.spent)
        assertEquals(0, month.income)
    }
}

class MpesaHelpersTest {
    private val base = BudgetData(name = "A", currency = "KES", onboarded = true)

    @Test
    fun feeTipSuggestsTrimmingJustOverABand() {
        // KES 1,005 costs 23; KES 1,000 costs 13.
        val tip = base.feeTip("Send to M-Pesa", 100500)!!
        assertEquals(100000, tip.amount)
        assertEquals(1000, tip.saving)
        // Far above the boundary: no tip.
        assertNull(base.feeTip("Send to M-Pesa", 140000))
        // Free amounts have nothing to save.
        assertNull(base.feeTip("Send to M-Pesa", 9000))
    }

    @Test
    fun reviewQueueAndPayeeLearning() {
        val sms =
            "TKL9ABCD1E Confirmed. Ksh450.00 paid to MAMA MBOGA STALL. on 21/11/26 at 3:45 PM.New M-PESA balance is Ksh1,000.00. Transaction cost, Ksh0.00."
        val ledger = base.importMpesaMessages(listOf(sms)).data
        assertEquals(100000, ledger.mpesaReported)
        assertEquals(0, ledger.mpesaDrift())
        assertEquals(1, ledger.needsReview().size)
        val reviewed = ledger.categorisePayee("Mama Mboga Stall", "Groceries")
        validate(reviewed)
        assertTrue(reviewed.needsReview().isEmpty())
        assertEquals("Groceries", reviewed.transactions.single().category)
        assertEquals("Groceries", reviewed.payeeCategories["mama mboga stall"])
    }
}
