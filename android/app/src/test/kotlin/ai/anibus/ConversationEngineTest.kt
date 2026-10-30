package ai.anibus

import ai.anibus.conversation.ConversationEngine
import ai.anibus.data.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationEngineTest {

    @Test
    fun `empty submission adds nothing`() {
        val engine = ConversationEngine()
        assertEquals(emptyList<ai.anibus.data.Message>(), engine.submitUserMessage("   "))
        assertEquals(0, engine.messages.size)
    }

    @Test
    fun `submission records user words and an honest system notice`() {
        val engine = ConversationEngine(clock = { 1700000000000L })
        val added = engine.submitUserMessage("  awake?  ")

        assertEquals(2, added.size)
        assertEquals(MessageRole.USER, added[0].role)
        assertEquals("awake?", added[0].text)
        assertEquals(1700000000000L, added[0].at)

        assertEquals(MessageRole.SYSTEM, added[1].role)
        assertTrue(
            "notice should admit no provider is connected",
            added[1].text.contains("no AI provider is connected", ignoreCase = true),
        )
        assertTrue(engine.messages.containsAll(added))
    }

    @Test
    fun `turns keep order and unique ids`() {
        val engine = ConversationEngine()
        engine.submitUserMessage("first")
        engine.submitUserMessage("second")

        val ids = engine.messages.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals("first", engine.messages[0].text)
        assertEquals("second", engine.messages[2].text)
    }
}
