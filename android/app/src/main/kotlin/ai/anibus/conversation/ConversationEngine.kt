package ai.anibus.conversation

import ai.anibus.data.Message
import ai.anibus.data.MessageRole

/**
 * Pure conversation logic with no Android or Compose dependencies so it can be
 * unit-tested on the JVM. Later this state will be extended by AI provider
 * adapters; for now there is no provider connected, and it says so honestly.
 */
class ConversationEngine(
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val _messages = mutableListOf<Message>()
    val messages: List<Message> get() = _messages.toList()

    private var nextId = 0L

    /**
     * Records a user message and appends an honest system notice explaining
     * that no AI provider is connected yet. Returns the messages that were
     * added, in order.
     */
    fun submitUserMessage(rawText: String): List<Message> {
        val text = rawText.trim()
        if (text.isEmpty()) return emptyList()

        val userMessage = Message(
            id = nextId++,
            role = MessageRole.USER,
            text = text,
            at = clock(),
        )
        val notice = Message(
            id = nextId++,
            role = MessageRole.SYSTEM,
            text = NO_PROVIDER_NOTICE,
            at = clock(),
        )
        _messages += userMessage
        _messages += notice
        return listOf(userMessage, notice)
    }

    /**
     * Records a user message without any automatic reply. Used by the phone
     * control path, where the reply is produced by the coordinator, not by
     * this engine. Returns the added message, or null when [rawText] is blank.
     */
    fun recordUser(rawText: String): Message? = record(MessageRole.USER, rawText)

    /** Records one message of [role]. Returns null when the text is empty. */
    fun record(role: MessageRole, rawText: String): Message? {
        val text = rawText.trim()
        if (text.isEmpty()) return null
        val message = Message(
            id = nextId++,
            role = role,
            text = text,
            at = clock(),
        )
        _messages += message
        return message
    }

    companion object {
        const val NO_PROVIDER_NOTICE =
            "Anibus is awake, but no AI provider is connected yet — " +
                "so there is no answer to your message. Your words are on record."
    }
}
