package ai.osmo.conversation

import ai.osmo.control.OsmoAccessibilityService
import ai.osmo.control.CommandParser
import ai.osmo.control.ControlCoordinator
import ai.osmo.control.ControlToolGateway
import ai.osmo.control.PhoneToolCatalog
import ai.osmo.data.MessageRole
import ai.osmo.provider.ChatOptions
import ai.osmo.provider.ConversationId
import ai.osmo.provider.MessageContent
import ai.osmo.provider.MessageId
import ai.osmo.provider.MessageRole as ProviderMessageRole
import ai.osmo.provider.ModelInfo
import ai.osmo.provider.ProviderRuntime
import ai.osmo.provider.ProviderStreamEvent
import ai.osmo.provider.ToolExecutionGateway
import ai.osmo.provider.ToolExecutionStatus
import ai.osmo.provider.ToolRegistry
import ai.osmo.provider.TurnId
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
    val messages: List<ai.osmo.data.Message> = emptyList(),
    /** True while an AI turn is in flight; screens may show an honest "working" indicator. */
    val isThinking: Boolean = false,
    val timeline: List<String> = emptyList(),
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
    private val providerRuntime: ProviderRuntime? = null,
    /** Injectable P0 tool execution gateway; defaults to the control-layer bridge. */
    private val toolExecutionGateway: ToolExecutionGateway? = null,
    private val history: ai.osmo.data.HistoryRepository? = null,
) : ViewModel() {

    /**
     * Explicit no-arg constructor: Compose's `viewModel()` reflection needs
     * one, and an all-default primary constructor does not generate it.
     */
    constructor() : this(providers = ProviderRegistry(emptyList()))

    /** Scoped to the injected dispatcher so JVM tests stay off Dispatchers.Main. */
    private val uiScope = CoroutineScope(SupervisorJob() + dispatcher)

    /**
     * Rebuilt whenever the shared [ProviderRuntime.version] changes (provider
     * added/removed, credential saved/cleared) so turns always run against the
     * current provider set. In-flight turns keep their captured registry.
     */
    private var runtime = ConversationRuntime(
        providerRuntime?.let { ProviderRegistry(it.currentProviders()) } ?: providers,
        toolExecutionGateway ?: ControlToolGateway { controlCoordinatorProvider() },
    )

    /**
     * Model to talk to. Null until a model is explicitly selected.
     * Declared BEFORE [init]: `Dispatchers.Main.immediate` runs the
     * version-collector synchronously inside the constructor and StateFlow
     * emits its current value immediately, so this property must already
     * have its backing [mutableStateOf] state by then.
     */
    var selectedModel by mutableStateOf<ModelInfo?>(null)
        private set

    /** Active persisted thread; "main" is the original thread. */
    @Volatile var activeHistoryId: String = HISTORY_CONVERSATION_ID
        private set

    /** Enabled user memories, injected into the system prompt. */
    @Volatile private var userMemories: List<String> = emptyList()
    fun setUserMemories(memories: List<String>) { userMemories = memories.take(50) }

    fun newConversation() {
        replaceActiveTurn()
        activeHistoryId = "conv-" + System.currentTimeMillis()
        engine.restore(emptyList())
        engine.ensureNextIdAtLeast(System.currentTimeMillis())
        uiStateData = uiState.copy(draft = "", messages = emptyList(), timeline = emptyList())
    }

    fun openConversation(id: String) {
        if (id.isBlank() || id == activeHistoryId) return
        replaceActiveTurn()
        activeHistoryId = id
        val repo = history ?: run {
            engine.restore(emptyList()); uiStateData = uiState.copy(messages = emptyList()); return
        }
        uiScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val restored = repo.loadMessages(id)
            if (activeHistoryId != id) return@launch
            engine.restore(restored)
            engine.ensureNextIdAtLeast(System.currentTimeMillis())
            syncMessages()
        }
    }

    fun deleteConversation(id: String) {
        val repo = history ?: return
        uiScope.launch(kotlinx.coroutines.Dispatchers.IO) { repo.deleteConversation(id) }
        if (id == activeHistoryId) newConversation()
    }

    init {
        history?.let { repo ->
            uiScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val restored = repo.loadMessages(HISTORY_CONVERSATION_ID)
                if (restored.isNotEmpty() && engine.messages.isEmpty()) {
                    engine.restore(restored)
                    engine.ensureNextIdAtLeast(System.currentTimeMillis())
                    syncMessages()
                }
            }
        }
        providerRuntime?.let { shared ->
            uiScope.launch {
                shared.version.collect {
                    val registry = ProviderRegistry(shared.currentProviders())
                    runtime = ConversationRuntime(registry, toolExecutionGateway ?: ControlToolGateway { controlCoordinatorProvider() })
                    restoreSelectedModel()
                    val model = selectedModel
                    if (model != null && registry.find(model.identity) == null) {
                        selectedModel = null
                        engine.record(
                            MessageRole.SYSTEM,
                            "[provider changed] \"${model.identity.modelId.value}\" is no longer " +
                                "available because its provider or credential was removed. " +
                                "Please select a model again.",
                        )?.let { syncMessages() }
                    }
                }
            }
        }
    }

    private var uiStateData by mutableStateOf(ConversationUiState())

    /** Public state: the UI contract (read by OsmoApp) must keep this name. */
    val uiState: ConversationUiState get() = uiStateData

    /** Coordinator is cached; it is rebuilt whenever the service rebinds. */
    private var coordinator: ControlCoordinator? = null
    private var coordinatorFor: OsmoAccessibilityService? = null

    /** Monotonic guard token; every launched turn carries its own value. */
    private var turnToken = 0L
    private var activeTurn: TurnContext? = null
    private var activeTaskRunId: Long? = null
    private var lastRequestText: String? = null
    private var fallbackAttempted: Boolean = false
    private val conversationId = ConversationId("ui-chat")

    private inner class TurnContext(
        val token: Long,
        val turnKey: Long,
    ) {
        var job: Job? = null
    }

    /** Image attached from + menu / camera, consumed by next turn only. */
    @Volatile private var pendingImage: MessageContent.Image? = null
    fun attachImage(base64: String, mime: String) {
        if (base64.isNotBlank()) pendingImage = MessageContent.Image(base64Data = base64, mimeType = mime.ifBlank { "image/jpeg" })
    }

    fun onDraftChange(text: String) {
        uiStateData = uiState.copy(draft = text)
    }

    fun selectModel(info: ModelInfo) {
        selectedModel = info
        providerRuntime?.selectModel(info.identity.providerId.value, info.identity.modelId.value)
    }

    /** Restores persisted model selection (or provider defaultModel) at startup. */
    private fun restoreSelectedModel() {
        val shared = providerRuntime ?: return
        if (selectedModel != null) return
        val persisted = shared.selectedModel()
        val config = persisted?.let { (pid, _) -> shared.configs().firstOrNull { it.id == pid } }
            ?: shared.selectedConfig()
            ?: shared.configs().firstOrNull { it.defaultModel != null }
            ?: return
        val modelId = persisted?.second ?: config.defaultModel ?: return
        selectedModel = ModelInfo(
            identity = ai.osmo.provider.ModelIdentity(
                ai.osmo.provider.ProviderId(config.id),
                ai.osmo.provider.ModelId(modelId),
            ),
        )
    }

    /** User-facing stop control: cancels the in-flight turn, keeping partial output. */
    fun cancelActiveTurn() {
        if (activeTurn == null) return
        replaceActiveTurn()
        engine.record(MessageRole.SYSTEM, "Stopped. The current task was cancelled.")?.let { syncMessages() }
    }

    fun sendMessage() {
        val raw = uiState.draft
        if (raw.isBlank()) return
        val text = raw.trim()

        // A parked approval — whether it came from a typed phone command or
        // from a model-requested tool call routed through the P0 gateway — is
        // consumed here first. Typed "approve" / "approve all" / "deny" replies
        // unlock the pending step through the coordinator's approval state
        // machine; anything else drops the pending step and is treated as a
        // fresh message.
        OsmoAccessibilityService.instance?.let { service ->
            val cached = coordinator
            val activeCoordinator = if (coordinatorFor === service && cached != null) cached else ensureCoordinator(service)
            if (activeCoordinator.hasPending()) {
                val turn = activeCoordinator.handleUserText(text)
                append(turn.agentMessages, userText = raw)
                return
            }
        }

        val tasks = CommandParser.parse(text)
        if (tasks == null) {
            startAiTurn(text)
            return
        }

        val service = OsmoAccessibilityService.instance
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
        // Deterministic phone commands are real tasks: record them too.
        history?.let { repo ->
            uiScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val id = repo.startTask(raw, null, null)
                repo.finishTask(id, "COMPLETED", turn.agentMessages.joinToString(" ").take(300))
            }
        }
        append(turn.agentMessages, userText = raw)
    }

    // ------------------------------------------------------------- AI turn

    /**
     * Runs one real AI turn for a non-command submission. Any in-flight turn
     * is cancelled and replaced first; partial output of the replaced turn
     * is kept visible.
     */
    private fun startAiTurn(rawText: String, isFallback: Boolean = false) {
        replaceActiveTurn()
        lastRequestText = rawText
        if (!isFallback) fallbackAttempted = false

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

        // Capability validation: a model known not to support tool calling
        // must never be given phone-operator tasks silently.
        if (model.supportsTools == false) {
            engine.recordUser(rawText)
            engine.record(
                MessageRole.SYSTEM,
                "The selected model does not support tool calling, so it cannot operate the phone. " +
                    "Pick a tool-capable model in Settings for agent tasks.",
            )
            syncMessages()
            uiStateData = uiState.copy(draft = "")
            return
        }

        // Fallback retry reuses the already-recorded user message so the
        // conversation never shows (or sends) the same request twice.
        val userMessage = if (isFallback) {
            engine.messages.lastOrNull { it.role == MessageRole.USER && it.text == rawText }
                ?: engine.recordUser(rawText) ?: return
        } else {
            engine.recordUser(rawText) ?: return
        }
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
            // Agent tasks need real headroom: observe/act/verify per step.
            // 8 rounds hit LIMIT_REACHED on ordinary phone tasks.
            maxModelRounds = 24,
            maxToolCalls = 48,
        )

        activeTurn = turnContext
        history?.let { repo ->
            uiScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                activeTaskRunId = repo.startTask(rawText, model.identity.providerId.value, model.identity.modelId.value)
            }
        }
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

    /** Builds the provider prompt from the current engine history, prefixed with dynamically generated capability instructions. */
    private fun buildPromptMessages(turnKey: Long, turnId: TurnId): List<ai.osmo.provider.ConversationMessage> {
        val systemMessage = ai.osmo.provider.ConversationMessage(
            id = MessageId("osmo-system"),
            conversationId = conversationId,
            turnId = turnId,
            role = ProviderMessageRole.SYSTEM,
            content = listOf(MessageContent.Text(
                SystemPrompt.compose(
                    accessibilityEnabled = OsmoAccessibilityService.instance != null,
                    modelId = selectedModel?.identity?.modelId?.value,
                    providerId = selectedModel?.identity?.providerId?.value,
                    dateLine = java.text.SimpleDateFormat("EEE yyyy-MM-dd HH:mm", java.util.Locale.US)
                        .format(java.util.Date()),
                    capabilityInstructions = PhoneToolCatalog.capabilityInstructions() +
                        if (userMemories.isEmpty()) "" else
                            "\n\nUser-saved memories (honour these preferences):\n" +
                            userMemories.joinToString("\n") { "- " + it.take(300) },
                )
            )),
            createdAtEpochMillis = System.currentTimeMillis(),
        )
        // Bounded user/agent context only; local SYSTEM notices never leave
        // the device as prompt messages.
        return listOf(systemMessage) + SystemPrompt.selectContext(engine.messages)
            .map { ui ->
                ai.osmo.provider.ConversationMessage(
                    id = MessageId("ui-${ui.role.name.lowercase()}-${ui.id}"),
                    conversationId = conversationId,
                    turnId = if (ui.id == turnKey) turnId else TurnId("ui-history"),
                    role = when (ui.role) {
                        MessageRole.USER -> ProviderMessageRole.USER
                        MessageRole.AGENT -> ProviderMessageRole.ASSISTANT
                        MessageRole.SYSTEM -> ProviderMessageRole.SYSTEM
                    },
                    content = buildList {
                        add(MessageContent.Text(ui.text))
                        if (ui.id == turnKey) {
                            val attached = pendingImage; pendingImage = null
                            if (attached != null) {
                                val model = selectedModel
                                val visionCapable = model != null &&
                                    (model.supportsVision == true ||
                                        ai.osmo.routing.knownVisionModel(model.identity.modelId.value))
                                if (visionCapable) add(attached)
                                else uiStateData = uiState.copy(timeline = (uiState.timeline + "Attached image skipped: selected model is not vision-capable").takeLast(20))
                            }
                        }
                        if (ui.id == turnKey) {
                            val summary = OsmoAccessibilityService.instance?.observeScreen()
                            val image = ai.osmo.control.VisionObservation.screenshotIfNeeded(summary)
                            if (image != null) {
                                val model = selectedModel
                                val visionCapable = model != null &&
                                    (model.supportsVision == true ||
                                        ai.osmo.routing.knownVisionModel(model.identity.modelId.value))
                                if (visionCapable) {
                                    add(image)
                                    uiStateData = uiState.copy(
                                        timeline = (uiState.timeline + "Screenshot attached for vision model").takeLast(20),
                                    )
                                } else {
                                    uiStateData = uiState.copy(
                                        timeline = (uiState.timeline + "Screenshot skipped: selected model is not vision-capable").takeLast(20),
                                    )
                                }
                            }
                        }
                    },
                    createdAtEpochMillis = ui.at,
                )
            }
    }

    private fun onRuntimeEvent(ctx: TurnContext, event: RuntimeEvent) {
        if (activeTurn !== ctx) return // stale turn: never touch newer output
        when (event) {
            is RuntimeEvent.TurnStarted -> engine.startStreamingAgent(ctx.turnKey)
            is RuntimeEvent.ModelUpdate -> {
                val delta = event.event
                if (delta is ProviderStreamEvent.Started) {
                    // New model round (e.g. after tool results): open a fresh
                    // draft so streamed text is never dropped.
                    engine.startStreamingAgent(ctx.turnKey)
                    return
                }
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
            is RuntimeEvent.ToolStarted -> {
                uiStateData = uiState.copy(timeline = (uiState.timeline + "Running tool: ${event.call.name}").takeLast(20))
            }
            is RuntimeEvent.ToolFinished -> {
                uiStateData = uiState.copy(
                    timeline = (uiState.timeline + "Tool ${event.result.status.name.lowercase()}").takeLast(20),
                )
                if (event.result.status == ToolExecutionStatus.DENIED) {
                    engine.record(
                        MessageRole.SYSTEM,
                        event.result.error?.message
                            ?: "The phone-control policy refused the model's action, so nothing was run.",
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
        history?.let { repo ->
            val runId = activeTaskRunId
            activeTaskRunId = null
            if (runId != null) {
                uiScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    repo.finishTask(runId, terminal.status.name, terminal.error?.message)
                }
            }
        }
        when (terminal.status) {
            TurnTerminalStatus.COMPLETED -> {
                engine.finalizeStreamingAgent(ctx.turnKey, null)?.let { syncMessages() }
            }
            TurnTerminalStatus.CANCELLED -> {
                engine.abortStreamingAgent(ctx.turnKey)?.let { syncMessages() }
            }
            TurnTerminalStatus.AWAITING_APPROVAL -> {
                engine.abortStreamingAgent(ctx.turnKey)
                // The P0 gateway already parked the requested step in the
                // coordinator's approval state; surface the honest pause.
                engine.record(
                    MessageRole.SYSTEM,
                    APPROVAL_PAUSED_NOTICE,
                )?.let { syncMessages() }
            }
            TurnTerminalStatus.FAILED -> {
                engine.abortStreamingAgent(ctx.turnKey)
                if (!fallbackAttempted && terminal.error?.retryable == true && tryFallbackModel()) {
                    fallbackAttempted = true
                    val retryText = lastRequestText
                    if (retryText != null) {
                        engine.record(
                            MessageRole.SYSTEM,
                            "Provider failed. Switched to ${selectedModel?.identity?.modelId?.value} and retrying.",
                        )?.let { syncMessages() }
                        startAiTurn(retryText, isFallback = true)
                        return
                    }
                }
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

    /**
     * Router-driven fallback: builds registry entries from configured
     * providers (default/manual models, tool support unknown unless the
     * current model proved it) and selects a different compatible model.
     * Returns false when no alternative exists; never downgrades silently.
     */
    private fun tryFallbackModel(): Boolean {
        val shared = providerRuntime ?: return false
        val current = selectedModel?.identity ?: return false
        val entries = shared.configs().flatMap { config ->
            val modelIds = listOfNotNull(config.defaultModel) + config.manualModels
            modelIds.distinct().map { modelId ->
                ai.osmo.routing.ModelRegistryEntry(
                    identity = ai.osmo.provider.ModelIdentity(
                        ai.osmo.provider.ProviderId(config.id),
                        ai.osmo.provider.ModelId(modelId),
                    ),
                    // Tool support is unknown for configured models until
                    // probed; do not claim it. Fallback is text-capable.
                    capabilities = setOf(ai.osmo.routing.Capability.TEXT),
                    supportsToolCalling = null,
                    supportsStreaming = null,
                )
            }
        }
        val decision = ai.osmo.routing.ModelRouter.select(
            entries,
            ai.osmo.routing.RoutingRequest(
                required = setOf(ai.osmo.routing.Capability.TEXT),
            ),
            failed = setOf(current),
        )
        val selected = (decision as? ai.osmo.routing.RoutingDecision.Selected)?.entry ?: return false
        selectModel(ModelInfo(identity = selected.identity))
        return true
    }

    /** Rebuilds the visible message list from the engine, hiding blank live drafts. */
    private fun syncMessages() {
        val visible = engine.messages.filterNot { it.role == MessageRole.AGENT && it.text.isBlank() }
        uiStateData = uiState.copy(messages = visible)
        // Persist off the UI thread; upserts are idempotent by message id.
        history?.let { repo ->
            val snapshot = visible
            uiScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val target = activeHistoryId
                snapshot.forEach { repo.recordMessage(target, it) }
            }
        }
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
        uiStateData = uiState.copy(draft = "")
        syncMessages()
    }

    private fun accessibilityDisabledMessage(): String =
        "I can read that as a phone command, but the Osmo Phone Control " +
            "accessibility service is not enabled — so I did not touch the phone. " +
            "Enable it in Settings > Accessibility > Downloaded apps to let me act."

    private fun ensureCoordinator(service: OsmoAccessibilityService): ControlCoordinator {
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

    /**
     * Supplies the P0 tool execution gateway with a coordinator bound to the
     * live accessibility service. Fails closed (throws) when the service is not
     * bound, which the runtime turns into an honest tool failure.
     */
    /** Pending approval description for the Approvals section, if any. */
    fun pendingApproval(): String? = coordinator?.pendingApprovalDescription()
    fun pendingApprovalInfo() = coordinator?.pendingApprovalInfo()
    /** Card decision: only the exact pending id may decide; stale/expired
     *  cards fail closed. Execution result arrives as normal agent
     *  messages from the coordinator - never claimed before it runs. */
    fun decideApproval(id: Long, approve: Boolean): Boolean {
        val info = coordinator?.pendingApprovalInfo() ?: return false
        if (info.id != id) return false
        onDraftChange(if (approve) "approve" else "deny"); sendMessage(); return true
    }

    private fun controlCoordinatorProvider(): ControlCoordinator {
        val service = OsmoAccessibilityService.instance
            ?: throw IllegalStateException(
                "The Osmo accessibility service is not bound, so phone tool execution fails closed.",
            )
        return ensureCoordinator(service)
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
        const val HISTORY_CONVERSATION_ID = "main"
        const val NO_MODEL_SELECTED_NOTICE =
            "I heard you, but no AI model is selected yet — so there is nothing that can answer. " +
                "Connect a provider and pick a model, then ask again."

        const val APPROVAL_PAUSED_NOTICE =
            "The model asked me to run an action that needs your approval, so I paused before touching the phone. " +
                "Reply \"approve\" for this step, \"approve all\" to allow the rest of this run, or \"deny\"."
    }
}

/**
 * P0 boundary: concrete phone-control tool execution goes through
 * [ControlToolGateway], which re-enters ControlCoordinator/ActionPolicy and
 * honors the approval state machine. Until that bridge existed, protected tools
 * failed closed through this deny-all shape.
 */
// (Removed: ControlToolGateway now implements P0GuardedToolExecutionGateway inside the ai.osmo.control boundary.)

