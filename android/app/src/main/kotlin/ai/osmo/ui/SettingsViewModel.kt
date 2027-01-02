package ai.osmo.ui

import ai.osmo.provider.ApiProtocol
import ai.osmo.provider.ModelIdentity
import ai.osmo.provider.ModelInfo
import ai.osmo.provider.ProviderErrorCode
import ai.osmo.provider.ProviderException
import ai.osmo.provider.ProviderId
import ai.osmo.provider.ProviderRuntime
import ai.osmo.provider.ModelId
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * Connection state of one provider shown in Settings. Every non-Idle value
 * comes from a real adapter call ([LlmProvider.listModels]); nothing here is
 * simulated.
 */
sealed interface ConnectionStatus {
    data object Idle : ConnectionStatus
    data object Testing : ConnectionStatus
    /** Real probe succeeded; [discoveredCount] is the number of models returned. */
    data class Ok(val discoveredCount: Int) : ConnectionStatus
    data class Failed(val code: ProviderErrorCode, val detail: String) : ConnectionStatus
}

data class SettingsUiState(
    val providers: List<ProviderRuntime.OpenAiCompatibleConfig> = emptyList(),
    val credentialPresent: Map<String, Boolean> = emptyMap(),
    val connectionStatus: Map<String, ConnectionStatus> = emptyMap(),
    /** Per provider: manually configured models + (when probed) discovered models. */
    val models: Map<String, List<ModelInfo>> = emptyMap(),
    val selectedModelId: ModelIdentity? = null,
    val manualDrafts: Map<String, String> = emptyMap(),
    /** Id of the runtime's currently active configuration, or null when none. */
    val activeConfigId: String? = null,
    // Provider form fields. Non-null [editingProviderId] means the form is
    // editing the existing configuration with that id instead of adding one.
    val editingProviderId: String? = null,
    val nameText: String = "",
    val baseUrlText: String = "",
    val protocol: ApiProtocol = ApiProtocol.OPENAI_COMPATIBLE,
    val defaultModelText: String = "",
    val keyText: String = "",
    val formError: String? = null,
)

/**
 * Settings-side state for the provider registry: provider management
 * (add/remove), credential save/clear (never echoed back), real connection
 * probes, model discovery plus manually configured models, and selection that
 * is handed to [ai.osmo.conversation.ConversationViewModel.selectModel].
 *
 * All state mutations happen on the injected [dispatcher] (Main.immediate in
 * production), so the probe generation counter below is single-threaded.
 * Credentials are handled as [CharArray] only for as long as saving them
 * takes; they are never placed into UI state and never logged.
 */
class SettingsViewModel(
    private val appRuntime: ProviderRuntime,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
) : ViewModel() {

    private val uiScope = CoroutineScope(SupervisorJob() + dispatcher)

    private val uiStateFlow = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = uiStateFlow.asStateFlow()

    /** Per provider id: probe generation; results from superseded probes are discarded. */
    private val probeGeneration = mutableMapOf<String, Int>()
    private val probeInFlight = mutableSetOf<String>()

    /** Last real [listModels] result per provider id (view state only). */
    private val discoveredModels = mutableMapOf<String, List<ModelInfo>>()

    init {
        // StateFlow emits its current value on collect, so this covers both
        // app start and later registry changes (add/remove/credential edits).
        uiScope.launch {
            appRuntime.version.collect { syncFromRuntime() }
        }
    }

    // ------------------------------------------------------------------
    // Runtime sync
    // ------------------------------------------------------------------

    private fun syncFromRuntime() {
        val configs = appRuntime.configs()
        val creds = configs.associate { it.id to appRuntime.hasCredential(it.id) }
        val current = uiStateFlow.value

        val status = current.connectionStatus.entries
            .associate { (id, value) ->
                val persistedHere = configs.any { it.id == id }
                // A provider can only truly be "Ok" while its credential
                // still exists; stale Ok/Testing states are downgraded.
                val value = when {
                    !persistedHere -> null
                    (value is ConnectionStatus.Ok || value is ConnectionStatus.Testing) && creds[id] != true -> ConnectionStatus.Idle
                    else -> value
                }
                id to value
            }
            .filterValues { it != null }
            .mapValues { it.value!! }

        // Manual models always come from persisted config; discovered models
        // are an internal cache that must not outlive its provider.
        discoveredModels.keys.retainAll { id -> configs.any { it.id == id } }
        val models = configs.associate { config ->
            config.id to (internalModels(config) + (discoveredModels[config.id] ?: emptyList()))
        }

        // Selection must refer to a model that still exists.
        val selected = current.selectedModelId?.takeIf { selected ->
            models.values.any { list -> list.any { it.identity == selected } }
        }

        uiStateFlow.value = current.copy(
            providers = configs,
            credentialPresent = creds,
            connectionStatus = status,
            models = models,
            selectedModelId = selected,
            activeConfigId = appRuntime.selectedConfig()?.id?.takeIf { id -> configs.any { it.id == id } },
        )

        // Auto-probe providers with no known status yet (startup + newly added).
        for (config in configs) {
            if (!status.containsKey(config.id)) probe(config.id)
        }
    }

    private fun internalModels(config: ProviderRuntime.OpenAiCompatibleConfig): List<ModelInfo> =
        config.manualModels.map { id ->
            ModelInfo(
                identity = ModelIdentity(ProviderId(config.id), ModelId(id)),
                contextTokens = null,
                supportsTools = null,
                supportsStreaming = null,
            )
        }

    // ------------------------------------------------------------------
    // Probing (connection test + model discovery)
    // ------------------------------------------------------------------

    /**
     * Runs one real probe of the provider: builds the actual adapter and
     * performs model discovery. Results are discarded if a newer probe for
     * the same provider has been started.
     */
    private fun probe(id: String) {
        // Auto-probe on add + explicit test must not race two real calls.
        if (!probeInFlight.add(id)) return
        val generation = (probeGeneration[id] ?: 0) + 1
        probeGeneration[id] = generation

        uiScope.launch {
            val config = appRuntime.configs().firstOrNull { it.id == id }
            if (config == null) { probeInFlight.remove(id); return@launch }
            // No credential for a remote endpoint: untried, no network call.
            // Local endpoints (Ollama/LM Studio) legitimately need no key.
            val local = config.apiBaseUrl.contains("localhost") ||
                config.apiBaseUrl.contains("127.0.0.1") || config.apiBaseUrl.contains("10.0.2.2")
            if (!local && !appRuntime.hasCredential(id)) {
                probeInFlight.remove(id)
                update { it.copy(connectionStatus = it.connectionStatus + (id to ConnectionStatus.Idle)) }
                return@launch
            }
            update { it.copy(connectionStatus = it.connectionStatus + (id to ConnectionStatus.Testing)) }
            try {
                val provider = appRuntime.buildProvider(config)
                val models: List<ModelInfo> = if (provider.capabilities.supportsModelDiscovery) {
                    provider.listModels()
                } else {
                    throw ProviderException.Unsupported(
                        "This provider does not support model discovery; configure models manually.",
                        ProviderId(id),
                    )
                }
                probeInFlight.remove(id)
                if (probeGeneration[id] != generation) return@launch
                discoveredModels[id] = models
                update { current ->
                    current.copy(
                        models = current.models + (id to (internalModels(config) + models)),
                        connectionStatus = current.connectionStatus + (id to ConnectionStatus.Ok(models.size)),
                    )
                }
            } catch (e: CancellationException) {
                probeInFlight.remove(id); throw e
            } catch (e: ProviderException) {
                probeInFlight.remove(id)
                if (probeGeneration[id] != generation) return@launch
                update {
                    it.copy(connectionStatus = it.connectionStatus + (id to ConnectionStatus.Failed(e.error.code, e.error.message)))
                }
            } catch (e: Exception) {
                probeInFlight.remove(id)
                if (probeGeneration[id] != generation) return@launch
                update {
                    it.copy(connectionStatus = it.connectionStatus + (id to ConnectionStatus.Failed(ProviderErrorCode.UNKNOWN, e.message ?: "Unknown error.")))
                }
            }
        }
    }

    /** Tests the connection with a real adapter call; updates status on completion. */
    fun testConnection(id: String) = probe(id)

    /** Loads models from the provider via real model discovery. */
    fun loadModels(id: String) = probe(id)

    // ------------------------------------------------------------------
    // Provider management
    // ------------------------------------------------------------------

    fun onProviderNameChange(value: String) = update { it.copy(nameText = value) }

    fun onBaseUrlChange(value: String) = update { it.copy(baseUrlText = value) }

    /**
     * Switches the form's protocol. When the base URL is blank or still holds
     * the previous protocol's default endpoint, it is re-defaulted to the new
     * protocol's endpoint so the placeholder stays meaningful.
     */
    fun onProtocolChange(protocol: ApiProtocol) {
        update { current ->
            val previous = current.protocol
            if (previous == protocol) {
                current
            } else {
                val cleared = current.baseUrlText.isBlank() ||
                    current.baseUrlText.trim() == ProviderRuntime.defaultBaseUrl(previous)
                current.copy(
                    protocol = protocol,
                    baseUrlText = if (cleared) ProviderRuntime.defaultBaseUrl(protocol) else current.baseUrlText,
                )
            }
        }
    }

    fun onDefaultModelChange(value: String) = update { it.copy(defaultModelText = value) }

    /** Fills the add-provider form from a known endpoint preset. Key is never touched. */
    fun applyPreset(preset: ai.osmo.routing.ProviderPreset) = update {
        it.copy(
            editingProviderId = null,
            nameText = preset.displayName,
            baseUrlText = preset.baseUrl,
            protocol = ApiProtocol.OPENAI_COMPATIBLE,
            formError = null,
        )
    }

    /**
     * Accepts the API key text. The passed string is only ever copied into a
     * CharArray at submit time; it is never logged and never echoed back.
     */
    fun onApiKeyChange(value: String) = update { it.copy(keyText = value) }

    /** Puts an existing provider into the form in edit mode. */
    fun editProvider(id: String) {
        val config = uiStateFlow.value.providers.firstOrNull { it.id == id } ?: return
        update {
            it.copy(
                editingProviderId = id,
                nameText = config.displayName,
                baseUrlText = config.apiBaseUrl,
                protocol = config.protocol,
                defaultModelText = config.defaultModel.orEmpty(),
                keyText = "",
                formError = null,
            )
        }
    }

    /** Leaves edit mode and clears the form back to its defaults. */
    fun cancelEdit() {
        val state = uiStateFlow.value
        update {
            it.copy(
                editingProviderId = null,
                nameText = "",
                baseUrlText = ProviderRuntime.defaultBaseUrl(state.protocol),
                defaultModelText = "",
                keyText = "",
                formError = null,
            )
        }
    }

    /**
     * Validates and saves the form: adds a new provider (add mode, blank key
     * allowed for later configuration) or updates the edited one (a blank key
     * keeps the existing credential), then clears the form.
     */
    fun submitProvider() {
        val state = uiStateFlow.value
        val editingId = state.editingProviderId
        val cleanKey = state.keyText.trim()
        val key = cleanKey.toCharArray()
        val protocol = state.protocol
        try {
            if (editingId == null) {
                appRuntime.addProvider(
                    displayName = state.nameText,
                    apiBaseUrl = state.baseUrlText.trim(),
                    protocol = protocol,
                    defaultModel = state.defaultModelText,
                    apiKey = key,
                )
            } else {
                appRuntime.updateProvider(
                    id = editingId,
                    displayName = state.nameText,
                    apiBaseUrl = state.baseUrlText.trim(),
                    protocol = protocol,
                    defaultModel = state.defaultModelText.ifBlank { null },
                    apiKey = if (cleanKey.isEmpty()) null else key,
                )
            }
        } catch (e: IllegalArgumentException) {
            // The runtime zeroizes only on success; failure leaves our copy alive.
            key.fill('\u0000')
            update { it.copy(formError = e.message ?: "Invalid provider settings.") }
            return
        } catch (e: Exception) {
            key.fill('\u0000')
            update { it.copy(formError = e.message ?: "Could not save provider.") }
            return
        }
        // Success: the runtime's saveCredential already zeroized its copy.
        key.fill('\u0000')
        update {
            it.copy(
                editingProviderId = null,
                nameText = "",
                baseUrlText = ProviderRuntime.defaultBaseUrl(protocol),
                defaultModelText = "",
                keyText = "",
                formError = null,
            )
        }
        // Probe fires via version collect when the provider changed.
    }

    /** Marks [id]'s configuration as the active one for new chats. */
    fun selectActiveConfig(id: String) {
        if (appRuntime.configs().none { it.id == id }) return
        appRuntime.selectConfig(id)
    }

    fun removeProvider(id: String) {
        appRuntime.removeProvider(id)
        // Version collect drops state; selection inside it as well.
    }

    fun clearCredential(id: String) {
        appRuntime.clearCredential(id)
        // Version collect downgrades a stale Ok/Testing to Idle.
    }

    // ------------------------------------------------------------------
    // Manual models
    // ------------------------------------------------------------------

    fun onManualDraftChange(id: String, value: String) =
        update { it.copy(manualDrafts = it.manualDrafts + (id to value)) }

    fun submitManualModel(id: String) {
        val draft = uiStateFlow.value.manualDrafts[id] ?: return
        appRuntime.addManualModel(id, draft)
        update { it.copy(manualDrafts = it.manualDrafts - id) }
    }

    // ------------------------------------------------------------------
    // Model selection (handed to the conversation side)
    // ------------------------------------------------------------------

    fun selectModel(info: ModelInfo) {
        update { it.copy(selectedModelId = info.identity) }
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private inline fun update(transform: (SettingsUiState) -> SettingsUiState) {
        uiStateFlow.value = transform(uiStateFlow.value)
    }

    override fun onCleared() {
        uiScope.cancel()
        super.onCleared()
    }
}


