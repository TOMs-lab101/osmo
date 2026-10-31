package ai.anibus.conversation

import ai.anibus.provider.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class AiRuntimeTest {
    private val providerId = ProviderId("fake")
    private val model = ModelIdentity(providerId, ModelId("model-1"))
    private val capabilities = ProviderCapabilities(
        supportsStreaming = true, supportsModelDiscovery = true, supportsToolCalling = true,
    )

    private fun tool(name: String = "add") = ToolDefinition(
        name, "Adds two numbers", JsonSchema(
            type = JsonType.OBJECT,
            properties = mapOf("left" to JsonSchema(JsonType.INTEGER), "right" to JsonSchema(JsonType.INTEGER)),
            required = setOf("left", "right"),
        ),
        safety = ToolSafety.SIDE_EFFECT_FREE,
    )

    private fun request(
        tools: ToolRegistry = ToolRegistry(emptyList()),
        maxModelRounds: Int = 8,
        maxToolCalls: Int = 16,
        preferStreaming: Boolean = true,
    ) = TurnRequest(
        conversationId = ConversationId("conversation-1"), turnId = TurnId("turn-1"), model = model,
        messages = listOf(ConversationMessage(
            MessageId("user-1"), ConversationId("conversation-1"), TurnId("turn-1"),
            MessageRole.USER, listOf(MessageContent.Text("hello")), createdAtEpochMillis = 1,
        )),
        options = ChatOptions(model), tools = tools, maxModelRounds = maxModelRounds,
        maxToolCalls = maxToolCalls, preferStreaming = preferStreaming,
    )

    private inner class FakeProvider(
        private val responder: (ProviderRequest, Int) -> ProviderResponse,
        override val capabilities: ProviderCapabilities,
        private val streamBody: ((ProviderRequest, ProviderResponse) -> Flow<ProviderStreamEvent>)? = null,
        override val identity: ProviderIdentity = ProviderIdentity(ProviderId("fake"), "Fake"),
    ) : LlmProvider {
        val requests = mutableListOf<ProviderRequest>()
        override suspend fun complete(request: ProviderRequest): ProviderResponse {
            requests += request
            return responder(request, requests.size)
        }
        override fun stream(request: ProviderRequest): Flow<ProviderStreamEvent> {
            requests += request
            val response = responder(request, requests.size)
            return streamBody?.invoke(request, response) ?: flow {
                emit(ProviderStreamEvent.Started(request.requestId))
                response.message.content.filterIsInstance<MessageContent.Text>().forEach {
                    emit(ProviderStreamEvent.ContentDelta(request.requestId, it))
                }
                emit(ProviderStreamEvent.Completed(response))
            }
        }
        override suspend fun listModels() = listOf(ModelInfo(ModelIdentity(identity.id, ModelId("model-1"), identity.accountId)))
    }

    private fun answer(req: ProviderRequest, text: String, tools: List<ToolCallRequest> = emptyList()) = ProviderResponse(
        req.requestId,
        ConversationMessage(
            MessageId("assistant-${req.turnId.value}-${req.requestId.value}"), req.conversationId, req.turnId,
            MessageRole.ASSISTANT, if (text.isEmpty()) emptyList() else listOf(MessageContent.Text(text)),
            toolCalls = tools, createdAtEpochMillis = 2,
        ),
        finishReason = if (tools.isEmpty()) FinishReason.STOP else FinishReason.TOOL_CALLS,
    )

    @Test fun `registry rejects duplicate provider identities`() {
        val adapter = FakeProvider({ req, _ -> answer(req, "ok") }, capabilities)
        assertThrows(IllegalArgumentException::class.java) { ProviderRegistry(listOf(adapter, adapter)) }
    }

    @Test fun `catalog checks capability and provider ownership`() = runBlocking {
        val adapter = FakeProvider({ req, _ -> answer(req, "ok") }, capabilities)
        assertEquals(model, ModelCatalog(ProviderRegistry(listOf(adapter))).list(providerId).single().identity)
        val noDiscovery = FakeProvider({ req, _ -> answer(req, "ok") }, capabilities.copy(supportsModelDiscovery = false))
        assertThrows(ProviderException.Unsupported::class.java) {
            runBlocking { ModelCatalog(ProviderRegistry(listOf(noDiscovery))).list(providerId) }
        }
        Unit
    }

    @Test fun `registry distinguishes accounts and catalog requires an explicit account when ambiguous`() = runBlocking {
        val first = FakeProvider({ req, _ -> answer(req, "ok") }, capabilities,
            identity = ProviderIdentity(providerId, "Fake", AccountId("account-a")))
        val second = FakeProvider({ req, _ -> answer(req, "ok") }, capabilities,
            identity = ProviderIdentity(providerId, "Fake", AccountId("account-b")))
        val registry = ProviderRegistry(listOf(first, second))
        assertEquals(2, registry.all().size)
        assertEquals(first, registry.find(ModelIdentity(providerId, ModelId("model-1"), AccountId("account-a"))))
        assertThrows(ProviderException.InvalidRequest::class.java) { runBlocking { ModelCatalog(registry).list(providerId) } }
        Unit
    }

    @Test fun `schema rejects missing extra and wrong typed arguments`() {
        val definition = tool()
        val invalid = ToolCallRequest(ToolCallId("call-1"), "add", JsonValue.ObjectValue(mapOf(
            "left" to JsonValue.StringValue("one"), "extra" to JsonValue.BooleanValue(true),
        )))
        val errors = definition.arguments.validate(invalid.arguments)
        assertTrue(errors.any { "left" in it })
        assertTrue(errors.any { "right is required" in it })
        assertTrue(errors.any { "extra is not allowed" in it })
    }

    @Test fun `runtime streams assistant then executes tool then feeds result to model`() = runBlocking {
        val call = ToolCallRequest(ToolCallId("call-1"), "add", JsonValue.ObjectValue(mapOf(
            "left" to JsonValue.NumberValue(BigDecimal("2")), "right" to JsonValue.NumberValue(BigDecimal("3")),
        )))
        val adapter = FakeProvider({ req, n -> if (n == 1) answer(req, "", listOf(call)) else {
            assertEquals(MessageRole.TOOL, req.messages.last().role)
            assertEquals(ToolExecutionStatus.SUCCEEDED, req.messages.last().toolResult?.status)
            answer(req, "5")
        } }, capabilities)
        val executionLog = mutableListOf<String>()
        val gateway = ToolExecutionGateway { requested, _ ->
            executionLog += requested.id.value
            ToolCallResult(requested.id, ToolExecutionStatus.SUCCEEDED, listOf(MessageContent.Text("5")))
        }
        val events = ConversationRuntime(ProviderRegistry(listOf(adapter)), gateway).runTurn(
            request(ToolRegistry(listOf(tool()))),
        ).toList()

        assertEquals(listOf("call-1"), executionLog)
        assertTrue(events.any { it is RuntimeEvent.ModelUpdate && it.event is ProviderStreamEvent.ContentDelta })
        assertTrue(events.any { it is RuntimeEvent.ToolFinished })
        assertEquals(TurnTerminalStatus.COMPLETED, (events.last() as RuntimeEvent.Terminal).result.status)
        assertEquals(2, adapter.requests.size)
    }

    @Test fun `invalid and unknown calls are not dispatched and are returned as tool results`() = runBlocking {
        val invalidCall = ToolCallRequest(ToolCallId("bad"), "add", JsonValue.ObjectValue(emptyMap()))
        val unknownCall = ToolCallRequest(ToolCallId("unknown"), "delete_everything", JsonValue.ObjectValue(emptyMap()))
        val adapter = FakeProvider({ req, n -> if (n == 1) answer(req, "", listOf(invalidCall, unknownCall)) else {
            assertEquals(ToolExecutionStatus.INVALID_ARGUMENTS, req.messages[2].toolResult?.status)
            assertEquals(ToolExecutionStatus.UNKNOWN_TOOL, req.messages[3].toolResult?.status)
            answer(req, "I could not use those tools.")
        } }, capabilities)
        var dispatches = 0
        val events = ConversationRuntime(ProviderRegistry(listOf(adapter)), ToolExecutionGateway { call, _ ->
            dispatches++
            ToolCallResult(call.id, ToolExecutionStatus.SUCCEEDED)
        }).runTurn(request(ToolRegistry(listOf(tool())))).toList()
        assertEquals(0, dispatches)
        assertEquals(TurnTerminalStatus.COMPLETED, (events.last() as RuntimeEvent.Terminal).result.status)
    }

    @Test fun `approval result stops model loop without execution continuation`() = runBlocking {
        val call = ToolCallRequest(ToolCallId("approval"), "add", JsonValue.ObjectValue(mapOf(
            "left" to JsonValue.NumberValue(BigDecimal("1")), "right" to JsonValue.NumberValue(BigDecimal("2")),
        )))
        val adapter = FakeProvider({ req, _ -> answer(req, "", listOf(call)) }, capabilities)
        val events = ConversationRuntime(ProviderRegistry(listOf(adapter)), ToolExecutionGateway { requested, _ ->
            ToolCallResult(requested.id, ToolExecutionStatus.REQUIRES_APPROVAL)
        }).runTurn(request(ToolRegistry(listOf(tool())))).toList()
        val terminal = (events.last() as RuntimeEvent.Terminal).result
        assertEquals(TurnTerminalStatus.AWAITING_APPROVAL, terminal.status)
        assertEquals(call, terminal.pendingApproval)
        assertEquals(1, adapter.requests.size)
    }

    @Test fun `protected tool cannot use an unguarded gateway`() = runBlocking {
        val call = ToolCallRequest(ToolCallId("protected"), "add", JsonValue.ObjectValue(mapOf(
            "left" to JsonValue.NumberValue(BigDecimal("1")), "right" to JsonValue.NumberValue(BigDecimal("2")),
        )))
        val adapter = FakeProvider({ req, n -> if (n == 1) answer(req, "", listOf(call)) else {
            assertEquals(ToolExecutionStatus.DENIED, req.messages.last().toolResult?.status)
            answer(req, "I could not safely run that action.")
        } }, capabilities)
        var dispatches = 0
        val events = ConversationRuntime(ProviderRegistry(listOf(adapter)), ToolExecutionGateway { requested, _ ->
            dispatches++
            ToolCallResult(requested.id, ToolExecutionStatus.SUCCEEDED)
        }).runTurn(request(ToolRegistry(listOf(tool().copy(safety = ToolSafety.PROTECTED_ACTION))))).toList()
        assertEquals(0, dispatches)
        assertEquals(TurnTerminalStatus.COMPLETED, (events.last() as RuntimeEvent.Terminal).result.status)
    }

    @Test fun `replayed tool call id is rejected before a second execution`() = runBlocking {
        val call = ToolCallRequest(ToolCallId("same-id"), "add", JsonValue.ObjectValue(mapOf(
            "left" to JsonValue.NumberValue(BigDecimal("1")), "right" to JsonValue.NumberValue(BigDecimal("2")),
        )))
        val adapter = FakeProvider({ req, _ -> answer(req, "", listOf(call)) }, capabilities)
        var executions = 0
        val events = ConversationRuntime(ProviderRegistry(listOf(adapter)), ToolExecutionGateway { requested, _ ->
            executions++
            ToolCallResult(requested.id, ToolExecutionStatus.SUCCEEDED)
        }).runTurn(request(ToolRegistry(listOf(tool())))).toList()
        assertEquals(1, executions)
        assertEquals(TurnTerminalStatus.FAILED, (events.last() as RuntimeEvent.Terminal).result.status)
        assertEquals(ProviderErrorCode.TOOL_PROTOCOL, (events.last() as RuntimeEvent.Terminal).result.error?.code)
    }

    @Test fun `provider errors become structured terminal events`() = runBlocking {
        val adapter = FakeProvider({ _, _ -> throw ProviderException.Auth("denied", providerId) }, capabilities)
        val events = ConversationRuntime(ProviderRegistry(listOf(adapter)), ToolExecutionGateway { call, _ ->
            ToolCallResult(call.id, ToolExecutionStatus.SUCCEEDED)
        }).runTurn(request()).toList()
        val terminal = (events.last() as RuntimeEvent.Terminal).result
        assertEquals(TurnTerminalStatus.FAILED, terminal.status)
        assertEquals(ProviderErrorCode.AUTHENTICATION, terminal.error?.code)
    }

    @Test fun `stream without completion is rejected`() = runBlocking {
        val adapter = FakeProvider({ req, _ -> answer(req, "ok") }, capabilities, streamBody = { req, _ ->
            flow { emit(ProviderStreamEvent.Started(req.requestId)) }
        })
        val events = ConversationRuntime(ProviderRegistry(listOf(adapter)), ToolExecutionGateway { call, _ ->
            ToolCallResult(call.id, ToolExecutionStatus.SUCCEEDED)
        }).runTurn(request()).toList()
        assertEquals(ProviderErrorCode.BAD_RESPONSE, (events.last() as RuntimeEvent.Terminal).result.error?.code)
    }

    @Test fun `completion fallback does not use stream for unsupported provider`() = runBlocking {
        val noStream = FakeProvider({ req, _ -> answer(req, "ok") }, capabilities.copy(supportsStreaming = false))
        val events = ConversationRuntime(ProviderRegistry(listOf(noStream)), ToolExecutionGateway { call, _ ->
            ToolCallResult(call.id, ToolExecutionStatus.SUCCEEDED)
        }).runTurn(request(preferStreaming = true)).toList()
        assertEquals(TurnTerminalStatus.COMPLETED, (events.last() as RuntimeEvent.Terminal).result.status)
        assertFalse(events.any { it is RuntimeEvent.ModelUpdate })
    }

    @Test fun `cancellation reaches provider stream and reports cancelled terminal state`() = runBlocking {
        var providerCancelled = false
        var observed: TurnTerminal? = null
        val blocking = FakeProvider({ req, _ -> answer(req, "ok") }, capabilities, streamBody = { req, _ -> flow {
            emit(ProviderStreamEvent.Started(req.requestId))
            try { awaitCancellation() } finally { providerCancelled = true }
        } })
        val job = async {
            ConversationRuntime(ProviderRegistry(listOf(blocking)), ToolExecutionGateway { call, _ ->
                ToolCallResult(call.id, ToolExecutionStatus.SUCCEEDED)
            }).runTurn(request(), terminalObserver = { observed = it }).toList()
        }
        kotlinx.coroutines.yield()
        job.cancelAndJoin()
        assertTrue(providerCancelled)
        assertEquals(TurnTerminalStatus.CANCELLED, observed?.status)
    }
}
