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
            onNodeWithContentDescription("New transaction").performClick()
            waitForIdle()
            shot("20-entry-sheet")
        }
}
