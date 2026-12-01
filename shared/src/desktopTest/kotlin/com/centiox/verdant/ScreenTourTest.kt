package com.centiox.verdant

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.*
import java.io.File
import kotlin.test.Test
import org.jetbrains.skia.EncodedImageFormat

/** Renders every primary surface so visual changes can be reviewed from CI artifacts. */
@OptIn(ExperimentalTestApi::class)
class ScreenTourTest {
    @get:org.junit.Rule val timeout: org.junit.rules.Timeout = org.junit.rules.Timeout.seconds(180)

    private fun storage(initial: BudgetData?) =
        object : BudgetStorage {
            var text = initial?.let(::encodeBackup)

            override suspend fun read() = text

            override suspend fun write(json: String) {
                text = json
            }
        }

    private fun SkikoComposeUiTest.shot(name: String) {
        mainClock.advanceTimeBy(1200)
        waitForIdle()
        val directory = File(System.getProperty("verdant.screenshots"), "tour")
        directory.mkdirs()
        val image = onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()
        File(directory, "$name.png")
            .writeBytes(
                org.jetbrains.skia.Image.makeFromBitmap(image)
                    .encodeToData(EncodedImageFormat.PNG)!!
                    .bytes
            )
    }

    @Test
    fun tourOfOnboarding() =
        runSkikoComposeUiTest(size = Size(393f, 852f)) {
            setContent { App(BudgetRepository(storage(null)), {}, {}) }
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag("start").fetchSemanticsNodes().isNotEmpty() }
            shot("01-welcome")
            onNodeWithTag("start").performClick()
            waitForIdle()
            shot("02-setup")
        }

    @Test
    fun tourOfMainScreens() =
        runSkikoComposeUiTest(size = Size(393f, 852f)) {
            setContent {
                App(BudgetRepository(storage(sampleData("Alex Morgan", "KES"))), {}, {})
            }
            waitUntil(timeoutMillis = 10_000) {
                onAllNodesWithTag("total-balance").fetchSemanticsNodes().isNotEmpty()
            }
            shot("10-home")
            for ((label, name) in listOf("Activity" to "11-activity", "Budgets" to "12-budgets", "Insights" to "13-insights", "More" to "14-more")) {
                onNodeWithContentDescription(label).performClick()
                waitForIdle()
                shot(name)
            }
            onNodeWithText("Bills & recurring").performClick()
            waitForIdle()
            shot("15-bills")
            onNodeWithContentDescription("Close tools").performClick()
            waitForIdle()
            onNodeWithText("Transaction fees").performClick()
            waitForIdle()
            onNodeWithText("Fee rates").performClick()
            waitForIdle()
            shot("16-fee-rates")
            onNodeWithContentDescription("Close tools").performClick()
            waitForIdle()
            onNodeWithText("SMS import").performClick()
            waitForIdle()
            shot("17-sms")
            onNodeWithContentDescription("Close tools").performClick()
            waitForIdle()
            onNodeWithContentDescription("Close tools").performClick()
            waitForIdle()
            onNodeWithContentDescription("Home").performClick()
            waitForIdle()
            onNodeWithContentDescription("Add transaction").performClick()
            waitForIdle()
            shot("20-entry-sheet")
        }

    @Test
    fun tourOfMpesaFeatures() =
        runSkikoComposeUiTest(size = Size(393f, 852f)) {
            val sms =
                listOf(
                    "TKM1ABCD2E Confirmed. Ksh5,000.00 transferred from M-Shwari account on ${today().day}/${today().month.ordinal + 1}/${today().year % 100} at 8:00 AM. M-Shwari balance is Ksh20,000.00 .M-PESA balance is Ksh5,100.00 .Transaction cost Ksh.0.00",
                    "TKL9ABCD1E Confirmed. Ksh450.00 paid to MAMA MBOGA STALL. on ${today().day}/${today().month.ordinal + 1}/${today().year % 100} at 3:45 PM.New M-PESA balance is Ksh4,650.00. Transaction cost, Ksh0.00.",
                    "TKL2BCDE3F Confirmed. Ksh1,500.00 sent to KPLC PREPAID for account 12345678 on ${today().day}/${today().month.ordinal + 1}/${today().year % 100} at 9:01 AM New M-PESA balance is Ksh3,135.00. Transaction cost, Ksh15.00.",
                )
            val data = BudgetData(name = "Wanjiru", currency = "KES", onboarded = true).importMpesaMessages(sms, since = null).data
            setContent { App(BudgetRepository(storage(data)), {}, {}, platform = PlatformServices(smsSupported = true)) }
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag("total-balance").fetchSemanticsNodes().isNotEmpty() }
            shot("30-home-review")
            onNodeWithTag("home-review").performClick()
            waitForIdle()
            shot("31-review")
            onNodeWithContentDescription("File Mama Mboga Stall under Groceries").performClick()
            waitForIdle()
            onNodeWithContentDescription("Close tools").performClick()
            waitForIdle()
            onNodeWithContentDescription("More").performClick()
            waitForIdle()
            onNodeWithText("Accounts").performClick()
            waitForIdle()
            shot("32-accounts")
            onNodeWithContentDescription("Close tools").performClick()
            waitForIdle()
            onNodeWithContentDescription("Home").performClick()
            waitForIdle()
            onNodeWithContentDescription("Add transaction").performClick()
            waitForIdle()
            onNodeWithTag("entry-amount").performTextInput("1005")
            waitForIdle()
            shot("33-fee-tip")
        }
}
