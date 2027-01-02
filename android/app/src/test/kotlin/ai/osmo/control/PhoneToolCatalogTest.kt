package ai.osmo.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The capability catalog: the toolset and the capability instructions given to
 * the model must be generated from the real capability set, never from a stale
 * hand-written list.
 */
class PhoneToolCatalogTest {

    @Test
    fun `catalog generates the full phone control toolset`() {
        val tools = PhoneToolCatalog.createToolDefinitions()
        assertEquals(
            listOf("open_app", "open_settings", "open_url", "web_search", "find_and_tap", "scroll", "home", "back", "type_text", "observe_screen", "swipe", "long_press", "recents", "notifications", "submit", "clear_text", "wait_for"),
            tools.map { it.name },
        )
    }

    @Test
    fun `capability instructions cover every generated tool and the loop rules`() {
        val instructions = PhoneToolCatalog.capabilityInstructions()
        listOf("open_app", "open_settings", "open_url", "web_search", "find_and_tap", "scroll", "home", "back", "type_text", "observe_screen", "swipe", "long_press", "recents", "notifications", "submit", "clear_text", "wait_for").forEach { name ->
            assertTrue(instructions.contains(name))
        }
        assertTrue(instructions.contains("You have exactly the following phone tools"))
        assertTrue(instructions.contains("you never grant approval yourself"))
        assertTrue(instructions.contains("never claim an action succeeded without a successful result"))
    }
}

