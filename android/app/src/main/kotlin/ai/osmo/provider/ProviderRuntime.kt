package ai.osmo.provider

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/**
 * User-configurable OpenAI-compatible provider set.
 *
 * There is no hardcoded default provider: the registry starts empty and the
 * user adds their own providers (display name, base URL, API key). Secrets
 * live in the Keystore-backed [CredentialStore]; only non-secret config
 * (id, display name, base URL, manually configured models) is persisted in
 * SharedPreferences. Nothing here logs secret material.
 *
 * [version] is bumped whenever configs or credentials change so consumers
 * (ViewModels) can rebuild their providers/registry.
 */
/**
 * Wire protocol of a user-configured provider. The protocol selects the
 * adapter implementation, auth header style, request shape, response parser
 * and streaming implementation.
 */
enum class ApiProtocol(val displayName: String) {
    /** Any `/chat/completions`-style server: OpenAI, OpenRouter, vLLM, local runtimes, gateways. */
    OPENAI_COMPATIBLE("OpenAI Compatible"),
    /** Google's Generative Language API (`generateContent`). */
    GEMINI_NATIVE("Gemini Native"),
    /** Anthropic Messages API (`/v1/messages`). */
    ANTHROPIC_NATIVE("Anthropic Native"),
}

class ProviderRuntime(
    /** Injectable credential store for JVM unit tests; production defaults to the Keystore-backed store. */
    private val credentials: CredentialStore,
    /** Injectable SharedPreferences for JVM unit tests; production defaults to the app's private prefs. */
    private val prefs: SharedPreferences,
) {

    /** Non-secret configuration of one user-added provider. Kept name for wire-history compat. */
    data class OpenAiCompatibleConfig(
        val id: String,
        val displayName: String,
        val apiBaseUrl: String,
        val protocol: ApiProtocol = ApiProtocol.OPENAI_COMPATIBLE,
        val manualModels: List<String> = emptyList(),
        /** Optional model id auto-selected when this configuration becomes active. */
        val defaultModel: String? = null,
    ) {
        init {
            require(id.isNotBlank()) { "Provider id must not be blank." }
            val uri = runCatching { URI(apiBaseUrl) }.getOrNull()
            require(uri != null && !uri.host.isNullOrBlank()) {
                "Base URL must be a valid absolute http(s) URL."
            }
            val scheme = uri.scheme?.lowercase()
            require(scheme == "http" || scheme == "https") {
                "Base URL must start with http:// or https://."
            }
        }
    }

    private val versionFlow = MutableStateFlow(0L)

    /** Monotonic bump whenever config or credential state changes. */
    val version: StateFlow<Long> = versionFlow.asStateFlow()

    private fun bump() {
        versionFlow.value = versionFlow.value + 1
    }

    // ------------------------------------------------------------------
    // Config persistence (SharedPreferences via org.json)
    // ------------------------------------------------------------------

    /** Loads all saved configs, tolerating corrupt rows. Old rows (pre-protocol)
     *  load as [ApiProtocol.OPENAI_COMPATIBLE]; unknown protocol strings fall back
     *  to OPENAI_COMPATIBLE instead of failing the whole list. */
    fun configs(): List<OpenAiCompatibleConfig> {
        val raw = prefs.getString(CONFIGS_KEY, null) ?: return emptyList()
        val out = mutableListOf<OpenAiCompatibleConfig>()
        runCatching {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString(ID_FIELD)
                val name = obj.optString(DISPLAY_NAME_FIELD)
                val url = obj.optString(API_BASE_URL_FIELD)
                val protocol = obj.optString(PROTOCOL_FIELD, ApiProtocol.OPENAI_COMPATIBLE.name)
                    .let { rawProtocol ->
                        runCatching { ApiProtocol.valueOf(rawProtocol) }
                            .getOrDefault(ApiProtocol.OPENAI_COMPATIBLE)
                    }
                val defaultModel = obj.optString(DEFAULT_MODEL_FIELD, "")
                    .takeIf { it.isNotBlank() }
                val manual = buildList {
                    val manualArray = obj.optJSONArray(MANUAL_MODELS_FIELD)
                    if (manualArray != null) {
                        for (j in 0 until manualArray.length()) {
                            val model = manualArray.optString(j)
                            if (model.isNotBlank()) add(model)
                        }
                    }
                }
                runCatching {
                    OpenAiCompatibleConfig(id, name, url, protocol, manual, defaultModel)
                }
                    .onSuccess { config -> out.add(config) }
            }
        }
        return out
    }

    private fun persistConfigs(configs: List<OpenAiCompatibleConfig>) {
        val array = JSONArray()
        for (config in configs) {
            array.put(
                JSONObject()
                    .put(ID_FIELD, config.id)
                    .put(DISPLAY_NAME_FIELD, config.displayName)
                    .put(API_BASE_URL_FIELD, config.apiBaseUrl)
                    .put(PROTOCOL_FIELD, config.protocol.name)
                    .put(MANUAL_MODELS_FIELD, JSONArray(config.manualModels))
                    .put(DEFAULT_MODEL_FIELD, config.defaultModel ?: ""),
            )
        }
        prefs.edit().putString(CONFIGS_KEY, array.toString()).apply()
    }

    // ------------------------------------------------------------------
    // Provider management
    // ------------------------------------------------------------------

    /**
     * Adds a provider and stores its API key. Throws
     * [IllegalArgumentException] on invalid input or a duplicate id.
     *
     * A blank [apiBaseUrl] falls back to the protocol's default endpoint;
     * a blank [defaultModel] is stored as null. On success the new
     * configuration becomes the selected (active) one.
     */
    fun addProvider(
        displayName: String,
        apiBaseUrl: String,
        protocol: ApiProtocol = ApiProtocol.OPENAI_COMPATIBLE,
        defaultModel: String? = null,
        apiKey: CharArray,
    ) {
        val trimmedName = displayName.trim()
        val trimmedUrl = apiBaseUrl.trim()
        val cleanDefaultModel = defaultModel?.trim()?.takeIf { it.isNotBlank() }
        require(trimmedName.isNotBlank()) { "Provider name must not be blank." }
        require(cleanDefaultModel == null || !cleanDefaultModel.contains('\n')) {
            "Default model must not contain line breaks."
        }
        val id = normalizeId(trimmedName)
        val existing = configs()
        require(existing.none { it.id == id }) {
            "A provider named \"$trimmedName\" already exists."
        }
        // Build and validate the config FIRST: an invalid base URL must not
        // leave an orphaned credential behind for a provider we never persist.
        val config = OpenAiCompatibleConfig(
            id = id,
            displayName = trimmedName,
            apiBaseUrl = trimmedUrl.ifBlank { defaultBaseUrl(protocol) },
            protocol = protocol,
            defaultModel = cleanDefaultModel,
        )
        if (apiKey.isNotEmpty()) credentials.save(id, apiKey)
        apiKey.fill('\u0000')
        persistConfigs(existing + config)
        selectConfigInternal(config.id)
        bump()
    }

    /**
     * Edits an existing configuration in place. The stable [id] never changes
     * so its credential alias stays valid. A null [apiKey] keeps the stored
     * credential; passing an array replaces it (and is zeroized afterwards).
     *
     * Renaming is validated against OTHER configs' ids so the new display
     * name never collides with an existing slug. A blank [defaultModel]
     * clears the stored default model.
     */
    fun updateProvider(
        id: String,
        displayName: String,
        apiBaseUrl: String,
        protocol: ApiProtocol,
        defaultModel: String?,
        apiKey: CharArray?,
    ) {
        val trimmedName = displayName.trim()
        require(trimmedName.isNotBlank()) { "Provider name must not be blank." }
        val cleanDefaultModel = defaultModel?.trim()?.takeIf { it.isNotBlank() }
        require(cleanDefaultModel == null || !cleanDefaultModel.contains('\n')) {
            "Default model must not contain line breaks."
        }
        val all = configs()
        val target = all.firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("Provider not found: $id")
        val idForNewName = normalizeId(trimmedName)
        if (idForNewName != id) {
            require(all.none { it.id != id && it.id == idForNewName }) {
                "A provider named \"$trimmedName\" already exists."
            }
        }
        val config = OpenAiCompatibleConfig(
            // The original id is kept untouched so the credential alias and
            // persisted selection survive edits; only the display name moves.
            id = id,
            displayName = trimmedName,
            apiBaseUrl = apiBaseUrl.trim().ifBlank { defaultBaseUrl(protocol) },
            protocol = protocol,
            manualModels = target.manualModels,
            defaultModel = cleanDefaultModel,
        )
        if (apiKey != null) {
            credentials.save(id, apiKey)
            apiKey.fill('\u0000')
        }
        persistConfigs(all.map { if (it.id == id) config else it })
        bump()
    }

    fun removeProvider(id: String) {
        val existing = configs()
        val remaining = existing.filterNot { it.id == id }
        if (remaining.size == existing.size) return
        if (selectedConfigIdFlow.value == id) selectConfigInternal(null)
        credentials.delete(id)
        persistConfigs(remaining)
        bump()
    }

    // ------------------------------------------------------------------
    // Active configuration selection
    // ------------------------------------------------------------------

    private val selectedConfigIdFlow: MutableStateFlow<String?> by lazy {
        MutableStateFlow(prefs.getString(SELECTED_CONFIG_KEY, null))
            .also { flow -> if (configs().none { it.id == flow.value }) flow.value = null }
    }

    /** Currently selected configuration id, or null when nothing is active. */
    val selectedConfigId: StateFlow<String?> get() = selectedConfigIdFlow.asStateFlow()

    /** The active configuration, or null when selection is unset/stale. */
    fun selectedConfig(): OpenAiCompatibleConfig? =
        selectedConfigIdFlow.value?.let { id -> configs().firstOrNull { it.id == id } }

    /** Selects a configuration as active. Null clears the selection; an id
     *  that does not match any stored config throws. */
    fun selectConfig(id: String?) {
        if (id == null) {
            selectConfigInternal(null)
            bump()
            return
        }
        require(configs().any { it.id == id }) { "Provider not found: $id" }
        selectConfigInternal(id)
        bump()
    }

    private fun selectConfigInternal(id: String?) {
        selectedConfigIdFlow.value = id
        prefs.edit().putString(SELECTED_CONFIG_KEY, id).apply()
    }

    // Selected model persistence (provider id + model id, no secrets).
    fun selectModel(providerId: String, modelId: String) {
        prefs.edit()
            .putString(SELECTED_MODEL_PROVIDER_KEY, providerId)
            .putString(SELECTED_MODEL_ID_KEY, modelId)
            .apply()
        if (configs().any { it.id == providerId }) selectConfigInternal(providerId)
    }

    /** Persisted (providerId, modelId), or null when unset/stale. */
    fun selectedModel(): Pair<String, String>? {
        val providerId = prefs.getString(SELECTED_MODEL_PROVIDER_KEY, null) ?: return null
        val modelId = prefs.getString(SELECTED_MODEL_ID_KEY, null)?.takeIf { it.isNotBlank() } ?: return null
        if (configs().none { it.id == providerId }) return null
        return providerId to modelId
    }

    fun clearSelectedModel() {
        prefs.edit().remove(SELECTED_MODEL_PROVIDER_KEY).remove(SELECTED_MODEL_ID_KEY).apply()
    }

    fun hasCredential(id: String): Boolean = credentials.has(id)

    /**
     * Saves (or replaces) the credential for [id], zeroizing [secret] after
     * the underlying store has consumed it. The caller's copy is destroyed
     * here; callers should not reuse the array afterwards.
     */
    fun saveCredential(id: String, secret: CharArray) {
        credentials.save(id, secret)
        secret.fill('\u0000')
        bump()
    }

    fun clearCredential(id: String) {
        credentials.delete(id)
        bump()
    }

    fun addManualModel(id: String, modelId: String) {
        val cleaned = modelId.trim()
        if (cleaned.isBlank()) return
        val all = configs()
        val target = all.firstOrNull { it.id == id } ?: return
        if (target.manualModels.any { it.equals(cleaned, ignoreCase = true) }) return
        val updated = target.copy(manualModels = target.manualModels + cleaned)
        persistConfigs(all.map { if (it.id == id) updated else it })
        bump()
    }

    // ------------------------------------------------------------------
    // Provider construction
    // ------------------------------------------------------------------

    /** Builds a real provider backed by the saved credential (not checked in).
     *  The protocol determines which adapter is used — auth headers, request
     *  shape, response parser and streaming all differ per wire protocol. */
    fun buildProvider(config: OpenAiCompatibleConfig): LlmProvider = when (config.protocol) {
        ApiProtocol.OPENAI_COMPATIBLE -> OpenAiProvider(
            transport = HttpUrlTransport(),
            credentials = credentials,
            apiBaseUrl = config.apiBaseUrl,
            providerId = config.id,
            displayName = config.displayName,
        )
        ApiProtocol.GEMINI_NATIVE -> GeminiProvider(
            transport = HttpUrlTransport(),
            credentials = credentials,
            apiBaseUrl = config.apiBaseUrl,
            providerId = config.id,
            displayName = config.displayName,
        )
        ApiProtocol.ANTHROPIC_NATIVE -> AnthropicProvider(
            transport = HttpUrlTransport(),
            credentials = credentials,
            apiBaseUrl = config.apiBaseUrl,
            providerId = config.id,
            displayName = config.displayName,
        )
    }

    /** Rebuilds the current provider list from saved configs. Wrapping into
     *  a [ai.osmo.conversation.ProviderRegistry] is the caller's job, so the
     *  provider layer never depends on the conversation layer. */
    fun currentProviders(): List<LlmProvider> = configs().map { buildProvider(it) }

    companion object {
        internal const val STORE_NAME = "Osmo_provider_configs"
        private const val CONFIGS_KEY = "configs"
        private const val SELECTED_CONFIG_KEY = "selectedConfigId"
        private const val SELECTED_MODEL_PROVIDER_KEY = "selectedModelProviderId"
        private const val SELECTED_MODEL_ID_KEY = "selectedModelId"
        private const val ID_FIELD = "id"
        private const val DISPLAY_NAME_FIELD = "displayName"
        private const val API_BASE_URL_FIELD = "apiBaseUrl"
        private const val PROTOCOL_FIELD = "protocol"
        private const val DEFAULT_MODEL_FIELD = "defaultModel"
        private const val MANUAL_MODELS_FIELD = "manualModels"

        const val DEFAULT_API_BASE_URL = "https://api.openai.com/v1"
        const val GEMINI_DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com"
        const val ANTHROPIC_DEFAULT_BASE_URL = "https://api.anthropic.com"

        /** Default base URL per protocol when the user leaves the field blank. */
        fun defaultBaseUrl(protocol: ApiProtocol): String = when (protocol) {
            ApiProtocol.OPENAI_COMPATIBLE -> DEFAULT_API_BASE_URL
            ApiProtocol.GEMINI_NATIVE -> GEMINI_DEFAULT_BASE_URL
            ApiProtocol.ANTHROPIC_NATIVE -> ANTHROPIC_DEFAULT_BASE_URL
        }

        /** URL slug from a display name, e.g. "My Local LLM" -> "my-local-llm". */
        fun normalizeId(rawName: String): String = rawName
            .trim()
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "provider" }
    }
}


