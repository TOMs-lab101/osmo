package ai.anibus.provider

/**
 * Core provider-domain types. Pure Kotlin, no Android dependencies, so the
 * provider layer stays unit-testable on the JVM.
 *
 * The engine talks ONLY through [LlmProvider]; nothing in the conversation
 * layer may know which provider is behind the interface or how it authenticates.
 */

// ------------------------------------------------------------------ messages

/** role is one of "system", "user", "assistant" (locked to the wire vocab). */
data class ChatMessage(
    val role: Role,
    val content: String,
) {
    enum class Role(val wire: String) { SYSTEM("system"), USER("user"), ASSISTANT("assistant") }
}

// ------------------------------------------------------------------- models

/** A model a provider advertises; null fields mean "not reported by provider". */
data class ModelInfo(
    val id: String,
    val contextTokens: Long? = null,
    val supportsTools: Boolean? = null,
)

/** Static per-provider capability facts, honestly reported, never inferred. */
data class ProviderCapabilities(
    val supportsStreaming: Boolean,
    val supportsModelDiscovery: Boolean,
    val supportsToolCalling: Boolean,
    val supportsUsageReporting: Boolean,
    /** Only true when the provider genuinely offers an interactive OAuth/device flow. */
    val supportsDeviceLogin: Boolean,
)

// -------------------------------------------------------------------- usage

data class Usage(
    val inputTokens: Long,
    val outputTokens: Long,
) {
    val totalTokens: Long get() = inputTokens + outputTokens
}

// ------------------------------------------------------------------ results

data class ChatResult(
    val content: String,
    val usage: Usage? = null,
) {
    companion object {
        val NO_USAGE = ChatResult(content = "")
    }
}

// ------------------------------------------------------------------- errors

/**
* Typed provider errors. The conversation layer maps these into honest chat
* replies; it never invents a benefit-of-the-doubt success.
*/
sealed class ProviderException(message: String, cause: Throwable? = null) :
    Exception(message, cause) {

    /** Credentials are missing, wrong, or the provider rejected them. */
    class Auth(message: String, cause: Throwable? = null) : ProviderException(message, cause)

    /** The request itself was malformed/unsupported (HTTP 400/422 from provider). */
    class InvalidRequest(val statusCode: Int, message: String) : ProviderException(message)

    /** HTTP 429, with the provider-declared retry hint in seconds when given. */
    class RateLimited(val retryAfterSeconds: Long?, message: String) : ProviderException(message)

    /** Other 4xx rejected here, or a 5xx server error from the provider. */
    class Api(val statusCode: Int, message: String) : ProviderException(message)

    /** No connection could be established / read / timed out. */
    class Network(message: String, cause: Throwable) : ProviderException(message, cause)

    /** The provider returned an unparseable response. */
    class BadResponse(message: String, cause: Throwable? = null) : ProviderException(message, cause)

    /** A capability this provider genuinely does not have was requested. */
    class Unsupported(message: String) : ProviderException(message)

    /** The provider is real but has not been configured with credentials yet. */
    object NotConfigured : ProviderException("Provider has no credentials configured.")
}
