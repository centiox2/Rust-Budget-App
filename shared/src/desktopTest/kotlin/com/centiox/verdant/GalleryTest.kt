package com.centiox.verdant

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import java.io.File
import kotlin.test.Test
import org.jetbrains.skia.EncodedImageFormat

/** Renders every surface at OPPO A9 size (360 × 732 dp with system bars) for visual review. */
@OptIn(ExperimentalTestApi::class)
class GalleryTest {
    @get:org.junit.Rule val timeout: org.junit.rules.Timeout = org.junit.rules.Timeout.seconds(600)

    private fun storage(initial: BudgetData?) =
        object : BudgetStorage {
            var text = initial?.let(::encodeBackup)

            override suspend fun read() = text

            override suspend fun write(json: String) {
                text = json
            }
        }

    private fun SkikoComposeUiTest.shot(name: String) {
        mainClock.advanceTimeBy(1500)
        waitForIdle()
        val directory = File(System.getProperty("verdant.screenshots"), "gallery")
        directory.mkdirs()
        val image = onAllNodes(isRoot()).onLast().captureToImage().asSkiaBitmap()
        File(directory, "$name.png").writeBytes(org.jetbrains.skia.Image.makeFromBitmap(image).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    }

    private fun sample(theme: String, language: String = "en") =
        richSampleData(BudgetData(name = "Wanjiru Kamau", currency = "KES", onboarded = true, theme = theme, language = language)).copy(sampleMode = true)

    private fun tabs(theme: String, language: String = "en") =
        runSkikoComposeUiTest(size = Size(1080f, 2196f), density = Density(3f)) {
            val prefix = "$theme-$language"
            setContent { App(BudgetRepository(storage(sample(theme, language))), {}, {}, platform = PlatformServices(smsSupported = true, pickPhoto = {})) }
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag("total-balance").fetchSemanticsNodes().isNotEmpty() }
            shot("$prefix-01-home")
            onNodeWithTag("home-screen").performTouchInput { swipeUp() }
            shot("$prefix-02-home-scrolled")
            for ((i, tab) in listOf("Activity", "Budgets", "Insights", "More").withIndex()) {
                onNodeWithContentDescription(tab).performClick()
                shot("$prefix-1$i-${tab.lowercase()}")
                if (tab == "Insights") {
                    onNodeWithTag("spending-calendar").performScrollTo()
                    shot("$prefix-1$i-insights-2")
                    onNodeWithTag("trends-card").performScrollTo()
                    shot("$prefix-1$i-insights-3")
                }
            }
            onNodeWithContentDescription("Home").performClick()
            onNodeWithContentDescription("Add transaction").performScrollTo().performClick()
            onNodeWithTag("entry-amount").performTextInput("1005")
            shot("$prefix-20-entry")
        }

    private fun page(theme: String, key: String, data: BudgetData = sample(theme)) =
        runSkikoComposeUiTest(size = Size(1080f, 2196f), density = Density(3f)) {
            setContent {
                VerdantTheme(data) {
                    Box(Modifier.fillMaxSize().background(Canvas)) {
                        PlanningScreen(key, data, {}, {}, {}, {}, {}, {}, {}, PlatformServices(smsSupported = true, exportPdf = {}, importStatement = {}), onImportStatement = {}, onSample = {})
                    }
                }
            }
            shot("$theme-30-${key.lowercase()}")
        }

    @Test fun darkTabs() = tabs("dark")

    @Test fun lightTabs() = tabs("light")

    @Test fun swahiliTabs() = tabs("dark", "sw")

    @Test
    fun darkPages() {
        listOf("Accounts", "Payments", "Debts", "Report", "Calculators", "Sms", "FeeRates", "Review", "Data", "Appearance", "Goals", "Diagnostics").forEach { page("dark", it) }
    }

    @Test
    fun lightPages() {
        listOf("Accounts", "Debts", "Report", "Calculators", "Appearance").forEach { page("light", it) }
    }

    @Test
    fun onboarding() =
        runSkikoComposeUiTest(size = Size(1080f, 2196f), density = Density(3f)) {
            setContent { App(BudgetRepository(storage(null)), {}, {}) }
            waitUntil(timeoutMillis = 10_000) { onAllNodesWithTag("start").fetchSemanticsNodes().isNotEmpty() }
            shot("dark-00-welcome")
            onNodeWithTag("start").performClick()
            shot("dark-00-setup")
        }
}
