package com.centiox.verdant

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat

/** Headline numbers roll when they change and dissolve when hidden; both settle cleanly. */
@OptIn(ExperimentalTestApi::class)
class NumberMotionTest {
    @get:org.junit.Rule val timeout: org.junit.rules.Timeout = org.junit.rules.Timeout.seconds(180)

    private fun SkikoComposeUiTest.frame(name: String): ByteArray {
        val bytes =
            org.jetbrains.skia.Image.makeFromBitmap(onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap())
                .encodeToData(EncodedImageFormat.PNG)!!
                .bytes
        File(System.getProperty("verdant.screenshots"), "motion").apply { mkdirs() }.resolve("$name.png").writeBytes(bytes)
        return bytes
    }

    @Test
    fun balanceRollsAndPrivacyDissolves() =
        runSkikoComposeUiTest(size = Size(1080f, 1200f), density = Density(3f)) {
            val data = BudgetData(name = "Wanjiru", currency = "KES", onboarded = true, accounts = listOf(Account(openingBalance = 1_024_500)))
            val storage =
                object : BudgetStorage {
                    var text: String? = encodeBackup(data)
                    override suspend fun read() = text
                    override suspend fun write(json: String) {
                        text = json
                    }
                }
            val repository = BudgetRepository(storage)
            setContent { App(repository, {}, {}) }
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag("total-balance").fetchSemanticsNodes().isNotEmpty() }
            mainClock.autoAdvance = false
            mainClock.advanceTimeBy(1500)
            onNodeWithTag("total-balance").assertTextEquals(money(1_024_500, "KES"))
            val before = frame("1-before")

            // A new expense: digits roll down to the new value.
            runBlocking { repository.update { it.withEntry(Entry("e", "Lunch", 45_000, "expense", "Dining", today().toString())) } }
            mainClock.advanceTimeByFrame()
            mainClock.advanceTimeBy(120)
            val rolling = frame("2-rolling")
            mainClock.advanceTimeBy(1500)
            val settled = frame("3-settled")
            mainClock.advanceTimeBy(500)
            assertTrue(frame("3b-still").contentEquals(settled), "The roll must settle")
            assertFalse(rolling.contentEquals(before) || rolling.contentEquals(settled), "The roll must show in-between frames")
            onNodeWithTag("total-balance").assertTextEquals(money(979_500, "KES"))

            // Hide: each digit dissolves into a dot in a left-to-right wave.
            onNodeWithContentDescription("Hide balances").performClick()
            mainClock.advanceTimeByFrame()
            mainClock.advanceTimeBy(200)
            val hiding = frame("4-hiding")
            mainClock.advanceTimeBy(1500)
            val hidden = frame("5-hidden")
            onNodeWithTag("total-balance").assertTextEquals(maskedMoney(money(979_500, "KES"), "KES"))
            assertFalse(hiding.contentEquals(hidden), "Hiding must animate")

            // Reveal: digits come back into focus.
            onNodeWithContentDescription("Show balances").performClick()
            mainClock.advanceTimeByFrame()
            mainClock.advanceTimeBy(200)
            frame("6-revealing")
            mainClock.advanceTimeBy(1500)
            frame("7-revealed")
            onNodeWithTag("total-balance").assertTextEquals(money(979_500, "KES"))
            assertEquals(false, repository.data.value.hideBalances)
        }
}
