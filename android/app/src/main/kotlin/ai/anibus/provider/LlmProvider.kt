package ai.anibus.provider

import kotlinx.coroutines.flow.Flow

data class ChatOptions(
    val model: ModelIdentity,
    val temperature: Float? = null,
    val maxOutputTokens: Int? = null,
) {
    init {
        require(temperature == null || temperature.isFinite())
        require(maxOutputTokens == null || maxOutputTokens > 0)
    }
}

data class ProviderRequest(
    val requestId: RequestId,
    val conversationId: ConversationId,
    val turnId: TurnId,
    val messages: List<ConversationMessage>,
    val options: ChatOptions,
    val tools: List<ToolDefinition> = emptyList(),
) {
    init { require(messages.isNotEmpty()) }
}

/** Provider-neutral adapter boundary. Adapters own wire protocols and credentials, never Android execution. */
interface LlmProvider {
    val identity: ProviderIdentity
    val capabilities: ProviderCapabilities

    suspend fun complete(request: ProviderRequest): ProviderResponse

    /** Cold stream; collection cancellation must cancel the underlying provider operation. */
    fun stream(request: ProviderRequest): Flow<ProviderStreamEvent>

    suspend fun listModels(): List<ModelInfo>
}

sealed interface ProviderStreamEvent {
    data class Started(val requestId: RequestId) : ProviderStreamEvent
    data class ContentDelta(val requestId: RequestId, val delta: MessageContent) : ProviderStreamEvent
    data class ToolCallDelta(val requestId: RequestId, val toolCallId: ToolCallId, val name: String?, val argumentsFragment: String) : ProviderStreamEvent
    data class ToolCallReady(val requestId: RequestId, val call: ToolCallRequest) : ProviderStreamEvent
    data class UsageReported(val requestId: RequestId, val usage: TokenUsage) : ProviderStreamEvent
    data class Completed(val response: ProviderResponse) : ProviderStreamEvent
}

/** Monotonic request ID source; UUIDs avoid collisions across process restarts. */
fun interface RequestIdGenerator {
    fun next(): RequestId
    companion object {
        val UUID = RequestIdGenerator { RequestId(java.util.UUID.randomUUID().toString()) }
    }
}
