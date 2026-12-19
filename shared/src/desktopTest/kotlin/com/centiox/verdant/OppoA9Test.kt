package com.centiox.verdant

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat

/**
 * OPPO A9: 1080 × 2340 px at 480 dpi (3×) = 360 × 780 dp. Also checked with ColorOS's status bar
 * and gesture bar removed (≈ 48 dp) and at the large text setting.
 */
@OptIn(ExperimentalTestApi::class)
class OppoA9Test {
    @get:org.junit.Rule val timeout: org.junit.rules.Timeout = org.junit.rules.Timeout.seconds(300)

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
        val directory = File(System.getProperty("verdant.screenshots"), "oppo-a9")
        directory.mkdirs()
        val image = onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()
        File(directory, "$name.png")
            .writeBytes(org.jetbrains.skia.Image.makeFromBitmap(image).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    private fun ledger(): BudgetData {
        val d = today()
        fun sms(code: String, body: String) = "$code Confirmed. $body on ${d.day}/${d.month.ordinal + 1}/${d.year % 100} at 9:00 AM. New M-PESA balance is Ksh4,000.00. Transaction cost, Ksh13.00."
        val base = sampleData("Wanjiru Kamau", "KES")
        return base.copy(smsImport = true)
            .importMpesaMessages(
                listOf(
                    sms("TKA1AAAA1A", "Ksh1,000.00 sent to JOHN DOE 0712345678"),
                    sms("TKA2AAAA2A", "Ksh450.00 paid to MAMA MBOGA STALL."),
                ),
                since = null,
            )
            .data
    }

    private fun SkikoComposeUiTest.assertClearOfNavigation(node: SemanticsNodeInteraction) {
        node.assertIsDisplayed()
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val nav = onNodeWithContentDescription("Home").fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.bottom <= nav.top + 1, "Content must end above navigation: $bounds / $nav")
    }

    private fun SkikoComposeUiTest.assertFitsWidth(widthPx: Float) {
        // Every visible node must stay inside the screen horizontally.
        onAllNodes(isRoot()).onLast().fetchSemanticsNode()
        val offenders =
            onAllNodes(hasText("", substring = true) or hasClickAction())
                .fetchSemanticsNodes()
                .filter { it.boundsInRoot.width > 0 && (it.boundsInRoot.right > widthPx + 1 || it.boundsInRoot.left < -1) }
                .filter { node -> node.boundsInRoot.top >= 0 }
        assertTrue(offenders.isEmpty(), "Content overflows the screen width: ${offenders.map { it.boundsInRoot }}")
    }

    private fun tour(heightPx: Float, fontScale: Float, label: String) =
        runSkikoComposeUiTest(size = Size(1080f, heightPx), density = Density(3f, fontScale)) {
            setContent { App(BudgetRepository(storage(ledger())), {}, {}, platform = PlatformServices(smsSupported = true)) }
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag("total-balance").fetchSemanticsNodes().isNotEmpty() }
            shot("$label-1-home")
            onNodeWithTag("home-transactions").performScrollTo()
            assertClearOfNavigation(onNodeWithTag("home-transactions").onChildren().onLast())
            for ((tab, scroll) in listOf("Activity" to "transaction-list", "Budgets" to "budgets-scroll", "Insights" to "analytics-scroll", "More" to "settings-scroll")) {
                onNodeWithContentDescription(tab).performClick()
                waitForIdle()
                shot("$label-2-${tab.lowercase()}")
                repeat(6) { onNodeWithTag(scroll).performTouchInput { swipeUp() } }
                waitForIdle()
                shot("$label-3-${tab.lowercase()}-bottom")
            }
            onNodeWithTag("settings-footer").performScrollTo()
            assertClearOfNavigation(onNodeWithTag("settings-footer"))
            onNodeWithText("Bills & recurring").performScrollTo().performClick()
            waitForIdle()
            shot("$label-4-bills")
            onNodeWithContentDescription("Close tools").performClick()
            onNodeWithText("Transaction fees").performScrollTo().performClick()
            onNodeWithText("Fee rates").performClick()
            waitForIdle()
            shot("$label-5-fee-rates")
            onNodeWithContentDescription("Close tools").performClick()
            onNodeWithText("SMS import").performClick()
            waitForIdle()
            shot("$label-6-sms")
            onNodeWithContentDescription("Close tools").performClick()
            onNodeWithContentDescription("Close tools").performClick()
            onNodeWithContentDescription("Home").performClick()
            waitForIdle()
            onNodeWithTag("home-review").performScrollTo().performClick()
            waitForIdle()
            shot("$label-7-review")
            onNodeWithContentDescription("Close tools").performClick()
            onNodeWithContentDescription("Add transaction").performScrollTo().performClick()
            waitForIdle()
            onNodeWithTag("entry-amount").performTextInput("1005")
            waitForIdle()
            shot("$label-8-entry")
            // The save button is pinned and must be fully on screen without scrolling.
            val save = onNodeWithTag("save-entry").fetchSemanticsNode().boundsInRoot
            assertTrue(save.bottom <= heightPx && save.top >= 0, "Save button off screen: $save")
            assertFitsWidth(1080f)
        }

    @Test fun fullScreenNormalText() = tour(2340f, 1f, "a9-full")

    /** Status bar (~24 dp) and gesture bar (~24 dp) take 144 px at 3×. */
    @Test fun withSystemBarsNormalText() = tour(2196f, 1f, "a9-bars")

    @Test fun withSystemBarsLargeText() = tour(2196f, 1.3f, "a9-bars-large")

    @Test
    fun onboardingFits() =
        runSkikoComposeUiTest(size = Size(1080f, 2196f), density = Density(3f, 1.3f)) {
            setContent { App(BudgetRepository(storage(null)), {}, {}) }
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag("start").fetchSemanticsNodes().isNotEmpty() }
            shot("a9-onboard-1-welcome")
            onNodeWithTag("start").performScrollTo().assertIsDisplayed().performClick()
            waitForIdle()
            shot("a9-onboard-2-setup")
            onNodeWithTag("finish-setup").performScrollTo().assertIsDisplayed()
            assertFitsWidth(1080f)
        }
}
