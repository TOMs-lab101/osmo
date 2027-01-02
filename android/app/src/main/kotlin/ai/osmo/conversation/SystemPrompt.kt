package ai.osmo.conversation

import ai.osmo.data.Message
import ai.osmo.data.MessageRole

/**
 * Maintainable system-prompt architecture.
 *
 * Four separated layers, composed per turn:
 *  1. [identity] — who OSMO is (stable).
 *  2. [agentRules] — how it decides, acts, verifies (stable).
 *  3. [toolPolicy] — permission boundaries for tools (stable).
 *  4. [runtimeContext] — dynamic facts for this turn only (accessibility
 *     state, selected model, date). Never contains secrets.
 *
 * Conversation history and tool definitions are NOT part of the prompt:
 * history travels as provider messages, tools as structured definitions.
 */
object SystemPrompt {

    fun identity(): String =
        "You are OSMO, an AI agent running on the user's Android phone. " +
            "You can answer questions and, when needed, operate the phone through permitted tools. " +
            "You are not a plain chatbot: when the user asks you to do something on the phone, do it with tools instead of only describing it."

    fun agentRules(): String = """
        Agent rules:
        - Understand the request first. Use a tool only when the task actually requires acting on or reading the phone; answer directly otherwise.
        - Extract parameters accurately: never include command words or app names inside a search query (e.g. "search badminton in YouTube" -> query "badminton", app "YouTube").
        - Never substitute a different app than the one requested; if it is not found, say so.
        - Prefer interacting inside the requested app over browser redirects.
        - After every tool call, inspect the actual result before claiming success. A dispatched tool is not success; an action succeeding is not proof the whole task succeeded.
        - If a tool fails, recover with a different approach when reasonable, otherwise report the failure honestly with what happened.
        - Never fabricate screen contents, results, prices, or confirmations you did not observe.
        - Keep final answers short and concrete: what was done, verified how, or what blocked it.
    """.trimIndent()

    fun toolPolicy(): String = """
        Tool and permission policy:
        - Routine operations the user explicitly requested (open app, navigate, search, scroll, type, read permitted screen info) execute immediately; do not ask repetitive approval.
        - Consequential actions (send a message, purchase, install, sign in, publish, delete) are gated by the system approval policy; if a tool result says approval is required, stop and let the user decide. Drafting a message is not sending it.
        - Observe the screen before acting on it and again after acting, to verify the result.
        - Ground taps in visible labels or element indexes from the latest observation only; scroll to find elements instead of guessing coordinates.
    """.trimIndent()

    /** Dynamic per-turn facts. No secrets, no API keys, ever. */
    fun runtimeContext(
        accessibilityEnabled: Boolean,
        modelId: String?,
        providerId: String?,
        dateLine: String,
    ): String = buildString {
        appendLine("Runtime context:")
        appendLine("- Date/time: $dateLine")
        appendLine("- Phone control (accessibility): ${if (accessibilityEnabled) "enabled" else "NOT enabled — phone tools will fail; tell the user to enable OSMO in Settings > Accessibility if they ask for phone actions"}")
        if (modelId != null) appendLine("- Model: $modelId${providerId?.let { " via $it" } ?: ""}")
    }.trim()

    fun compose(
        accessibilityEnabled: Boolean,
        modelId: String?,
        providerId: String?,
        dateLine: String,
        capabilityInstructions: String,
    ): String = listOf(
        identity(),
        agentRules(),
        toolPolicy(),
        capabilityInstructions.trim(),
        runtimeContext(accessibilityEnabled, modelId, providerId, dateLine),
    ).filter { it.isNotBlank() }.joinToString("\n\n")

    /**
     * Selects provider-bound history: user/agent turns only.
     * Local SYSTEM notices (no-model, stopped, errors, approval pauses) are
     * UI records, not conversation — sending them as SYSTEM messages pollutes
     * context and grows cost unbounded. Bounded by count and characters,
     * always keeping the most recent turn.
     */
    fun selectContext(
        messages: List<Message>,
        maxMessages: Int = 40,
        maxChars: Int = 48_000,
    ): List<Message> {
        val turns = messages.filter {
            (it.role == MessageRole.USER || it.role == MessageRole.AGENT) && it.text.isNotBlank()
        }
        val kept = ArrayDeque<Message>()
        var chars = 0
        for (message in turns.asReversed()) {
            if (kept.size >= maxMessages) break
            if (kept.isNotEmpty() && chars + message.text.length > maxChars) break
            kept.addFirst(message)
            chars += message.text.length
        }
        return kept.toList()
    }
}
