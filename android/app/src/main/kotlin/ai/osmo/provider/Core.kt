package ai.osmo.provider

import java.math.BigDecimal

/** Stable, provider-neutral identifiers. Wire identifiers remain provider-owned strings. */
@JvmInline
value class ProviderId(val value: String) {
    init { require(value.isNotBlank()) { "Provider id must not be blank" } }
}

@JvmInline
value class AccountId(val value: String) {
    init { require(value.isNotBlank()) { "Account id must not be blank" } }
}

data class ProviderIdentity(val id: ProviderId, val displayName: String, val accountId: AccountId? = null) {
    init { require(displayName.isNotBlank()) { "Provider display name must not be blank" } }
}

@JvmInline
value class ModelId(val value: String) {
    init { require(value.isNotBlank()) { "Model id must not be blank" } }
}

data class ModelIdentity(val providerId: ProviderId, val modelId: ModelId, val accountId: AccountId? = null)

@JvmInline
value class ConversationId(val value: String) {
    init { require(value.isNotBlank()) { "Conversation id must not be blank" } }
}

@JvmInline
value class TurnId(val value: String) {
    init { require(value.isNotBlank()) { "Turn id must not be blank" } }
}

@JvmInline
value class RequestId(val value: String) {
    init { require(value.isNotBlank()) { "Request id must not be blank" } }
}

@JvmInline
value class MessageId(val value: String) {
    init { require(value.isNotBlank()) { "Message id must not be blank" } }
}

@JvmInline
value class ToolCallId(val value: String) {
    init { require(value.isNotBlank()) { "Tool call id must not be blank" } }
}

/** JSON value tree used for tool arguments/results without coupling core to a JSON library. */
sealed interface JsonValue {
    data class ObjectValue(val fields: Map<String, JsonValue>) : JsonValue
    data class ArrayValue(val values: List<JsonValue>) : JsonValue
    data class StringValue(val value: String) : JsonValue
    data class NumberValue(val value: BigDecimal) : JsonValue
    data class BooleanValue(val value: Boolean) : JsonValue
    data object NullValue : JsonValue
}

sealed interface MessageContent {
    data class Text(val text: String) : MessageContent
    /** Provider-neutral structured data (e.g. a JSON response block). */
    data class Json(val value: JsonValue) : MessageContent
    /** Base64 image (screenshot/photo) for vision-capable models. */
    data class Image(val base64Data: String, val mimeType: String = "image/jpeg") : MessageContent
}

enum class MessageRole { SYSTEM, USER, ASSISTANT, TOOL }

data class ToolCallRequest(
    val id: ToolCallId,
    val name: String,
    val arguments: JsonValue.ObjectValue,
) {
    init { require(name.isNotBlank()) { "Tool name must not be blank" } }
}

enum class ToolExecutionStatus {
    SUCCEEDED,
    FAILED,
    REQUIRES_APPROVAL,
    DENIED,
    INVALID_ARGUMENTS,
    UNKNOWN_TOOL,
    CANCELLED,
}

data class ToolCallResult(
    val callId: ToolCallId,
    val status: ToolExecutionStatus,
    val content: List<MessageContent> = emptyList(),
    val error: ProviderError? = null,
)

data class ConversationMessage(
    val id: MessageId,
    val conversationId: ConversationId,
    val turnId: TurnId,
    val role: MessageRole,
    val content: List<MessageContent>,
    val toolCalls: List<ToolCallRequest> = emptyList(),
    val toolResult: ToolCallResult? = null,
    val createdAtEpochMillis: Long,
) {
    init {
        require(content.isNotEmpty() || toolCalls.isNotEmpty() || toolResult != null) {
            "A conversation message must contain content or a tool interaction"
        }
        require((role == MessageRole.TOOL) == (toolResult != null)) {
            "Tool result messages must use TOOL role, and only TOOL messages may carry a result"
        }
        require(role == MessageRole.ASSISTANT || toolCalls.isEmpty()) {
            "Only assistant messages may request tools"
        }
    }
}

data class TokenUsage(
    val inputTokens: Long? = null,
    val outputTokens: Long? = null,
    val cachedInputTokens: Long? = null,
) {
    init {
        require(inputTokens == null || inputTokens >= 0)
        require(outputTokens == null || outputTokens >= 0)
        require(cachedInputTokens == null || cachedInputTokens >= 0)
        require(inputTokens == null || cachedInputTokens == null || cachedInputTokens <= inputTokens)
    }
    val totalTokens: Long? get() = if (inputTokens != null && outputTokens != null) inputTokens + outputTokens else null
}

enum class FinishReason { STOP, TOOL_CALLS, LENGTH, CONTENT_FILTER, CANCELLED, ERROR, UNKNOWN }

data class ProviderCapabilities(
    val supportsStreaming: Boolean = false,
    val supportsModelDiscovery: Boolean = false,
    val supportsToolCalling: Boolean = false,
    val supportsUsageReporting: Boolean = false,
    val supportsDeviceLogin: Boolean = false,
    val supportsStructuredOutput: Boolean = false,
)

data class ModelInfo(
    val identity: ModelIdentity,
    val contextTokens: Long? = null,
    val supportsTools: Boolean? = null,
    val supportsStreaming: Boolean? = null,
    val supportsVision: Boolean? = null,
) {
    init {
        require(contextTokens == null || contextTokens > 0)
    }
}

enum class ProviderErrorCode {
    NOT_CONFIGURED, AUTHENTICATION, INVALID_REQUEST, RATE_LIMITED, NETWORK,
    TIMEOUT, SERVER, BAD_RESPONSE, UNSUPPORTED, TOOL_PROTOCOL, UNKNOWN
}

data class ProviderError(
    val code: ProviderErrorCode,
    val message: String,
    val providerId: ProviderId? = null,
    val requestId: RequestId? = null,
    val httpStatus: Int? = null,
    val retryAfterMillis: Long? = null,
    val retryable: Boolean = false,
) {
    init { require(message.isNotBlank()); require(retryAfterMillis == null || retryAfterMillis >= 0) }
}

/** Errors are normalized at adapter boundaries; raw provider payloads must not contain secrets. */
sealed class ProviderException(
    var error: ProviderError,
    cause: Throwable? = null,
) : Exception(error.message, cause) {
    /**
     * Enriches this exception's error in place with adapter context — provider id
     * and runtime request id — without overwriting values already present, so the
     * SAME sealed subtype can be rethrown after enrichment. [NotConfigured] skips
     * enrichment: it is a configuration error surfaced exactly as thrown.
     */
    fun enrich(providerId: ProviderId? = null, requestId: RequestId? = null) {
        if (this === NotConfigured) return
        error = error.copy(
            providerId = error.providerId ?: providerId,
            requestId = error.requestId ?: requestId,
        )
    }
    class Auth(message: String, providerId: ProviderId? = null, cause: Throwable? = null) : ProviderException(
        ProviderError(ProviderErrorCode.AUTHENTICATION, message, providerId), cause,
    )
    class InvalidRequest(val statusCode: Int, message: String, providerId: ProviderId? = null) : ProviderException(
        ProviderError(ProviderErrorCode.INVALID_REQUEST, message, providerId, httpStatus = statusCode),
    )
    class RateLimited(val retryAfterSeconds: Long?, message: String, providerId: ProviderId? = null) : ProviderException(
        ProviderError(ProviderErrorCode.RATE_LIMITED, message, providerId, retryAfterMillis = retryAfterSeconds?.times(1000), retryable = true),
    )
    class Api(val statusCode: Int, message: String, providerId: ProviderId? = null) : ProviderException(
        ProviderError(if (statusCode >= 500) ProviderErrorCode.SERVER else ProviderErrorCode.UNKNOWN, message, providerId, httpStatus = statusCode, retryable = statusCode >= 500),
    )
    class Network(message: String, cause: Throwable? = null, providerId: ProviderId? = null) : ProviderException(
        ProviderError(ProviderErrorCode.NETWORK, message, providerId, retryable = true), cause,
    )
    class Timeout(message: String, cause: Throwable? = null, providerId: ProviderId? = null) : ProviderException(
        ProviderError(ProviderErrorCode.TIMEOUT, message, providerId, retryable = true), cause,
    )
    class BadResponse(message: String, cause: Throwable? = null, providerId: ProviderId? = null) : ProviderException(
        ProviderError(ProviderErrorCode.BAD_RESPONSE, message, providerId), cause,
    )
    class Unsupported(message: String, providerId: ProviderId? = null) : ProviderException(
        ProviderError(ProviderErrorCode.UNSUPPORTED, message, providerId),
    )
    class ToolProtocol(message: String, providerId: ProviderId? = null) : ProviderException(
        ProviderError(ProviderErrorCode.TOOL_PROTOCOL, message, providerId),
    )
    object NotConfigured : ProviderException(ProviderError(ProviderErrorCode.NOT_CONFIGURED, "Provider has no credentials configured."))
}

/** Result from one model response, before runtime tool dispatch. */
data class ProviderResponse(
    val requestId: RequestId,
    val message: ConversationMessage,
    val usage: TokenUsage? = null,
    val finishReason: FinishReason = FinishReason.UNKNOWN,
)



