package ai.anibus.conversation

import ai.anibus.control.AnibusAccessibilityService
import ai.anibus.control.CommandParser
import ai.anibus.control.ControlCoordinator
import ai.anibus.data.MessageRole
import ai.anibus.provider.ChatOptions
import ai.anibus.provider.ConversationId
import ai.anibus.provider.MessageContent
import ai.anibus.provider.MessageId
import ai.anibus.provider.MessageRole as ProviderMessageRole
import ai.anibus.provider.ModelInfo
import ai.anibus.provider.ProviderError
import ai.anibus.provider.ProviderErrorCode
import ai.anibus.provider.ProviderStreamEvent
import ai.anibus.provider.ToolCallRequest
import ai.anibus.provider.ToolCallResult
import ai.anibus.provider.ToolDefinition
import ai.anibus.provider.ToolExecutionGateway
import ai.anibus.provider.ToolExecutionStatus
import ai.anibus.provider.ToolRegistry
import ai.anibus.provider.TurnId
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Immutable snapshot of what the conversation screen should show. */
data class ConversationUiState(
    val draft: String = "",
    val messages: List<ai.anibus.data.Message> = emptyList(),
    /** True while an AI turn is in flight; screens may show an honest "working" indicator. */
    val isThinking: Boolean = false,
)

/**
 * Holds the conversation state for the first screen.
 *
 * Framework-light by design: the state wiring is plain state hoisting so this
 * ViewModel is testable on the JVM. Everything heavier (providers, audio,
 * memory) is injected through the primary constructor.
 *
 * Typed text is routed in three ways:
 *  1. It parses as a phone command AND the accessibility service is bound:
 *     the user's words are recorded, then the coordinator's AGENT messages
 *     are appended in order (the existing phone-control path, unchanged).
 *  2. It parses as a phone command but the service is unbound: the user's
 *     words are recorded, then an honest SYSTEM notice says the phone was
 *     not touched.
 *  3. Otherwise the text starts a real [ConversationRuntime] turn against
 *     the selected model: streamed answer text is rendered into a live
 *     AGENT draft, final answers overwrite it authoritatively, and every
 *     terminal state is reported honestly. Nothing here ever fakes a
 *     provider response: when no model is selected (or the provider is
 *     unavailable) the user sees exactly that.
 *
 * At most one AI turn is in flight: a new submission cancels-and-replaces
 * the previous one. Stale events are discarded via a monotonic turn token,
 * so a cancelled turn can never overwrite a newer one's output.
 */
class ConversationViewModel(
    private val providers: ProviderRegistry = ProviderRegistry(emptyList()),
    private val tools: ToolRegistry = ToolRegistry(emptyList()),
    private val engine: ConversationEngine = ConversationEngine(),
    private val dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : ViewModel() {

    /**
     * Explicit no-arg constructor: Compose's `viewModel()` reflection needs
     * one, and an all-default primary constructor does not generate it.
     */
    constructor() : this(providers = ProviderRegistry(emptyList()))

    private val runtime = ConversationRuntime(providers, DenyAllToolGateway())

    /** Scoped to the injected dispatcher so JVM tests stay off Dispatchers.Main. */
    private val uiScope = CoroutineScope(SupervisorJob() + dispatcher)

    private var uiStateData by mutableStateOf(ConversationUiState())

    /** Public state: the UI contract (read by AnibusApp) must keep this name. */
    val uiState: ConversationUiState get() = uiStateData

    /** Model to talk to. Null until a model is explicitly selected. */
    var selectedModel by mutableStateOf<ModelInfo?>(null)
        private set

    /** Coordinator is cached; it is rebuilt whenever the service rebinds. */
    private var coordinator: ControlCoordinator? = null
    private var coordinatorFor: AnibusAccessibilityService? = null

    /** Monotonic guard token; every launched turn carries its own value. */
    private var turnToken = 0L
    private var activeTurn: TurnContext? = null
    private val conversationId = ConversationId("ui-chat")

    private inner class TurnContext(
        val token: Long,
        val turnKey: Long,
    ) {
        var job: Job? = null
    }

    fun onDraftChange(text: String) {
        uiStateData = uiState.copy(draft = text)
    }

    fun selectModel(info: ModelInfo) {
        selectedModel = info
    }

    fun sendMessage() {
        val raw = uiState.draft
        if (raw.isBlank()) return
        val text = raw.trim()

        val tasks = CommandParser.parse(text)
        if (tasks == null) {
            startAiTurn(text)
            return
        }

        val service = AnibusAccessibilityService.instance
        if (service == null) {
            // Nothing is executed: record the user's words, then the honest
            // notice as a SYSTEM message so the capability gap is visible.
            val added = buildList {
                engine.recordUser(raw)?.let { add(it) }
                engine.record(MessageRole.SYSTEM, accessibilityDisabledMessage())?.let { add(it) }
            }
            uiStateData = uiState.copy(draft = "", messages = uiState.messages + added)
            return
        }

        val activeCoordinator = ensureCoordinator(service)
        val turn = activeCoordinator.handleUserText(text)
        append(turn.agentMessages, userText = raw)
    }

    // ------------------------------------------------------------- AI turn

    /**
     * Runs one real AI turn for a non-command submission. Any in-flight turn
     * is cancelled and replaced first; partial output of the replaced turn
     * is kept visible.
     */
    private fun startAiTurn(rawText: String) {
        replaceActiveTurn()

        val model = selectedModel
        if (model == null) {
            // No model selected: say so honestly instead of faking a reply.
            engine.recordUser(rawText)
            engine.record(
                MessageRole.SYSTEM,
                NO_MODEL_SELECTED_NOTICE,
            )
            syncMessages()
            uiStateData = uiState.copy(draft = "")
            return
        }

        val userMessage = engine.recordUser(rawText) ?: return
        val turnKey = userMessage.id
        syncMessages()
        uiStateData = uiState.copy(draft = "", isThinking = true)

        turnToken += 1
        val turnId = TurnId("ui-turn-$turnToken")
        val turnContext = TurnContext(turnToken, turnKey)

        val request = TurnRequest(
            conversationId = conversationId,
            turnId = turnId,
            model = model.identity,
            messages = buildPromptMessages(turnKey, turnId),
            options = ChatOptions(model.identity),
            tools = tools,
        )

        activeTurn = turnContext
        val turnJob = uiScope.launch {
            try {
                runtime.runTurn(request, terminalObserver = { terminal ->
                    onRuntimeTerminal(turnContext, terminal)
                }).collect { event ->
                    onRuntimeEvent(turnContext, event)
                }
            } finally {
                // Belt-and-braces: if the collector ever stops while a draft
                // is still live (cancellation races), keep partial output.
                engine.abortStreamingAgent(turnContext.turnKey)?.let { syncMessages() }
            }
        }
        turnContext.job = turnJob
    }

    /**
     * Cancels and fully detaches any in-flight turn. Its live draft is
     * aborted synchronously (partial output kept); the cancelled collector
     * may still emit a stale terminal afterwards, which every handler
     * discards via the active-turn identity check.
     */
    private fun replaceActiveTurn() {
        val previous = activeTurn ?: return
        activeTurn = null
        previous.job?.cancel()
        engine.abortStreamingAgent(previous.turnKey)?.let { syncMessages() }
        uiStateData = uiState.copy(isThinking = false)
    }

    /** Builds the provider prompt from the current engine history. */
    private fun buildPromptMessages(turnKey: Long, turnId: TurnId): List<ai.anibus.provider.ConversationMessage> =
        engine.messages
            .filterNot { it.role == MessageRole.AGENT && it.text.isBlank() } // drop the empty live draft
            .map { ui ->
                ai.anibus.provider.ConversationMessage(
                    id = MessageId("ui-${ui.role.name.lowercase()}-${ui.id}"),
                    conversationId = conversationId,
                    turnId = if (ui.id == turnKey) turnId else TurnId("ui-history"),
                    role = when (ui.role) {
                        MessageRole.USER -> ProviderMessageRole.USER
                        MessageRole.AGENT -> ProviderMessageRole.ASSISTANT
                        MessageRole.SYSTEM -> ProviderMessageRole.SYSTEM
                    },
                    content = listOf(MessageContent.Text(ui.text)),
                    createdAtEpochMillis = ui.at,
                )
            }

    private fun onRuntimeEvent(ctx: TurnContext, event: RuntimeEvent) {
        if (activeTurn !== ctx) return // stale turn: never touch newer output
        when (event) {
            is RuntimeEvent.TurnStarted -> engine.startStreamingAgent(ctx.turnKey)
            is RuntimeEvent.ModelUpdate -> {
                val delta = event.event
                if (delta !is ProviderStreamEvent.ContentDelta) return
                val text = delta.delta
                if (text !is MessageContent.Text) return
                engine.updateStreamingAgent(ctx.turnKey, text.text)?.let { syncMessages() }
            }
            is RuntimeEvent.AssistantMessage -> {
                val finalText = event.response.message.content
                    .filterIsInstance<MessageContent.Text>()
                    .joinToString("") { it.text }
                val finalized = engine.finalizeStreamingAgent(ctx.turnKey, finalText)
                if (finalized == null && finalText.isNotBlank()) {
                    // The draft was already concluded earlier in this turn
                    // (a later model round finished the answer): append the
                    // authoritative text so it is not lost from view.
                    engine.record(MessageRole.AGENT, finalText)?.let { syncMessages() }
                } else if (finalized != null) {
                    syncMessages()
                }
            }
            is RuntimeEvent.ToolStarted -> Unit
            is RuntimeEvent.ToolFinished -> {
                if (event.result.status == ToolExecutionStatus.DENIED) {
                    engine.record(
                        MessageRole.SYSTEM,
                        "The model asked to use a tool, but tool execution is not enabled in this build — so the request was denied, not run.",
                    )?.let { syncMessages() }
                }
            }
            is RuntimeEvent.Terminal -> onRuntimeTerminal(ctx, event.result)
        }
    }

    private fun onRuntimeTerminal(ctx: TurnContext, terminal: TurnTerminal) {
        if (activeTurn !== ctx) {
            // Stale terminal (turn already replaced): keep partial output.
            engine.abortStreamingAgent(ctx.turnKey)?.let { syncMessages() }
            return
        }
        activeTurn = null
        uiStateData = uiState.copy(isThinking = false)
        when (terminal.status) {
            TurnTerminalStatus.COMPLETED -> {
                engine.finalizeStreamingAgent(ctx.turnKey, null)?.let { syncMessages() }
            }
            TurnTerminalStatus.CANCELLED -> {
                engine.abortStreamingAgent(ctx.turnKey)?.let { syncMessages() }
            }
            TurnTerminalStatus.AWAITING_APPROVAL -> {
                engine.abortStreamingAgent(ctx.turnKey)
                engine.record(
                    MessageRole.SYSTEM,
                    "The model tried to run an action that needs your approval, but the approval wiring is not connected yet — so it stopped instead of acting.",
                )?.let { syncMessages() }
            }
            TurnTerminalStatus.FAILED -> {
                engine.abortStreamingAgent(ctx.turnKey)
                val error = terminal.error
                engine.record(
                    MessageRole.SYSTEM,
                    if (error == null) "The AI turn failed." else "[${error.code}] ${error.message}",
                )?.let { syncMessages() }
            }
            TurnTerminalStatus.LIMIT_REACHED -> {
                engine.abortStreamingAgent(ctx.turnKey)
                engine.record(
                    MessageRole.SYSTEM,
                    "The turn hit its configured limit before the model finished, so this is where the answer stops.",
                )?.let { syncMessages() }
            }
        }
    }

    /** Rebuilds the visible message list from the engine, hiding blank live drafts. */
    private fun syncMessages() {
        uiStateData = uiState.copy(
            messages = engine.messages.filterNot { it.role == MessageRole.AGENT && it.text.isBlank() },
        )
    }

    // ------------------------------------------------------------- phone path (unchanged)

    private fun notPhoneCommand() = startAiTurn(uiState.draft)

    /** Records the user text plus each coordinator agent message, then clears the draft. */
    private fun append(agentMessages: List<String>, userText: String) {
        val added = buildList {
            engine.recordUser(userText)?.let { add(it) }
            agentMessages.forEach { msg ->
                engine.record(MessageRole.AGENT, msg)?.let { add(it) }
            }
        }
        uiStateData = uiState.copy(draft = "", messages = uiState.messages + added)
    }

    private fun accessibilityDisabledMessage(): String =
        "I can read that as a phone command, but the Anibus Phone Control " +
            "accessibility service is not enabled — so I did not touch the phone. " +
            "Enable it in Settings > Accessibility > Downloaded apps to let me act."

    private fun ensureCoordinator(service: AnibusAccessibilityService): ControlCoordinator {
        val active = coordinator
        if (active != null && coordinatorFor === service) return active
        val created = ControlCoordinator(
            session = service,
            screenHeightProvider = { service.resources.displayMetrics.heightPixels },
        )
        coordinator = created
        coordinatorFor = service
        return created
    }

    override fun onCleared() {
        activeTurn?.let { ctx ->
            activeTurn = null
            ctx.job?.cancel()
            engine.abortStreamingAgent(ctx.turnKey)
        }
        uiScope.cancel()
        super.onCleared()
    }

    companion object {
        const val NO_MODEL_SELECTED_NOTICE =
            "I heard you, but no AI model is selected yet — so there is nothing that can answer. " +
                "Connect a provider and pick a model, then ask again."
    }
}

/**
 * P0 boundary: until a concrete gateway implementation exists inside the
 * sealed `ai.anibus.control` boundary — one that re-enters
 * ControlCoordinator/ActionPolicy and honors approval results — no tool call
 * can execute from the conversation path. Every call is denied honestly,
 * including the reason, so the UI can surface both.
 */
private class DenyAllToolGateway : ToolExecutionGateway {
    override suspend fun execute(call: ToolCallRequest, definition: ToolDefinition): ToolCallResult =
        ToolCallResult(
            callId = call.id,
            status = ToolExecutionStatus.DENIED,
            content = emptyList(),
            error = ProviderError(
                ProviderErrorCode.UNSUPPORTED,
                "Tool execution is not enabled in this build.",
            ),
        )
}
