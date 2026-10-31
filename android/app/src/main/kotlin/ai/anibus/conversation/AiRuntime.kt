package ai.anibus.conversation

import ai.anibus.control.P0GuardedToolExecutionGateway
import ai.anibus.provider.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow

/** One adapter per provider identity; authentication remains adapter-owned. */
class ProviderRegistry(providers: Collection<LlmProvider>) {
    private data class Key(val providerId: ProviderId, val accountId: AccountId?)
    private val byIdentity: Map<Key, LlmProvider>
    init {
        val keys = providers.map { Key(it.identity.id, it.identity.accountId) }
        require(keys.distinct().size == providers.size) { "Provider account identities must be unique" }
        byIdentity = providers.associateBy { Key(it.identity.id, it.identity.accountId) }
    }
    fun find(identity: ModelIdentity): LlmProvider? = byIdentity[Key(identity.providerId, identity.accountId)]
    fun find(identity: ProviderIdentity): LlmProvider? = byIdentity[Key(identity.id, identity.accountId)]
    /** Convenience only when a provider has exactly one connected account. */
    fun find(id: ProviderId): LlmProvider? = byIdentity.values.singleOrNull { it.identity.id == id }
    fun all(): List<LlmProvider> = byIdentity.values.toList()
}

/** Queries only live adapter model discovery; it never invents a model list. */
class ModelCatalog(private val providers: ProviderRegistry) {
    suspend fun list(identity: ProviderIdentity): List<ModelInfo> {
        val provider = providers.find(identity) ?: throw ProviderException.NotConfigured
        if (!provider.capabilities.supportsModelDiscovery) {
            throw ProviderException.Unsupported("${provider.identity.displayName} does not support model discovery.", identity.id)
        }
        val models = provider.listModels()
        if (models.any { it.identity.providerId != identity.id || it.identity.accountId != identity.accountId } || models.map { it.identity.modelId }.distinct().size != models.size) {
            throw ProviderException.BadResponse("Provider returned an invalid or duplicate model catalog.", providerId = identity.id)
        }
        return models
    }

    suspend fun list(providerId: ProviderId): List<ModelInfo> {
        val matching = providers.all().filter { it.identity.id == providerId }
        if (matching.isEmpty()) throw ProviderException.NotConfigured
        if (matching.size > 1) throw ProviderException.InvalidRequest(400, "Choose a specific connected account before listing models.", providerId)
        return list(matching.single().identity)
    }
}

data class TurnRequest(
    val conversationId: ConversationId,
    val turnId: TurnId,
    val model: ModelIdentity,
    val messages: List<ConversationMessage>,
    val options: ChatOptions,
    val tools: ToolRegistry = ToolRegistry(emptyList()),
    val preferStreaming: Boolean = true,
    val maxModelRounds: Int = 8,
    val maxToolCalls: Int = 16,
) {
    init {
        require(messages.isNotEmpty())
        require(messages.all { it.conversationId == conversationId })
        require(options.model == model)
        require(maxModelRounds > 0 && maxToolCalls >= 0)
    }
}

enum class TurnTerminalStatus { COMPLETED, AWAITING_APPROVAL, FAILED, CANCELLED, LIMIT_REACHED }

data class TurnTerminal(
    val status: TurnTerminalStatus,
    val error: ProviderError? = null,
    val pendingApproval: ToolCallRequest? = null,
)

sealed interface RuntimeEvent {
    data class TurnStarted(val conversationId: ConversationId, val turnId: TurnId) : RuntimeEvent
    data class ModelUpdate(val event: ProviderStreamEvent) : RuntimeEvent
    data class AssistantMessage(val response: ProviderResponse) : RuntimeEvent
    data class ToolStarted(val call: ToolCallRequest) : RuntimeEvent
    data class ToolFinished(val result: ToolCallResult) : RuntimeEvent
    data class Terminal(val result: TurnTerminal) : RuntimeEvent
}

/**
 * Provider-neutral model/tool loop. Android side effects are possible only through the injected gateway.
 * Any phone-control gateway must re-enter ControlCoordinator/ActionPolicy and honor approval results.
 */
class ConversationRuntime(
    private val providers: ProviderRegistry,
    private val toolGateway: ToolExecutionGateway,
    private val requestIds: RequestIdGenerator = RequestIdGenerator.UUID,
) {
    fun runTurn(
        request: TurnRequest,
        terminalObserver: (TurnTerminal) -> Unit = {},
    ): Flow<RuntimeEvent> = flow {
        emit(RuntimeEvent.TurnStarted(request.conversationId, request.turnId))
        var terminal: TurnTerminal
        try {
            terminal = executeTurn(request) { emit(it) }
        } catch (cancelled: CancellationException) {
            // A cancelled Flow cannot deliver another item to its cancelled collector. This
            // non-suspending observer lets the owner record the explicit terminal state.
            terminalObserver(TurnTerminal(TurnTerminalStatus.CANCELLED))
            throw cancelled
        } catch (failure: ProviderException) {
            terminal = TurnTerminal(
                TurnTerminalStatus.FAILED,
                failure.error.copy(providerId = failure.error.providerId ?: request.model.providerId),
            )
        } catch (failure: Exception) {
            terminal = TurnTerminal(
                TurnTerminalStatus.FAILED,
                ProviderError(ProviderErrorCode.UNKNOWN, failure.message ?: "The AI turn failed.", request.model.providerId),
            )
        }
        terminalObserver(terminal)
        emit(RuntimeEvent.Terminal(terminal))
    }

    private suspend fun executeTurn(request: TurnRequest, emitEvent: suspend (RuntimeEvent) -> Unit): TurnTerminal {
        val provider = providers.find(request.model)
            ?: return TurnTerminal(TurnTerminalStatus.FAILED, ProviderError(ProviderErrorCode.NOT_CONFIGURED, "No provider is connected for this model.", request.model.providerId))
        if (request.tools.all().isNotEmpty() && !provider.capabilities.supportsToolCalling) {
            return TurnTerminal(TurnTerminalStatus.FAILED, ProviderError(ProviderErrorCode.UNSUPPORTED, "This provider does not support tool calling.", provider.identity.id))
        }
        val history = request.messages.toMutableList()
        var callCount = 0
        val seenRequestIds = mutableSetOf<RequestId>()
        val seenToolCallIds = mutableSetOf<ToolCallId>()

        for (round in 1..request.maxModelRounds) {
            val requestId = requestIds.next()
            if (!seenRequestIds.add(requestId)) {
                throw ProviderException.ToolProtocol("Runtime generated a duplicate request id.", provider.identity.id)
            }
            val providerRequest = ProviderRequest(
                requestId = requestId,
                conversationId = request.conversationId,
                turnId = request.turnId,
                messages = history.toList(),
                options = request.options,
                tools = request.tools.all(),
            )
            val response = if (request.preferStreaming && provider.capabilities.supportsStreaming) {
                collectResponse(provider, providerRequest, emitEvent)
            } else {
                provider.complete(providerRequest)
            }
            validateResponse(response, providerRequest)
            emitEvent(RuntimeEvent.AssistantMessage(response))
            history += response.message
            if (response.message.toolCalls.isEmpty()) return TurnTerminal(TurnTerminalStatus.COMPLETED)
            if (!provider.capabilities.supportsToolCalling) {
                throw ProviderException.ToolProtocol("Provider returned tool calls without declaring tool support.", provider.identity.id)
            }
            if (round == request.maxModelRounds || callCount + response.message.toolCalls.size > request.maxToolCalls) {
                return TurnTerminal(TurnTerminalStatus.LIMIT_REACHED, ProviderError(ProviderErrorCode.TOOL_PROTOCOL, "The AI turn reached its tool-call limit.", provider.identity.id))
            }
            if (response.message.toolCalls.map { it.id }.distinct().size != response.message.toolCalls.size) {
                throw ProviderException.ToolProtocol("Provider returned duplicate tool-call ids.", provider.identity.id)
            }
            for (call in response.message.toolCalls) {
                if (!seenToolCallIds.add(call.id)) {
                    throw ProviderException.ToolProtocol("Provider replayed a tool-call id within the same turn.", provider.identity.id)
                }
                callCount++
                val definition = request.tools.find(call.name)
                if (definition == null) {
                    val result = ToolCallResult(call.id, ToolExecutionStatus.UNKNOWN_TOOL, error = ProviderError(ProviderErrorCode.TOOL_PROTOCOL, "Unknown tool '${call.name}'.", provider.identity.id))
                    emitEvent(RuntimeEvent.ToolFinished(result))
                    history += toolMessage(request, result)
                    continue
                }
                val validationErrors = request.tools.validate(call)
                if (validationErrors.isNotEmpty()) {
                    val result = ToolCallResult(call.id, ToolExecutionStatus.INVALID_ARGUMENTS, error = ProviderError(ProviderErrorCode.TOOL_PROTOCOL, validationErrors.joinToString("; "), provider.identity.id))
                    emitEvent(RuntimeEvent.ToolFinished(result))
                    history += toolMessage(request, result)
                    continue
                }
                if (definition.safety == ToolSafety.PROTECTED_ACTION && toolGateway !is P0GuardedToolExecutionGateway) {
                    val result = ToolCallResult(
                        call.id,
                        ToolExecutionStatus.DENIED,
                        error = ProviderError(
                            ProviderErrorCode.UNSUPPORTED,
                            "Protected tools require an execution gateway wired to the P0 phone-control policy and approval system.",
                            provider.identity.id,
                        ),
                    )
                    emitEvent(RuntimeEvent.ToolFinished(result))
                    history += toolMessage(request, result)
                    continue
                }
                emitEvent(RuntimeEvent.ToolStarted(call))
                val result = try {
                    toolGateway.execute(call, definition).also {
                        require(it.callId == call.id) { "Tool gateway returned a result for a different call" }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    ToolCallResult(call.id, ToolExecutionStatus.FAILED, error = ProviderError(ProviderErrorCode.UNKNOWN, failure.message ?: "Tool execution failed."))
                }
                emitEvent(RuntimeEvent.ToolFinished(result))
                if (result.status == ToolExecutionStatus.REQUIRES_APPROVAL) {
                    return TurnTerminal(TurnTerminalStatus.AWAITING_APPROVAL, pendingApproval = call)
                }
                history += toolMessage(request, result)
            }
        }
        return TurnTerminal(TurnTerminalStatus.LIMIT_REACHED)
    }

    private suspend fun collectResponse(
        provider: LlmProvider,
        request: ProviderRequest,
        emitEvent: suspend (RuntimeEvent) -> Unit,
    ): ProviderResponse {
        var completed: ProviderResponse? = null
        provider.stream(request).collect { event ->
            if (completed != null) {
                throw ProviderException.BadResponse("Provider emitted data after its completion event.", providerId = provider.identity.id)
            }
            val eventRequestId = when (event) {
                is ProviderStreamEvent.Started -> event.requestId
                is ProviderStreamEvent.ContentDelta -> event.requestId
                is ProviderStreamEvent.ToolCallDelta -> event.requestId
                is ProviderStreamEvent.ToolCallReady -> event.requestId
                is ProviderStreamEvent.UsageReported -> event.requestId
                is ProviderStreamEvent.Completed -> event.response.requestId
            }
            if (eventRequestId != request.requestId) {
                throw ProviderException.BadResponse("Provider stream event did not match its request id.", providerId = provider.identity.id)
            }
            if (event is ProviderStreamEvent.Completed) {
                if (completed != null) throw ProviderException.BadResponse("Provider emitted multiple completion events.", providerId = provider.identity.id)
                completed = event.response
            }
            emitEvent(RuntimeEvent.ModelUpdate(event))
        }
        return completed ?: throw ProviderException.BadResponse("Provider stream ended without a completion event.", providerId = provider.identity.id)
    }

    private fun validateResponse(response: ProviderResponse, request: ProviderRequest) {
        if (response.requestId != request.requestId || response.message.conversationId != request.conversationId || response.message.turnId != request.turnId || response.message.role != MessageRole.ASSISTANT) {
            throw ProviderException.BadResponse("Provider response did not match its request context.", providerId = request.options.model.providerId)
        }
        if (response.message.toolCalls.isNotEmpty() && response.finishReason != FinishReason.TOOL_CALLS && response.finishReason != FinishReason.UNKNOWN) {
            throw ProviderException.ToolProtocol("Response included tool calls with an incompatible finish reason.", request.options.model.providerId)
        }
    }

    private fun toolMessage(request: TurnRequest, result: ToolCallResult) = ConversationMessage(
        id = MessageId("tool-${request.turnId.value}-${result.callId.value}"), conversationId = request.conversationId,
        turnId = request.turnId, role = MessageRole.TOOL,
        content = result.content.ifEmpty { listOf(MessageContent.Text(result.error?.message ?: result.status.name.lowercase())) },
        toolResult = result, createdAtEpochMillis = System.currentTimeMillis(),
    )
}
