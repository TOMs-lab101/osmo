package ai.osmo.conversation

import ai.osmo.data.Message
import ai.osmo.data.MessageRole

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

    /** Message ids are a global PK; switching threads must not reuse ids. */
    fun ensureNextIdAtLeast(min: Long) { if (nextId < min) nextId = min }

    /** Restores persisted history at startup; ids continue after the max. */
    fun restore(history: List<Message>) {
        _messages.clear()
        _messages += history
        nextId = (history.maxOfOrNull { it.id } ?: -1L) + 1L
    }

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

    // ------------------------------------------------------------------
    // Streaming assistant drafts. [turnKey] is the user message id of the
    // AI turn, so one turn owns exactly one live draft.
    // ------------------------------------------------------------------

    /** turnKey -> id of the live AGENT draft message. */
    private val streamingDrafts = mutableMapOf<Long, Long>()

    /** Creates (or re-enters) the empty live AGENT draft for the turn. */
    @Synchronized
    fun startStreamingAgent(turnKey: Long): Message {
        streamingDrafts[turnKey]?.let { existingId ->
            return _messages.first { it.id == existingId }
        }
        val draft = Message(
            id = nextId++,
            role = MessageRole.AGENT,
            text = "",
            at = clock(),
        )
        _messages += draft
        streamingDrafts[turnKey] = draft.id
        return draft
    }

    /** Appends a streamed delta to the live draft. Null when no draft is active. */
    @Synchronized
    fun updateStreamingAgent(turnKey: Long, delta: String): Message? {
        if (delta.isEmpty()) return null
        val draftId = streamingDrafts[turnKey] ?: return null
        return replaceById(draftId) { it.copy(text = it.text + delta) }
    }

    /**
     * Concludes the draft with the authoritative final text. An empty final
     * text keeps the streamed partial; if nothing was streamed either, the
     * empty draft bubble is removed. Null when no draft is active.
     */
    @Synchronized
    fun finalizeStreamingAgent(turnKey: Long, finalText: String?): Message? {
        val draftId = streamingDrafts.remove(turnKey) ?: return null
        val current = _messages.firstOrNull { it.id == draftId }
        val streamed = current?.text ?: ""
        val final = finalText?.trim()?.takeIf { it.isNotEmpty() } ?: streamed.trim()
        if (final.isEmpty()) {
            _messages.removeAll { it.id == draftId }
            return current
        }
        return replaceById(draftId) { it.copy(text = final) }
    }

    /**
     * Idempotently aborts the live draft: partial output is kept, a draft
     * that never received anything is removed. Null when nothing changed.
     */
    @Synchronized
    fun abortStreamingAgent(turnKey: Long): Message? {
        val draftId = streamingDrafts.remove(turnKey) ?: return null
        val current = _messages.firstOrNull { it.id == draftId } ?: return null
        if (current.text.isBlank()) {
            _messages.removeAll { it.id == draftId }
        }
        return current
    }

    private fun replaceById(id: Long, transform: (Message) -> Message): Message? {
        val index = _messages.indexOfFirst { it.id == id }
        if (index < 0) return null
        val updated = transform(_messages[index])
        _messages[index] = updated
        return updated
    }

    companion object {
        const val NO_PROVIDER_NOTICE =
            "Osmo is awake, but no AI provider is connected yet — " +
                "so there is no answer to your message. Your words are on record."
    }
}


