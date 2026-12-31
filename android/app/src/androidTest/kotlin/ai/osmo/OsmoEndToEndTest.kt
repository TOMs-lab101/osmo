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
        val sawResults = device.wait(Until.hasObject(By.textContains("Apple")), 15_000)
        assertTrue("Google results for Apple not visible; foreground=${foregroundPackage()}", sawResults)
    }

    @Test
    fun youtubeSearchThroughOsmo() {
        submit("Search YouTube for Tom")
        val sawTom = device.wait(Until.hasObject(By.textContains("Tom")), 15_000)
        assertTrue("YouTube results for Tom not visible; foreground=${foregroundPackage()}", sawTom)
    }
}
