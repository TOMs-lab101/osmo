package ai.osmo.conversation

import ai.osmo.control.ControlCoordinator
import ai.osmo.control.ControlToolGateway
import ai.osmo.control.FakeScreenSession
import ai.osmo.control.TestTrees
import ai.osmo.data.MessageRole
import ai.osmo.provider.ConversationId
import ai.osmo.provider.FinishReason
import ai.osmo.provider.JsonSchema
import ai.osmo.provider.JsonType
import ai.osmo.provider.JsonValue
import ai.osmo.provider.MessageContent
import ai.osmo.provider.MessageId
import ai.osmo.provider.MessageRole as ProviderMessageRole
import ai.osmo.provider.ModelId
import ai.osmo.provider.ModelIdentity
import ai.osmo.provider.ModelInfo
import ai.osmo.provider.ProviderCapabilities
import ai.osmo.provider.ProviderException
import ai.osmo.provider.ProviderId
import ai.osmo.provider.ProviderIdentity
import ai.osmo.provider.ProviderRequest
import ai.osmo.provider.ProviderResponse
import ai.osmo.provider.ProviderStreamEvent
import ai.osmo.provider.ConversationMessage
import ai.osmo.provider.ToolCallId
import ai.osmo.provider.ToolCallRequest
import ai.osmo.provider.ToolCallResult
import ai.osmo.provider.ToolDefinition
import ai.osmo.provider.ToolExecutionGateway
import ai.osmo.provider.ToolExecutionStatus
import ai.osmo.provider.ToolRegistry
import ai.osmo.provider.ToolSafety
import ai.osmo.provider.TurnId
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
    ) : ai.osmo.provider.LlmProvider {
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
        provider: ai.osmo.provider.LlmProvider?,
        dispatcher: CoroutineDispatcher,
        tools: ToolRegistry = ToolRegistry(emptyList()),
        toolExecutionGateway: ToolExecutionGateway? = null,
    ): ConversationViewModel {
        val registry = if (provider == null) ProviderRegistry(emptyList()) else ProviderRegistry(listOf(provider))
        return ConversationViewModel(registry, tools, ConversationEngine(), dispatcher, toolExecutionGateway = toolExecutionGateway)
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
    fun `model tool call executes through the gateway and the model sees the tool result then answers`() = runTest {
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
        val gateway = ToolExecutionGateway { executed, _ ->
            ToolCallResult(executed.id, ToolExecutionStatus.SUCCEEDED, listOf(MessageContent.Text("Tool executed.")))
        }
        val vm = buildVm(provider, UnconfinedTestDispatcher(testScheduler), ToolRegistry(listOf(adder)), gateway)
        vm.selectModel(ModelInfo(model))
        vm.onDraftChange("What is 2 plus 3?")
        vm.sendMessage()

        // The dynamically generated capability instructions ride along as the leading system message.
        assertEquals(ProviderMessageRole.SYSTEM, provider.requests[0].messages.first().role)
        assertTrue(provider.requests[0].messages.first().content.filterIsInstance<MessageContent.Text>()
            .joinToString { it.text }.contains("You have exactly the following phone tools"))
        // The model call went to the gateway, got a real tool result, and the loop answered.
        assertEquals(listOf(MessageRole.USER, MessageRole.AGENT), rolesOf(vm))
        assertEquals("The sum of 2 and 3 is 5.", vm.uiState.messages[1].text)
        assertEquals(2, provider.requests.size)
        val toolMessage = provider.requests[1].messages.last()
        assertEquals(ProviderMessageRole.TOOL, toolMessage.role)
        assertEquals(ToolExecutionStatus.SUCCEEDED, toolMessage.toolResult?.status)
        assertTrue(toolMessage.content.filterIsInstance<MessageContent.Text>()
            .joinToString { it.text }.contains("Tool executed"))
        assertTrue(!vm.uiState.isThinking)
    }

    @Test
    fun `model tool call that needs approval pauses the turn honestly`() = runTest {
        val tapper = ToolDefinition(
            "find_and_tap", "Finds a UI element on the current screen by its visible label text and taps it.",
            JsonSchema(
                type = JsonType.OBJECT,
                properties = mapOf("label" to JsonSchema(JsonType.STRING, minLength = 1, maxLength = 200)),
                required = setOf("label"),
            ),
            safety = ToolSafety.PROTECTED_ACTION,
        )
        val call = ToolCallRequest(ToolCallId("c1"), "find_and_tap", JsonValue.ObjectValue(
            mapOf("label" to JsonValue.StringValue("Display")),
        ))
        val provider = FakeProvider(
            { req, round ->
                if (round == 1) answer(req, "", tools = listOf(call))
                else answer(req, "I should never get a final answer.")
            },
            ProviderCapabilities(supportsStreaming = false, supportsToolCalling = true),
        )
        // The real P0 bridge re-enters the approval policy and parks the step.
        val coordinator = ControlCoordinator(
            session = FakeScreenSession().apply {
                foreground = "com.android.settings"
                treeSupplier = { TestTrees.node(children = listOf(TestTrees.row("Display"))) }
            },
            screenHeightProvider = { 2400 },
            sleeper = { },
            settleMs = 0,
            seekAttempts = 0,
            fgAttempts = 2,
        )
        val gateway = ControlToolGateway { coordinator }
        val vm = buildVm(provider, UnconfinedTestDispatcher(testScheduler), ToolRegistry(listOf(tapper)), gateway)
        vm.selectModel(ModelInfo(model))
        vm.onDraftChange("Please tap the Display row in settings")
        vm.sendMessage()

        // The turn ended at the approval boundary: no fake final answer, and the pause is surfaced.
        assertTrue(!vm.uiState.isThinking)
        assertEquals(listOf(MessageRole.USER, MessageRole.SYSTEM), rolesOf(vm))
        assertTrue(vm.uiState.messages[1].text.contains("paused before touching the phone"))
        assertNull(vm.uiState.messages.firstOrNull { it.role == MessageRole.AGENT })
        assertEquals(1, provider.requests.size) // the turn stopped at the approval, before a second model round
    }
}

