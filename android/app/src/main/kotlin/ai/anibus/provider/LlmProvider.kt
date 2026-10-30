package ai.anibus.provider

import kotlinx.coroutines.flow.Flow

/**
 * The provider-independent contract the conversation engine talks to.
 * Implementations are the per-provider adapters (P1b/P1c); NOTHING in this
 * file is provider-specific.
 *
 * Contract rules:
 *  - Credentials are fetched from a [CredentialStore] by the adapter itself.
 *    If credentials are absent, every call throws [ProviderException.NotConfigured]
 *    — an adapter must NEVER pretend a request went out.
 *  - Streaming capability gates [stream]: when [ProviderCapabilities.supportsStreaming]
 *    is false the implementation must throw [ProviderException.Unsupported],
 *    not silently degrade to a fake stream.
 *  - Every method may throw any [ProviderException] subtype; the conversation
 *    layer converts those into honest user-visible messages.
 */
interface LlmProvider {

    /** Stable provider identifier, e.g. "openai", "anthropic", "gemini". */
    val id: String

    /** Static capability facts; adapters may only be MORE modest, never more capable. */
    val capabilities: ProviderCapabilities

    /**
     * One-shot completion for the given conversation. The full result
     * (content + provider-reported usage when the provider reports it) is
     * returned after the provider answers.
     */
    suspend fun complete(
        messages: List<ChatMessage>,
        options: ChatOptions = ChatOptions(),
    ): ChatResult

    /**
     * Incremental completion, only when [ProviderCapabilities.supportsStreaming]
     * is true. Events arrive in order: zero or more [StreamEvent.ContentDelta],
     * optionally [StreamEvent.UsageReported], always exactly one
     * [StreamEvent.Completed] at the end unless an exception is thrown.
     */
    fun stream(
        messages: List<ChatMessage>,
        options: ChatOptions = ChatOptions(),
    ): Flow<StreamEvent>

    /**
     * Query the provider for the models it offers, only when
     * [ProviderCapabilities.supportsModelDiscovery] is true. Adapters must
     * throw [ProviderException.Unsupported] otherwise — a hardcoded list that
     * the provider did not confirm is never returned from here.
     */
    suspend fun listModels(): List<ModelInfo>
}

/**
 * Per-request options. Absent values are simply omitted from the request
 * body; adapters must not invent defaults the provider did not ask for.
 */
data class ChatOptions(
    /** Model identifier as the provider names it, or "auto" for provider default. */
    val model: String = DEFAULT_MODEL,
    val temperature: Float? = null,
    val maxOutputTokens: Int? = null,
) {
    companion object {
        const val DEFAULT_MODEL = "auto"
    }
}

/**
 * Streaming contract. Content deltas are raw text fragments in order;
 * usage (when reported) applies to the whole request.
 */
sealed class StreamEvent {
    /** Incremental assistant text. */
    class ContentDelta(val text: String) : StreamEvent()

    /** Provider-reported token usage for this request (usually last). */
    class UsageReported(val usage: Usage) : StreamEvent()

    /** Terminal event; no [ContentDelta] may follow it. */
    object Completed : StreamEvent()
}
