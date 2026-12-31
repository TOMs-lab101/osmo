package ai.osmo

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end tests that submit natural-language instructions through
 * OSMO's own UI and verify the resulting foreground app / visible text.
 * Deterministic typed commands need no AI provider.
 */
@RunWith(AndroidJUnit4::class)
class OsmoEndToEndTest {
    private lateinit var device: UiDevice

    @Before
    fun launchOsmo() {
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.pressHome()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = context.packageManager.getLaunchIntentForPackage("ai.osmo")!!
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        assertTrue(device.wait(Until.hasObject(By.pkg("ai.osmo").depth(0)), 10_000))
    }

    private fun submit(command: String) {
        val input = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 10_000)
            ?: error("OSMO input field not found")
        input.click()
        input.text = command
        device.pressEnter()
        Thread.sleep(6_000)
    }

    private fun foregroundPackage(): String = device.currentPackageName ?: ""

    @Test
    fun openSettingsThroughOsmo() {
        submit("Open Settings")
        assertTrue(
            "Expected Settings foreground, was ${foregroundPackage()}",
            foregroundPackage().contains("settings"),
        )
    }

    @Test
    fun openCalculatorThroughOsmo() {
        submit("Open Calculator")
        assertTrue(
            "Expected Calculator foreground, was ${foregroundPackage()}",
            foregroundPackage().contains("calculator"),
        )
    }

    @Test
    fun googleSearchThroughOsmo() {
        submit("Open Google and search Apple")
        // Results page, not OSMO chat echoing the query: foreground must
        // leave ai.osmo and show multiple result texts mentioning Apple.
        assertTrue("Still in OSMO; search did not execute", foregroundPackage() != "ai.osmo")
        val deadline = System.currentTimeMillis() + 20_000
        var resultTexts = 0
        while (System.currentTimeMillis() < deadline) {
            resultTexts = device.findObjects(By.textContains("Apple")).size
            if (resultTexts >= 3) break
            Thread.sleep(1_000)
        }
        assertTrue(
            "Expected >=3 Apple result texts, saw $resultTexts; foreground=${foregroundPackage()}",
            resultTexts >= 3,
        )
    }

    @Test
    fun youtubeSearchThroughOsmo() {
        submit("Search YouTube for Tom")
        assertTrue("Still in OSMO; search did not execute", foregroundPackage() != "ai.osmo")
        val deadline = System.currentTimeMillis() + 20_000
        var resultTexts = 0
        while (System.currentTimeMillis() < deadline) {
            resultTexts = device.findObjects(By.textContains("Tom")).size
            if (resultTexts >= 3) break
            Thread.sleep(1_000)
        }
        assertTrue(
            "Expected >=3 Tom result texts, saw $resultTexts; foreground=${foregroundPackage()}",
            resultTexts >= 3,
        )
    }

    @Test
    fun openSettingsAndFindDisplay() {
        submit("Open Settings and tap Display")
        val saw = device.wait(Until.hasObject(By.textContains("Display")), 15_000)
        assertTrue("Display settings not reached; foreground=${foregroundPackage()}", saw)
    }

    @Test
    fun notificationsAndReturn() {
        submit("notifications")
        Thread.sleep(3_000)
        device.pressBack()
        Thread.sleep(2_000)
        assertTrue("Did not return from notifications", foregroundPackage() == "ai.osmo")
    }

    @Test
    fun calculatorExpression() {
        submit("Open Calculator and calculate 245 x 18")
        val saw = device.wait(Until.hasObject(By.textContains("4,410")), 20_000) ||
            device.wait(Until.hasObject(By.textContains("4410")), 5_000)
        assertTrue("Calculator result 4410 not shown; foreground=${foregroundPackage()}", saw)
    }

    @Test
    fun switchAppsAndReturn() {
        submit("Open Settings")
        device.wait(Until.hasObject(By.pkg("com.android.settings")), 15_000)
        device.pressHome(); Thread.sleep(1_000)
        val intent = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.packageManager.getLaunchIntentForPackage("ai.osmo")
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.startActivity(intent)
        val back = device.wait(Until.hasObject(By.pkg("ai.osmo")), 10_000)
        assertTrue("Did not return to OSMO", back)
    }

    @Test
    fun crossAppSettingsThenCalculator() {
        submit("Open Settings and tap Display")
        assertTrue(device.wait(Until.hasObject(By.textContains("Display")), 15_000))
        device.pressHome(); Thread.sleep(1_000)
        val intent = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.packageManager.getLaunchIntentForPackage("ai.osmo")
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.startActivity(intent)
        device.wait(Until.hasObject(By.pkg("ai.osmo")), 10_000)
        submit("Open Calculator and calculate 245 x 18")
        val saw = device.wait(Until.hasObject(By.textContains("4,410")), 20_000) ||
            device.wait(Until.hasObject(By.textContains("4410")), 5_000)
        assertTrue("Cross-app calculator result not shown", saw)
    }
}
