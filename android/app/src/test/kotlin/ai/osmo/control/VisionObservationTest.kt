package ai.osmo.control

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VisionObservationTest {
    private fun summary(texts: List<String>) = ScreenSummary(
        packageName = "com.example",
        windowTitle = null,
        capturedAt = 0L,
        elements = texts.map { ScreenElement(it, null, null, false, false, false, null) },
    )

    @Test
    fun `thin accessibility summary is insufficient`() {
        assertTrue(VisionObservation.accessibilityInsufficient(null))
        assertTrue(VisionObservation.accessibilityInsufficient(summary(listOf("OK"))))
    }

    @Test
    fun `rich accessibility summary is sufficient`() {
        assertFalse(VisionObservation.accessibilityInsufficient(summary(listOf("Wi-Fi", "Bluetooth", "Display", "Sound"))))
    }

    @Test
    fun `no consent session means no screenshot`() {
        // No capture service running in unit tests: must return null, never fabricate.
        assertNull(VisionObservation.screenshotIfNeeded(null))
    }
}
