package com.centiox.verdant.driver

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import java.math.BigDecimal
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

/** Controls the installed production APK from another process, without linking app code. */
@RunWith(AndroidJUnit4::class)
class ReleaseFlowTest {
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val app = "com.centiox.verdant"

    @get:Rule
    val failureEvidence =
        object : TestWatcher() {
            override fun failed(error: Throwable, description: Description) {
                screenshot("android-release-failure.png")
                val xml = java.io.ByteArrayOutputStream()
                device.dumpWindowHierarchy(xml)
                xml.toString("UTF-8").chunked(3500).forEach {
                    android.util.Log.e("VerdantReleaseEvidence", it)
                }
            }
        }

    private fun node(selector: BySelector): UiObject2 =
        device.wait(Until.findObject(selector), 20_000)
            ?: error("Missing $selector. Foreground: ${device.currentPackageName}")

    private fun click(selector: BySelector) {
        node(selector).click()
        device.waitForIdle()
    }

    private fun navigate(selector: BySelector, destination: BySelector) {
        // Scope navigation to the app: Android 8 also exposes its system Home button as "Home".
        // Dialog teardown and navigation can occupy adjacent frames on API 26.
        // These navigation targets are idempotent; verify the destination, not just idle events.
        val appSelector = selector.pkg(app)
        repeat(3) {
            click(appSelector)
            if (device.wait(Until.hasObject(destination), 3_000)) return
        }
        error("Navigation did not reach $destination")
    }

    /** Finds [selector], scrolling until it sits clear of the bottom navigation bar. */
    private fun scrollFind(selector: BySelector, clearOfNavigation: Boolean = true): UiObject2 {
        repeat(8) {
            // A page transition may not emit accessibility events on older Android versions.
            // Wait for its content before moving the scroll position past a visible target.
            val found = device.wait(Until.findObject(selector), 1_500)
            if (
                found != null &&
                    found.visibleBounds.height() > 10 &&
                    (!clearOfNavigation || found.visibleBounds.bottom < device.displayHeight * 4 / 5)
            )
                return found
            device.swipe(
                device.displayWidth / 2,
                device.displayHeight * 3 / 4,
                device.displayWidth / 2,
                device.displayHeight / 2,
                30,
            )
            device.waitForIdle()
        }
        error("Could not scroll to $selector")
    }

    /** Taps a row and confirms its page opened; a tap during a fling on a slow device is lost. */
    private fun open(row: BySelector, opened: BySelector) {
        repeat(3) {
            scrollClick(row)
            if (device.wait(Until.hasObject(opened), 5_000)) return
        }
        error("Tapping $row did not open $opened")
    }

    private fun scrollClick(selector: BySelector, clearOfNavigation: Boolean = true) {
        scrollFind(selector, clearOfNavigation).click()
        device.waitForIdle()
    }

    private fun launch() {
        val result = device.executeShellCommand("am start -W -n $app/.MainActivity")
        assertTrue(
            "Launch: $result; foreground: ${device.currentPackageName}",
            device.wait(Until.hasObject(By.pkg(app)), 20_000),
        )
    }

    private fun hideKeyboard() {
        device.waitForIdle()
        if (
            InstrumentationRegistry.getInstrumentation().uiAutomation.windows.any {
                it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD
            }
        ) {
            device.pressBack()
            device.waitForIdle()
        }
    }

    private fun screenshot(name: String) {
        device.waitForIdle()
        device.executeShellCommand("mkdir -p /sdcard/Download/verdant-test-screenshots")
        device.executeShellCommand("screencap -p /sdcard/Download/verdant-test-screenshots/$name")
    }

    private fun amount(text: String) = BigDecimal(text.replace("$", "").replace(",", ""))

    @Test
    fun signedReleaseLedgerSurvivesProcessRestart() {
        assertTrue(device.executeShellCommand("pm clear $app").contains("Success"))
        launch()
        node(By.text("Start Now"))
        screenshot("android-release-welcome.png")
        click(By.text("Start Now"))
        node(By.clazz("android.widget.EditText")).text = "Alex Morgan"
        hideKeyboard()
        scrollClick(By.desc("Currency USD"))
        click(By.text("Explore with sample data"))
        scrollClick(By.text("Let’s get started"), clearOfNavigation = false)
        val balance = amount(node(By.res("total-balance")).text)
        screenshot("android-release-home.png")
        click(By.desc("Add transaction"))
        val fields = device.wait(Until.findObjects(By.clazz("android.widget.EditText")), 20_000)
        assertTrue("Amount and title fields are accessible", fields.size >= 2)
        fields[0].text = "49.99"
        fields[1].text = "Release verification purchase"
        hideKeyboard()
        scrollClick(By.text("Add transaction"), clearOfNavigation = false)
        assertTrue(device.wait(Until.gone(By.text("New transaction")), 20_000))
        assertEquals(
            balance.subtract(BigDecimal("49.99")),
            amount(node(By.res("total-balance")).text),
        )

        device.executeShellCommand("am force-stop $app")
        launch()
        assertEquals(
            balance.subtract(BigDecimal("49.99")),
            amount(node(By.res("total-balance")).text),
        )
        navigate(By.desc("Insights"), By.text("Spending Overview"))
        node(By.text("Spending Overview"))
        screenshot("android-release-analytics.png")
        navigate(By.desc("Budgets"), By.text("Categories"))
        node(By.text("Categories"))
        screenshot("android-release-budgets.png")
        navigate(By.desc("Activity"), By.res("transaction-search"))
        node(By.res("transaction-search")).text = "Release verification purchase"
        hideKeyboard()
        // The result row is a separate node from the search input.
        navigate(
            By.textContains("Release verification purchase").clazz("android.widget.TextView"),
            By.text("Edit transaction"),
        )
        hideKeyboard()
        scrollClick(By.text("Delete"), clearOfNavigation = false)
        node(By.text("Delete this transaction?"))
        device.findObjects(By.text("Delete")).last().click()
        device.waitForIdle()
        assertTrue(device.wait(Until.gone(By.text("Edit transaction")), 20_000))
        navigate(By.desc("Home"), By.res("total-balance"))
        assertEquals(balance, amount(node(By.res("total-balance")).text))
        navigate(By.desc("More"), By.res("settings-profile"))
        open(By.text("Appearance"), By.text("Accent color"))
        scrollClick(By.desc("Ocean background"))
        scrollFind(By.text("#268CBA"))
        scrollClick(By.res("background-motion"))
        // The accessibility snapshot of a toggled switch can lag behind the screen; the setting is
        // verified below from a fresh process. Give the encrypted write a moment before stopping.
        device.waitForIdle()
        Thread.sleep(1_500)
        device.executeShellCommand("am force-stop $app")
        launch()
        navigate(By.desc("More"), By.res("settings-profile"))
        open(By.text("Appearance"), By.text("Accent color"))
        scrollFind(By.text("#268CBA"))
        scrollFind(By.res("background-motion").checked(false))
        screenshot("android-release-appearance.png")
    }
}
