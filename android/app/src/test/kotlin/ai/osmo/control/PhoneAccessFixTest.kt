package ai.osmo.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneAccessFixTest {
    private fun node(text: String?, editable: Boolean = false, focused: Boolean = false) = UiNode(
        text = text, contentDescription = null, clickable = editable,
        className = if (editable) "android.widget.EditText" else "android.widget.TextView",
        packageName = "com.example.app", bounds = IntBounds(0, 0, 500, 100),
        focused = focused, editable = editable,
    )

    private class Fake(var tree: UiNode) : ScreenSession {
        var typed: String? = null
        override fun currentForegroundApp() = "com.example.app"
        override fun captureTree() = tree
        override fun tap(x: Int, y: Int): Boolean {
            // Tapping the unfocused field focuses it.
            tree = UiNode(null, null, false, null, "com.example.app", IntBounds(0,0,500,500),
                children = listOf(UiNode("Search", null, true, "android.widget.EditText",
                    "com.example.app", IntBounds(0,0,500,100), focused = true, editable = true)))
            return true
        }
        override fun screenDown(screenHeightPx: Int) = true
        override fun screenUp(screenHeightPx: Int) = true
        override fun goHome() = true
        override fun goBack() = true
        override fun openAppByLabel(label: String) = true
        override fun openSettingsPage(page: String) = true
        override fun openUrl(url: String) = true
        override fun typeText(text: String): Boolean {
            typed = text
            tree = UiNode(null, null, false, null, "com.example.app", IntBounds(0,0,500,500),
                children = listOf(UiNode(text, null, true, "android.widget.EditText",
                    "com.example.app", IntBounds(0,0,500,100), focused = true, editable = true)))
            return true
        }
    }

    @Test fun typeTextTapsToFocusUnfocusedSearchField() {
        val root = UiNode(null, null, false, null, "com.example.app", IntBounds(0,0,500,500),
            children = listOf(node("Search", editable = true, focused = false)))
        val fake = Fake(root)
        val out = TaskExecutor(fake, { 1000 }, sleeper = {}).execute(PhoneTask.TypeText("badminton"))
        assertTrue(out is TaskExecutor.Outcome.Success)
        assertEquals("badminton", fake.typed)
    }

    @Test fun cameraCompoundParsesShutter() {
        assertEquals(
            listOf(PhoneTask.OpenApp("Camera"), PhoneTask.FindAndTap("Shutter")),
            CommandParser.parse("open Camera and take a photo"),
        )
    }

    @Test fun unparsedCompoundNotSilentlyDropped() {
        assertNull(CommandParser.parse("open YouTube and do something complicated with my playlist"))
    }

    @Test fun whatsappDraftParsesWithoutSend() {
        assertEquals(
            listOf(PhoneTask.OpenApp("WhatsApp"), PhoneTask.FindAndTap("Mom"),
                PhoneTask.TypeText("hello")),
            CommandParser.parse("open WhatsApp and draft message to Mom saying hello"),
        )
    }
}
