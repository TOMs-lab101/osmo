package ai.anibus.conversation

import ai.anibus.data.MessageRole
import ai.anibus.provider.ConversationId
import ai.anibus.provider.FinishReason
import ai.anibus.provider.JsonSchema
import ai.anibus.provider.JsonType
import ai.anibus.provider.JsonValue
import ai.anibus.provider.MessageContent
import ai.anibus.provider.MessageId
import ai.anibus.provider.MessageRole as ProviderMessageRole
import ai.anibus.provider.ModelId
import ai.anibus.provider.ModelIdentity
import ai.anibus.provider.ModelInfo
import ai.anibus.provider.ProviderCapabilities
import ai.anibus.provider.ProviderException
import ai.anibus.provider.ProviderId
import ai.anibus.provider.ProviderIdentity
import ai.anibus.provider.ProviderRequest
import ai.anibus.provider.ProviderResponse
import ai.anibus.provider.ProviderStreamEvent
import ai.anibus.provider.ConversationMessage
import ai.anibus.provider.ToolCallId
import ai.anibus.provider.ToolCallRequest
import ai.anibus.provider.ToolDefinition
import ai.anibus.provider.ToolExecutionStatus
import ai.anibus.provider.ToolRegistry
import ai.anibus.provider.ToolSafety
import ai.anibus.provider.TurnId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/**
 * Phase 4: the Android conversation path must reach real providers through
 * ConversationRuntime, and it must fail closed. These tests pin the honest
 * states: no model, no provider, streaming, cancellation, provider errors,
 * stale turns, tool denial, and the P0 approval boundary.
 */
class ConversationViewModelTest {

    private val model = ModelIdentity(ProviderId("fake"), ModelId("model-1"))

    private inner class FakeProvider(
        private val responder: (ProviderRequest, Int) -> ProviderResponse,
        override val capabilities: ProviderCapabilities,
        private val streamBody: ((ProviderRequest, ProviderResponse) -> Flow<ProviderStreamEvent>)? = null,
        override val identity: ProviderIdentity = ProviderIdentity(ProviderId("fake"), "Fake"),
    ) : ai.anibus.provider.LlmProvider {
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
            ProviderMessageRole.ASSISTANT, if (text.isEmpty()) emptyList() else listOf(MessageContent.Text(text)),
            toolCalls = tools, createdAtEpochMillis = 2,
        ),
        finishReason = if (tools.isEmpty()) FinishReason.STOP else FinishReason.TOOL_CALLS,
    )

    private fun buildVm(
        provider: ai.anibus.provider.LlmProvider?,
        dispatcher: CoroutineDispatcher,
        tools: ToolRegistry = ToolRegistry(emptyList()),
    ): ConversationViewModel {
        val registry = if (provider == null) ProviderRegistry(emptyList()) else ProviderRegistry(listOf(provider))
        return ConversationViewModel(registry, tools, ConversationEngine(), dispatcher)
    }

    private fun rolesOf(vm: ConversationViewModel) = vm.uiState.messages.map { it.role }

    @Test
    fun `no model selected records an honest system notice and never calls the provider`() = runTest {
        val provider = FakeProvider({ req, _ -> answer(req, "should never happen") },
            ProviderCapabilities(supportsStreaming = true))
        val vm = buildVm(provider, UnconfinedTestDispatcher(testScheduler))

        vm.onDraftChange("What is a pine tree?")
        vm.sendMessage()

        assertEquals(listOf(MessageRole.USER, MessageRole.SYSTEM), rolesOf(vm))
        assertTrue(vm.uiState.messages[1].text.contains("no AI model is selected"))
        assertTrue(provider.requests.isEmpty())
        assertNull(vm.selectedModel)
        assertTrue(!vm.uiState.isThinking)
        // The user's words were recorded, so the draft is cleared.
        assertEquals("", vm.uiState.draft)
    }

    @Test
    fun `provider missing for selected model fails honestly with NOT_CONFIGURED`() = runTest {
        val vm = buildVm(provider = null, dispatcher = UnconfinedTestDispatcher(testScheduler))
        // A model is "selected" but no provider backs it: the registry is empty.
        vm.selectModel(ModelInfo(ModelIdentity(ProviderId("offline"), ModelId("m-1"))))
        vm.onDraftChange("What is a pine tree?")
        vm.sendMessage()

        assertEquals(listOf(MessageRole.USER, MessageRole.SYSTEM), rolesOf(vm))
        assertTrue(vm.uiState.messages[1].text.contains("[NOT_CONFIGURED]"))
        assertTrue(vm.uiState.messages[0].text.isBlank().not())
        assertNull(vm.uiState.messages.firstOrNull { it.role == MessageRole.AGENT })
        assertTrue(!vm.uiState.isThinking)
    }

    @Test
    fun `successful non streaming turn records the agent reply`() = runTest {
        val provider = FakeProvider(
            { req, _ -> answer(req, "A pine tree is a conifer.") },
            ProviderCapabilities(supportsStreaming = false),
        )
        val vm = buildVm(provider, UnconfinedTestDispatcher(testScheduler))
        vm.selectModel(ModelInfo(model))
        vm.onDraftChange("What is a pine tree?")
        vm.sendMessage()

        assertEquals(listOf(MessageRole.USER, MessageRole.AGENT), rolesOf(vm))
        assertEquals("A pine tree is a conifer.", vm.uiState.messages[1].text)
        assertTrue(!vm.uiState.isThinking)
        assertEquals(1, provider.requests.size)
        assertTrue(provider.requests[0].messages.isNotEmpty()) // request carries the prompt history
    }

    @Test
    fun `streaming turn updates the live draft then finalize preserves the joined text`() = runTest {
        val provider = FakeProvider(
            { req, _ -> answer(req, "Hello world") },
            ProviderCapabilities(supportsStreaming = true),
            streamBody = { req, resp ->
                flow {
                    emit(ProviderStreamEvent.Started(req.requestId))
                    emit(ProviderStreamEvent.ContentDelta(req.requestId, MessageContent.Text("Hello ")))
                    emit(ProviderStreamEvent.ContentDelta(req.requestId, MessageContent.Text("world")))
                    emit(ProviderStreamEvent.Completed(resp))
                }
            },
        )
        val vm = buildVm(provider, UnconfinedTestDispatcher(testScheduler))
        vm.selectModel(ModelInfo(model))
        vm.onDraftChange("Say hello back")
        vm.sendMessage()

        assertEquals(listOf(MessageRole.USER, MessageRole.AGENT), rolesOf(vm))
        assertEquals("Hello world", vm.uiState.messages[1].text)
        assertTrue(!vm.uiState.isThinking)
    }

    @Test
    fun `cancelling an in flight turn keeps its partial output and cannot be overwritten`() = runTest {
        val provider = FakeProvider(
            { req, _ -> answer(req, "Answer B") },
            ProviderCapabilities(supportsStreaming = true),
            streamBody = { req, resp ->
                if (req.turnId == TurnId("ui-turn-1")) {
                    // Turn 1 streams one chunk, then hangs until it is cancelled.
                    flow {
                        emit(ProviderStreamEvent.Started(req.requestId))
                        emit(ProviderStreamEvent.ContentDelta(req.requestId, MessageContent.Text("Hello")))
                        awaitCancellation()
                    }
                } else {
                    flow {
                        emit(ProviderStreamEvent.Started(req.requestId))
                        emit(ProviderStreamEvent.ContentDelta(req.requestId, MessageContent.Text("Answer B")))
                        emit(ProviderStreamEvent.Completed(resp))
                    }
                }
            },
        )
        val vm = buildVm(provider, UnconfinedTestDispatcher(testScheduler))
        vm.selectModel(ModelInfo(model))

        vm.onDraftChange("What is a pine tree?")
        vm.sendMessage()

        assertEquals(listOf(MessageRole.USER, MessageRole.AGENT), rolesOf(vm))
        assertEquals("Hello", vm.uiState.messages[1].text)
        assertTrue(vm.uiState.isThinking)

        // Sending again cancels-and-replaces turn 1; the partial stays visible.
        vm.onDraftChange("Say hello back")
        vm.sendMessage()
        advanceUntilIdle()

        assertEquals(listOf(MessageRole.USER, MessageRole.AGENT, MessageRole.USER, MessageRole.AGENT), rolesOf(vm))
        assertEquals("Hello", vm.uiState.messages[1].text)
        assertEquals("Answer B", vm.uiState.messages[3].text)
        assertTrue(!vm.uiState.isThinking)
    }

    @Test
    fun `provider authentication error surfaces the code and message with no fake reply`() = runTest {
        val provider = FakeProvider(
            { _, _ -> throw ProviderException.Auth("Bad key", ProviderId("fake")) },
            ProviderCapabilities(supportsStreaming = false),
        )
        val vm = buildVm(provider, UnconfinedTestDispatcher(testScheduler))
        vm.selectModel(ModelInfo(model))
        vm.onDraftChange("What is a pine tree?")
        vm.sendMessage()

        assertEquals(listOf(MessageRole.USER, MessageRole.SYSTEM), rolesOf(vm))
        assertEquals("[AUTHENTICATION] Bad key", vm.uiState.messages[1].text)
        assertNull(vm.uiState.messages.firstOrNull { it.role == MessageRole.AGENT })
        assertTrue(!vm.uiState.isThinking)
    }

    @Test
    fun `tool call is denied by the deny all gateway and the model sees the TOOL result`() = runTest {
        val adder = ToolDefinition(
            "add", "Adds two numbers", JsonSchema(
                type = JsonType.OBJECT,
                properties = mapOf("left" to JsonSchema(JsonType.INTEGER), "right" to JsonSchema(JsonType.INTEGER)),
                required = setOf("left", "right"),
            ),
            safety = ToolSafety.SIDE_EFFECT_FREE,
        )
        val call = ToolCallRequest(ToolCallId("c1"), "add", JsonValue.ObjectValue(
            mapOf("left" to JsonValue.NumberValue(BigDecimal(2)), "right" to JsonValue.NumberValue(BigDecimal(3))),
        ))
        val provider = FakeProvider(
            { req, round ->
                if (round == 1) answer(req, "", tools = listOf(call))
                else answer(req, "The sum of 2 and 3 is 5.")
            },
            ProviderCapabilities(supportsStreaming = false, supportsToolCalling = true),
        )
        val vm = buildVm(provider, UnconfinedTestDispatcher(testScheduler), ToolRegistry(listOf(adder)))
        vm.selectModel(ModelInfo(model))
        vm.onDraftChange("What is 2 plus 3?")
        vm.sendMessage()

        assertEquals(listOf(MessageRole.USER, MessageRole.SYSTEM, MessageRole.AGENT), rolesOf(vm))
        assertTrue(vm.uiState.messages[1].text.contains("denied"))
        assertEquals("The sum of 2 and 3 is 5.", vm.uiState.messages[2].text)
        assertEquals(2, provider.requests.size)
        val toolMessage = provider.requests[1].messages.last()
        assertEquals(ProviderMessageRole.TOOL, toolMessage.role)
        assertEquals(ToolExecutionStatus.DENIED, toolMessage.toolResult?.status)
        assertTrue(toolMessage.content.filterIsInstance<MessageContent.Text>()
            .joinToString { it.text }.contains("not enabled"))
        assertTrue(!vm.uiState.isThinking)
    }

    @Test
    fun `protected action short circuit denies without execution and never reaches an approval state`() = runTest {
        val tapper = ToolDefinition(
            "tap", "Taps the screen", JsonSchema(
                type = JsonType.OBJECT,
                properties = mapOf("x" to JsonSchema(JsonType.INTEGER)),
                required = setOf("x"),
            ),
            safety = ToolSafety.PROTECTED_ACTION,
        )
        val call = ToolCallRequest(ToolCallId("c1"), "tap", JsonValue.ObjectValue(
            mapOf("x" to JsonValue.NumberValue(BigDecimal(1))),
        ))
        val provider = FakeProvider(
            { req, round ->
                if (round == 1) answer(req, "", tools = listOf(call))
                else answer(req, "The protected action was blocked, so I stopped.")
            },
            ProviderCapabilities(supportsStreaming = false, supportsToolCalling = true),
        )
        val vm = buildVm(provider, UnconfinedTestDispatcher(testScheduler), ToolRegistry(listOf(tapper)))
        vm.selectModel(ModelInfo(model))
        vm.onDraftChange("Ask the model to tap somewhere")
        vm.sendMessage()

        // P0 boundary: no approval flow, no execution, fail closed with a notice.
        assertEquals(listOf(MessageRole.USER, MessageRole.SYSTEM, MessageRole.AGENT), rolesOf(vm))
        assertTrue(vm.uiState.messages.none { it.text.contains("needs your approval") })
        assertTrue(vm.uiState.messages[1].text.contains("denied"))
        assertEquals("The protected action was blocked, so I stopped.", vm.uiState.messages[2].text)
        assertTrue(provider.requests[1].messages.last().role == ProviderMessageRole.TOOL)
        assertEquals(ToolExecutionStatus.DENIED, provider.requests[1].messages.last().toolResult?.status)
        assertTrue(!vm.uiState.isThinking)
    }
}
