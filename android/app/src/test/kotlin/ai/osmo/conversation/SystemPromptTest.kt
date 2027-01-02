package ai.osmo.conversation

import ai.osmo.data.Message
import ai.osmo.data.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemPromptTest {

    @Test
    fun `compose separates identity rules policy capabilities and runtime context`() {
        val prompt = SystemPrompt.compose(
            accessibilityEnabled = false,
            modelId = "model-x",
            providerId = "provider-y",
            dateLine = "Sat 2027-01-02 19:46",
            capabilityInstructions = "CAPS",
        )
        assertTrue(prompt.contains("You are OSMO"))
        assertTrue(prompt.contains("Agent rules:"))
        assertTrue(prompt.contains("Tool and permission policy:"))
        assertTrue(prompt.contains("CAPS"))
        assertTrue(prompt.contains("NOT enabled"))
        assertTrue(prompt.contains("model-x"))
        assertFalse(prompt.contains("apiKey", ignoreCase = true))
    }

    @Test
    fun `selectContext drops local system notices and blank drafts`() {
        val messages = listOf(
            Message(1, MessageRole.USER, "hi"),
            Message(2, MessageRole.SYSTEM, "no model selected"),
            Message(3, MessageRole.AGENT, ""),
            Message(4, MessageRole.AGENT, "hello"),
        )
        assertEquals(listOf(1L, 4L), SystemPrompt.selectContext(messages).map { it.id })
    }

    @Test
    fun `selectContext bounds count and chars keeping most recent`() {
        val many = (1..100).map { Message(it.toLong(), MessageRole.USER, "m$it") }
        val byCount = SystemPrompt.selectContext(many, maxMessages = 40)
        assertEquals(40, byCount.size)
        assertEquals(100L, byCount.last().id)

        val big = (1..10).map { Message(it.toLong(), MessageRole.USER, "x".repeat(1000)) }
        val byChars = SystemPrompt.selectContext(big, maxChars = 2500)
        assertEquals(listOf(9L, 10L), byChars.map { it.id }) // 2 x 1000 chars fits 2500, 3 does not
    }
}
