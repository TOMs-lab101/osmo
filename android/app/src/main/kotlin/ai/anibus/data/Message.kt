package ai.anibus.data

/** Who produced a message. Used for styling, never for faking providers. */
enum class MessageRole { AGENT, USER, SYSTEM }

/** A single turn in the conversation history. */
data class Message(
    val id: Long,
    val role: MessageRole,
    val text: String,
    val at: Long = System.currentTimeMillis(),
)
