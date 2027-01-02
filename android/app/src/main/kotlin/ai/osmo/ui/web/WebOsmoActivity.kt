package ai.osmo.ui.web

import ai.osmo.OsmoApplication
import ai.osmo.conversation.ConversationViewModel
import ai.osmo.control.PhoneToolCatalog
import ai.osmo.data.MessageRole
import ai.osmo.provider.ModelIdentity
import ai.osmo.provider.ModelId
import ai.osmo.provider.ModelInfo
import ai.osmo.provider.ProviderId
import ai.osmo.ui.SettingsViewModel
import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.speech.tts.TextToSpeech
import android.media.projection.MediaProjectionManager
import android.content.Context
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import org.json.JSONArray
import org.json.JSONObject
import android.view.View
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import android.graphics.Color
import android.widget.FrameLayout

/**
 * Original mockup UI (assets/osmo-ui/index.html) in WebView, real backend
 * via restricted bridge. Compose UI kept as fallback (MainActivity).
 * Local assets only; external links open in browser; keys never to JS.
 */
class WebOsmoActivity : ComponentActivity() {
    private lateinit var webView: WebView
    private lateinit var conversation: ConversationViewModel
    private lateinit var settings: SettingsViewModel
    private var lastPushedState: String? = null
    private var polling = false
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var tts: TextToSpeech? = null
    private var voice: ai.osmo.ui.VoiceInput? = null
    @Volatile private var goalsJson: String = "[]"
    @Volatile private var recentsJson: String = "[]"
    @Volatile private var settingsJson: String = "{}"
    @Volatile private var memoriesJson: String = "[]"
    @Volatile private var convMetaJson: String = "{}"
    @Volatile private var conversationsJson: String = "[]"
    @Volatile private var tasksJson: String = "[]"
    @Volatile private var appsJson: String = "[]"
    @Volatile private var lastRefreshMs: Long = 0
    private val db get() = ai.osmo.data.OsmoDatabase.get(this)
    private val pollRunnable = object : Runnable {
        override fun run() { if (polling) { pushState(); webView.postDelayed(this, 150) } }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as OsmoApplication
        val factory = viewModelFactory {
            initializer { ConversationViewModel(providerRuntime = app.providerRuntime, tools = PhoneToolCatalog.createRegistry(), history = app.historyRepository) }
            initializer { SettingsViewModel(app.providerRuntime) }
        }
        conversation = obtain(ConversationViewModel::class.java, factory)
        settings = obtain(SettingsViewModel::class.java, factory)
        tts = TextToSpeech(this) { }
        lifecycleScope.launch(Dispatchers.IO) {
            goalsJson = db.preferences().get("goals_json") ?: "[]"
            settingsJson = db.preferences().get("settings_json") ?: "{}"
            memoriesJson = db.preferences().get("memories_json") ?: "[]"
            convMetaJson = db.preferences().get("conv_meta_json") ?: "{}"
            applyMemories()
            refreshLists()
            withContext(Dispatchers.Main) { lastPushedState = null; pushState() }
        }

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            @Suppress("DEPRECATION") settings.allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION") settings.allowUniversalAccessFromFileURLs = false
            settings.mediaPlaybackRequiresUserGesture = true
            webChromeClient = object : WebChromeClient() {
                override fun onPermissionRequest(request: PermissionRequest) {
                    runOnUiThread {
                        val want = request.resources.toList()
                        val camOk = ContextCompat.checkSelfPermission(this@WebOsmoActivity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                        val micOk = ContextCompat.checkSelfPermission(this@WebOsmoActivity, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                        val grant = want.filter {
                            (it == PermissionRequest.RESOURCE_VIDEO_CAPTURE && camOk) ||
                            (it == PermissionRequest.RESOURCE_AUDIO_CAPTURE && micOk)
                        }.toTypedArray()
                        if (grant.isNotEmpty()) request.grant(grant) else {
                            request.deny()
                            val perms = mutableListOf<String>()
                            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE in want && !camOk) perms += Manifest.permission.CAMERA
                            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE in want && !micOk) perms += Manifest.permission.RECORD_AUDIO
                            if (perms.isNotEmpty()) ActivityCompat.requestPermissions(this@WebOsmoActivity, perms.toTypedArray(), 43)
                        }
                    }
                }
                override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                    fileCallback?.onReceiveValue(null); fileCallback = callback
                    val intent = params.createIntent()
                    return try { startActivityForResult(intent, 44); true }
                    catch (e: Exception) { fileCallback = null; false }
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    // Real approval card logic (small asset; index.html is
                    // the preserved mockup and stays untouched).
                    for (asset in listOf("osmo-ui/approval.js", "osmo-ui/ai.js", "osmo-ui/real.js", "osmo-ui/mock.js")) {
                        runCatching {
                            val js = assets.open(asset).bufferedReader().readText()
                            view.evaluateJavascript(js, null)
                        }
                    }
                    lastPushedState = null; pushState()
                }
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val url = request.url.toString()
                    if (url.startsWith("file:///android_asset/osmo-ui/")) return false
                    if (url.startsWith("https://") || url.startsWith("http://")) {
                        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    }
                    return true
                }
            }
            addJavascriptInterface(Bridge(), "OsmoBridge")
            loadUrl("file:///android_asset/osmo-ui/index.html")
        }
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        webView.isFocusable = true
        webView.isFocusableInTouchMode = true
        webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        // targetSdk 36 enforces edge-to-edge: adjustResize alone no longer
        // shrinks the window, and padding a WebView does not shrink its
        // viewport. So: decorFits=false + pad a ROOT layout. The WebView
        // box then sits strictly between status bar and nav bar (gesture
        // or 3-button), and above the keyboard when IME is open.
        // bottom = max(nav, ime): IME inset already spans the nav area,
        // so max() avoids double padding. CSS safe-area vars stay 0.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(webView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT))
        }
        var kbOpen = false
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            val bottom = maxOf(bars.bottom, ime.bottom)
            v.setPadding(bars.left, bars.top, bars.right, bottom)
            val open = ime.bottom > bars.bottom
            if (open != kbOpen) {
                kbOpen = open
                webView.evaluateJavascript(
                    "window.__osmoKeyboard && window.__osmoKeyboard($open)", null)
            }
            WindowInsetsCompat.CONSUMED
        }
        setContentView(root)
        ViewCompat.requestApplyInsets(root)
        webView.requestFocus()
    }

    private fun <T : ViewModel> obtain(c: Class<T>, f: ViewModelProvider.Factory): T =
        ViewModelProvider(this, f).get(c)

    /** Catalog ids with a verified endpoint+adapter in this build. Others
     *  must use Custom endpoint; never fake-connected. */
    private val verifiedCatalog = mapOf(
        "openrouter" to Triple("OpenRouter", "https://openrouter.ai/api/v1", "OPENAI_COMPATIBLE"),
        "fireworks" to Triple("Fireworks AI", "https://api.fireworks.ai/inference/v1", "OPENAI_COMPATIBLE"),
        "anthropic" to Triple("Anthropic", "https://api.anthropic.com", "ANTHROPIC_NATIVE"),
        "deepseek" to Triple("DeepSeek", "https://api.deepseek.com", "OPENAI_COMPATIBLE"),
        "nvidia-nim" to Triple("NVIDIA NIM", "https://integrate.api.nvidia.com/v1", "OPENAI_COMPATIBLE"),
        "gemini" to Triple("Gemini", "https://generativelanguage.googleapis.com", "GEMINI_NATIVE"),
        "huggingface" to Triple("HuggingFace", "https://router.huggingface.co/v1", "OPENAI_COMPATIBLE"),
        "openai-api" to Triple("OpenAI API", "https://api.openai.com/v1", "OPENAI_COMPATIBLE"),
        "groq" to Triple("Groq", "https://api.groq.com/openai/v1", "OPENAI_COMPATIBLE"),
        "mistral" to Triple("Mistral AI", "https://api.mistral.ai/v1", "OPENAI_COMPATIBLE"),
        "xai" to Triple("xAI", "https://api.x.ai/v1", "OPENAI_COMPATIBLE"),
        "xai-grok" to Triple("xAI", "https://api.x.ai/v1", "OPENAI_COMPATIBLE"),
    )

    private fun applyMemories() {
        val arr = runCatching { JSONArray(memoriesJson) }.getOrDefault(JSONArray())
        val enabled = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optBoolean("on", true)) o.optString("t").takeIf { it.isNotBlank() }?.let { enabled += it }
        }
        val useMemory = runCatching { JSONObject(settingsJson).optBoolean("mem_use", true) }.getOrDefault(true)
        conversation.setUserMemories(if (useMemory) enabled else emptyList())
    }

    private fun permissionsJson(): JSONObject {
        val checker = ai.osmo.control.PermissionChecker.check(this)
        fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED
        val notifAccess = runCatching {
            val enabled = android.provider.Settings.Secure.getString(
                contentResolver, "enabled_notification_listeners") ?: ""
            enabled.contains(packageName)
        }.getOrDefault(false)
        return JSONObject()
            .put("accessibilityEnabled", checker.accessibility)
            .put("accessibilityConnected", ai.osmo.control.OsmoAccessibilityService.instance != null)
            .put("overlay", checker.overlay)
            .put("notifications", checker.notifications)
            .put("mic", granted(Manifest.permission.RECORD_AUDIO))
            .put("camera", granted(Manifest.permission.CAMERA))
            .put("location", granted(Manifest.permission.ACCESS_FINE_LOCATION) ||
                granted(Manifest.permission.ACCESS_COARSE_LOCATION))
            .put("notifAccess", notifAccess)
            .put("screenShare", ai.osmo.control.ScreenCaptureService.instance != null)
            .put("permissions", permissionsJson())
            .put("apps", runCatching { JSONArray(appsJson) }.getOrDefault(JSONArray()))
            .put("tasks", runCatching { JSONArray(tasksJson) }.getOrDefault(JSONArray()))
            .put("conversations", runCatching { JSONArray(conversationsJson) }.getOrDefault(JSONArray()))
            .put("activeConversation", conversation.activeHistoryId)
            .put("convMeta", runCatching { JSONObject(convMetaJson) }.getOrDefault(JSONObject()))
            .put("settings", runCatching { JSONObject(settingsJson) }.getOrDefault(JSONObject()))
            .put("memories", runCatching { JSONArray(memoriesJson) }.getOrDefault(JSONArray()))
    }

    /** Refresh conversations/tasks/apps from real storage (throttled). */
    private fun refreshLists() {
        val repo = ai.osmo.data.HistoryRepository(db)
        val fmt = java.text.SimpleDateFormat("dd MMM, HH:mm", java.util.Locale.US)
        val convs = JSONArray()
        val all = runCatching { kotlinx.coroutines.runBlocking { repo.conversations() } }
            .getOrDefault(emptyList())
        for (c in all) {
            val msgs = runCatching { kotlinx.coroutines.runBlocking { db.conversations().messages(c.id) } }.getOrNull()
            val firstUser = msgs?.firstOrNull { it.role == "USER" }?.text?.take(80)
            convs.put(JSONObject().put("id", c.id)
                .put("t", firstUser ?: "Conversation")
                .put("when", fmt.format(java.util.Date(c.updatedAt)))
                .put("n", msgs?.size ?: 0))
        }
        conversationsJson = convs.toString()
        val rec = JSONArray()
        for (i in 0 until minOf(convs.length(), 20)) {
            val c = convs.getJSONObject(i)
            rec.put(JSONObject().put("id", c.getString("id")).put("t", c.getString("t")))
        }
        recentsJson = rec.toString()
        val tasks = JSONArray()
        val runs = runCatching {
            kotlinx.coroutines.runBlocking { db.taskRuns().recent(50) }
        }.getOrDefault(emptyList())
        for (t in runs) tasks.put(JSONObject().put("id", t.id)
            .put("title", t.requestText.take(100)).put("status", t.status)
            .put("detail", t.detail ?: "").put("when", fmt.format(java.util.Date(t.startedAt))))
        tasksJson = tasks.toString()
        if (appsJson == "[]") {
            val apps = JSONArray()
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = runCatching {
                packageManager.queryIntentActivities(intent, 0)
            }.getOrDefault(emptyList())
            resolved.map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
                .distinctBy { it.second }.sortedBy { it.first.lowercase() }
                .forEach { (label, pkg) -> apps.put(JSONObject().put("name", label).put("pkg", pkg)) }
            appsJson = apps.toString()
        }
    }

    private fun providersJson(): JSONArray {
        val st = settings.uiState.value
        val arr = JSONArray()
        st.providers.forEach { cfg ->
            val status = when (val cs = st.connectionStatus[cfg.id]) {
                is ai.osmo.ui.ConnectionStatus.Ok -> "Connected · ${cs.discoveredCount} models"
                is ai.osmo.ui.ConnectionStatus.Testing -> "Testing…"
                is ai.osmo.ui.ConnectionStatus.Failed -> "Failed: ${cs.detail}"
                else -> if (st.credentialPresent[cfg.id] == true) "Key saved · not tested" else "No key"
            }
            val models = JSONArray()
            (st.models[cfg.id] ?: emptyList()).distinctBy { it.identity.modelId.value }.forEach { m ->
                models.put(JSONObject()
                    .put("id", m.identity.modelId.value)
                    .put("supportsTools", m.supportsTools ?: JSONObject.NULL)
                    .put("contextTokens", m.contextTokens ?: JSONObject.NULL))
            }
            arr.put(JSONObject()
                .put("id", cfg.id).put("name", cfg.displayName)
                .put("baseUrl", cfg.apiBaseUrl).put("protocol", cfg.protocol.name)
                .put("hasKey", st.credentialPresent[cfg.id] == true)
                .put("status", status)
                .put("active", st.activeConfigId == cfg.id)
                .put("defaultModel", cfg.defaultModel ?: JSONObject.NULL)
                .put("models", models))
        }
        return arr
    }

    private fun stateJson(): String {
        val s = conversation.uiState
        val msgs = JSONArray()
        s.messages.forEach { m ->
            msgs.put(JSONObject().put("role", if (m.role == MessageRole.USER) "user" else "ai").put("text", m.text))
        }
        val sel = conversation.selectedModel
        val timeline = JSONArray(); s.timeline.forEach { timeline.put(it) }
        val aiState = when {
            !s.isThinking -> JSONObject.NULL
            s.timeline.lastOrNull() == "Running tool" -> "tool"
            else -> "thinking"
        }
        return JSONObject()
            .put("type", "state")
            .put("streaming", s.isThinking)
            .put("aiState", aiState)
            .put("timeline", timeline)
            .put("messages", msgs)
            .put("model", sel?.identity?.modelId?.value ?: "No model")
            .put("provider", sel?.identity?.providerId?.value ?: "")
            .put("providers", providersJson())
            .put("verifiedCatalog", JSONArray(verifiedCatalog.keys.toList()))
            .put("goals", runCatching { JSONArray(goalsJson) }.getOrDefault(JSONArray()))
            .put("recents", runCatching { JSONArray(recentsJson) }.getOrDefault(JSONArray()))
            .put("screenShare", ai.osmo.control.ScreenCaptureService.instance != null)
            .put("permissions", permissionsJson())
            .put("apps", runCatching { JSONArray(appsJson) }.getOrDefault(JSONArray()))
            .put("tasks", runCatching { JSONArray(tasksJson) }.getOrDefault(JSONArray()))
            .put("conversations", runCatching { JSONArray(conversationsJson) }.getOrDefault(JSONArray()))
            .put("activeConversation", conversation.activeHistoryId)
            .put("convMeta", runCatching { JSONObject(convMetaJson) }.getOrDefault(JSONObject()))
            .put("settings", runCatching { JSONObject(settingsJson) }.getOrDefault(JSONObject()))
            .put("memories", runCatching { JSONArray(memoriesJson) }.getOrDefault(JSONArray()))
            .put("account", JSONObject.NULL)
            .put("approval", conversation.pendingApprovalInfo()?.let { a ->
                JSONObject().put("id", a.id).put("title", a.description)
                    .put("remaining", a.remainingSteps).put("expiresInMs", ((a.expiresInMs + 4999) / 5000) * 5000)
            } ?: JSONObject.NULL)
            .toString()
    }

    private fun pushState() {
        if (!::webView.isInitialized) return
        val now = System.currentTimeMillis()
        if (now - lastRefreshMs > 3000) {
            lastRefreshMs = now
            lifecycleScope.launch(Dispatchers.IO) {
                refreshLists()
                withContext(Dispatchers.Main) { pushState() }
            }
        }
        val state = stateJson()
        if (state == lastPushedState) return
        lastPushedState = state
        val json = JSONObject.quote(state)
        webView.evaluateJavascript("window.__osmoEvent && window.__osmoEvent($json)", null)
    }

    inner class Bridge {
        @JavascriptInterface fun getState(): String = stateJson()

        @JavascriptInterface fun sendMessage(text: String) {
            runOnUiThread {
                conversation.onDraftChange(text.take(8000))
                conversation.sendMessage()
                pushState()
            }
        }

        @JavascriptInterface fun stopGeneration() { runOnUiThread { conversation.cancelActiveTurn(); pushState() } }

        @JavascriptInterface fun selectModel(provider: String, model: String) {
            runOnUiThread {
                // Match real configured provider by id or display name; ignore planned.
                val cfg = settings.uiState.value.providers.firstOrNull {
                    it.id.equals(provider, true) || it.displayName.equals(provider, true)
                } ?: return@runOnUiThread
                val info = ModelInfo(ModelIdentity(ProviderId(cfg.id), ModelId(model)))
                conversation.selectModel(info); settings.selectModel(info); pushState()
            }
        }

        @JavascriptInterface fun getModels(): String {
            val arr = JSONArray()
            settings.uiState.value.models.forEach { (pid, models) ->
                models.forEach { arr.put(JSONObject().put("providerId", pid).put("modelId", it.identity.modelId.value)) }
            }
            return arr.toString()
        }

        @JavascriptInterface fun saveProviderKey(providerId: String, key: String) {
            // Key goes straight into existing SettingsViewModel -> ProviderRuntime
            // -> Keystore credential store. Never returned/logged.
            runOnUiThread {
                val existing = settings.uiState.value.providers.firstOrNull { it.id == providerId }
                if (existing != null) {
                    settings.editProvider(providerId)
                } else {
                    // Unknown catalog provider: cannot fake endpoint; user uses
                    // Custom endpoint / Compose Settings to add with real URL.
                    webView.evaluateJavascript(
                        "window.__osmoEvent && window.__osmoEvent({type:'toast',text:'Add this provider with its endpoint first, then save key'})", null)
                    return@runOnUiThread
                }
                settings.onApiKeyChange(key)
                settings.submitProvider()
                pushState()
            }
        }


        /** Runs [block] on UI thread and returns its result to JS (honest toast). */
        private fun uiSync(block: () -> String): String {
            var result = "error:timeout"
            val latch = java.util.concurrent.CountDownLatch(1)
            runOnUiThread { try { result = block() } catch (e: Exception) { result = "error:" + (e.message ?: "failed") } finally { latch.countDown() } }
            latch.await(10, java.util.concurrent.TimeUnit.SECONDS)
            return result
        }

        private fun submitForm(name: String, url: String, protocolName: String, model: String, key: String, existingId: String?): String {
            val protocol = runCatching { ai.osmo.provider.ApiProtocol.valueOf(protocolName) }
                .getOrDefault(ai.osmo.provider.ApiProtocol.OPENAI_COMPATIBLE)
            if (existingId != null) settings.editProvider(existingId)
            else { settings.cancelEdit() }
            settings.onProviderNameChange(name)
            settings.onBaseUrlChange(url)
            settings.onProtocolChange(protocol)
            settings.onDefaultModelChange(model)
            settings.onApiKeyChange(key)
            settings.submitProvider()
            val err = settings.uiState.value.formError
            if (err != null) return "error:$err"
            val cfg = settings.uiState.value.providers.firstOrNull {
                it.displayName.equals(name, true) || it.id == existingId
            } ?: return "error:Provider was not saved"
            if (model.isNotBlank()) {
                settings.onManualDraftChange(cfg.id, model); settings.submitManualModel(cfg.id)
            }
            settings.testConnection(cfg.id)
            lastPushedState = null; pushState()
            return "ok:${cfg.id}"
        }

        @JavascriptInterface fun addCatalogKey(catalogId: String, key: String): String {
            val v = verifiedCatalog[catalogId]
                ?: return "error:No verified endpoint for this provider yet — use Custom endpoint with its real URL"
            if (key.isBlank()) return "error:Paste a key first"
            return uiSync {
                val existing = settings.uiState.value.providers.firstOrNull {
                    it.displayName.equals(v.first, true)
                }
                submitForm(v.first, existing?.apiBaseUrl ?: v.second, v.third,
                    existing?.defaultModel ?: "", key, existing?.id)
            }
        }

        @JavascriptInterface fun saveEndpoint(existingId: String, name: String, url: String, mode: String, model: String, key: String): String {
            if (name.isBlank() || url.isBlank()) return "error:Name and endpoint URL are required"
            val protocol = if (mode.contains("Anthropic", true)) "ANTHROPIC_NATIVE"
                else if (mode.contains("Gemini", true)) "GEMINI_NATIVE" else "OPENAI_COMPATIBLE"
            return uiSync {
                val existing = settings.uiState.value.providers.firstOrNull { it.id == existingId }
                submitForm(name, url, protocol, model, key, existing?.id)
            }
        }

        @JavascriptInterface fun testProvider(providerId: String): String = uiSync {
            if (settings.uiState.value.providers.none { it.id == providerId }) "error:Provider not found"
            else { settings.testConnection(providerId); lastPushedState = null; pushState(); "ok:testing" }
        }

        @JavascriptInterface fun removeKey(providerId: String): String = uiSync {
            if (settings.uiState.value.providers.none { it.id == providerId }) "error:Provider not found"
            else { settings.clearCredential(providerId); lastPushedState = null; pushState(); "ok:removed" }
        }

        @JavascriptInterface fun approve(id: Long) = decide(id, true)
        @JavascriptInterface fun deny(id: Long) = decide(id, false)
        private fun decide(id: Long, ok: Boolean) {
            runOnUiThread {
                if (!conversation.decideApproval(id, ok)) {
                    webView.evaluateJavascript(
                        "window.__osmoEvent && window.__osmoEvent({type:'toast',text:'That approval is no longer pending (expired, replaced, or interrupted). Nothing was run.'})", null)
                }
                lastPushedState = null; pushState()
            }
        }

        @JavascriptInterface fun requestMic() {
            runOnUiThread {
                if (ContextCompat.checkSelfPermission(this@WebOsmoActivity, Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(this@WebOsmoActivity, arrayOf(Manifest.permission.RECORD_AUDIO), 41)
                }
            }
        }

        @JavascriptInterface fun requestCamera() {
            runOnUiThread {
                if (ContextCompat.checkSelfPermission(this@WebOsmoActivity, Manifest.permission.CAMERA)
                    != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(this@WebOsmoActivity, arrayOf(Manifest.permission.CAMERA), 42)
                }
            }
        }

        @JavascriptInterface fun sendWithImage(text: String, base64: String, mime: String) {
            runOnUiThread {
                conversation.attachImage(base64.take(6_000_000), mime)
                conversation.onDraftChange(text.ifBlank { "What is in this image?" }.take(8000))
                conversation.sendMessage(); pushState()
            }
        }
        private fun saveGoals(arr: JSONArray): String {
            goalsJson = arr.toString()
            lifecycleScope.launch(Dispatchers.IO) {
                db.preferences().put(ai.osmo.data.PreferenceEntity("goals_json", goalsJson))
            }
            lastPushedState = null; pushState(); return "ok:saved"
        }
        @JavascriptInterface fun saveGoalsJson(json: String): String = uiSync {
            val arr = runCatching { JSONArray(json) }.getOrNull() ?: return@uiSync "error:Invalid goals"
            saveGoals(arr)
        }
        @JavascriptInterface fun startListening(mode: String) {
            runOnUiThread {
                if (ContextCompat.checkSelfPermission(this@WebOsmoActivity, Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                    ActivityCompat.requestPermissions(this@WebOsmoActivity, arrayOf(Manifest.permission.RECORD_AUDIO), 41)
                    toastJs("Microphone permission needed — allow it, then tap again"); return@runOnUiThread
                }
                if (voice == null) voice = ai.osmo.ui.VoiceInput(this@WebOsmoActivity)
                val v = voice!!
                if (!v.isAvailable) { toastJs("Speech recognition is not available on this device"); return@runOnUiThread }
                v.start(
                    onText = { t -> voiceEvent(mode, "final", t) },
                    onError = { e -> voiceEvent(mode, "error", e) },
                    onListening = { on -> voiceEvent(mode, if (on) "listening" else "idle", "") },
                    onPartial = { t -> voiceEvent(mode, "partial", t) },
                )
            }
        }
        @JavascriptInterface fun stopListening() { runOnUiThread { voice?.stop() } }
        @JavascriptInterface fun speak(text: String) {
            runOnUiThread { tts?.speak(text.take(1000), TextToSpeech.QUEUE_FLUSH, null, "osmo") }
        }
        @JavascriptInterface fun stopSpeaking() { runOnUiThread { tts?.stop() } }
        @JavascriptInterface fun startScreenShare() {
            runOnUiThread {
                val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                @Suppress("DEPRECATION") startActivityForResult(mgr.createScreenCaptureIntent(), 45)
            }
        }
        @JavascriptInterface fun stopScreenShare() {
            runOnUiThread {
                ai.osmo.control.ScreenCaptureService.stop(this@WebOsmoActivity)
                lastPushedState = null; pushState(); toastJs("Screen sharing stopped")
            }
        }
        private fun toastJs(text: String) {
            webView.evaluateJavascript("window.__osmoEvent && window.__osmoEvent({type:'toast',text:" + JSONObject.quote(text) + "})", null)
        }
        private fun voiceEvent(mode: String, kind: String, text: String) {
            runOnUiThread {
                val ev = JSONObject().put("type", "voice").put("mode", mode).put("kind", kind).put("text", text)
                webView.evaluateJavascript("window.__osmoEvent && window.__osmoEvent(" + JSONObject.quote(ev.toString()) + ")", null)
            }
        }
        private fun savePref(key: String, value: String): String {
            lifecycleScope.launch(Dispatchers.IO) {
                db.preferences().put(ai.osmo.data.PreferenceEntity(key, value))
            }
            lastPushedState = null; pushState(); return "ok:saved"
        }
        @JavascriptInterface fun saveSettingsJson(json: String): String = uiSync {
            runCatching { JSONObject(json) }.getOrNull() ?: return@uiSync "error:Invalid settings"
            settingsJson = json; applyMemories(); savePref("settings_json", json)
        }
        @JavascriptInterface fun saveMemoriesJson(json: String): String = uiSync {
            runCatching { JSONArray(json) }.getOrNull() ?: return@uiSync "error:Invalid memories"
            memoriesJson = json; applyMemories(); savePref("memories_json", json)
        }
        @JavascriptInterface fun saveConvMetaJson(json: String): String = uiSync {
            runCatching { JSONObject(json) }.getOrNull() ?: return@uiSync "error:Invalid meta"
            convMetaJson = json; savePref("conv_meta_json", json)
        }
        @JavascriptInterface fun newConversation() {
            runOnUiThread { conversation.newConversation(); lastPushedState = null; pushState() }
        }
        @JavascriptInterface fun openConversation(id: String) {
            runOnUiThread { conversation.openConversation(id); lastPushedState = null; pushState() }
        }
        @JavascriptInterface fun deleteConversation(id: String) {
            runOnUiThread {
                conversation.deleteConversation(id)
                lifecycleScope.launch(Dispatchers.IO) {
                    refreshLists(); withContext(Dispatchers.Main) { lastPushedState = null; pushState() }
                }
            }
        }
        @JavascriptInterface fun eraseAllData(): String = uiSync {
            lifecycleScope.launch(Dispatchers.IO) {
                val repo = ai.osmo.data.HistoryRepository(db)
                repo.conversations().forEach { repo.deleteConversation(it.id) }
                db.preferences().put(ai.osmo.data.PreferenceEntity("goals_json", "[]"))
                db.preferences().put(ai.osmo.data.PreferenceEntity("memories_json", "[]"))
                goalsJson = "[]"; memoriesJson = "[]"; applyMemories(); refreshLists()
                withContext(Dispatchers.Main) {
                    conversation.newConversation(); lastPushedState = null; pushState()
                }
            }
            "ok:erased"
        }
        @JavascriptInterface fun launchApp(pkg: String): String = uiSync {
            val intent = packageManager.getLaunchIntentForPackage(pkg)
                ?: return@uiSync "error:App cannot be launched"
            startActivity(intent); "ok:launched"
        }
        @JavascriptInterface fun openPermission(kind: String) {
            runOnUiThread {
                when (kind) {
                    "accessibility" -> runCatching {
                        startActivity(ai.osmo.control.PermissionChecker.accessibilitySettingsIntent()) }
                    "overlay" -> runCatching {
                        startActivity(ai.osmo.control.PermissionChecker.overlaySettingsIntent(this@WebOsmoActivity)) }
                    "notifAccess" -> runCatching { startActivity(
                        Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    "screenShare" -> if (ai.osmo.control.ScreenCaptureService.instance != null)
                        stopScreenShare() else startScreenShare()
                    "mic" -> requestMic()
                    "camera" -> requestCamera()
                    "notifications" -> if (android.os.Build.VERSION.SDK_INT >= 33)
                        ActivityCompat.requestPermissions(this@WebOsmoActivity,
                            arrayOf(Manifest.permission.POST_NOTIFICATIONS), 46)
                        else toastJs("Notifications are allowed on this Android version")
                    "location" -> ActivityCompat.requestPermissions(this@WebOsmoActivity,
                        arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 47)
                    else -> toastJs("Unknown permission")
                }
                lastPushedState = null
                webView.postDelayed({ pushState() }, 800)
            }
        }
        @JavascriptInterface fun openComposeFallback() {
            runOnUiThread { startActivity(Intent(this@WebOsmoActivity, ai.osmo.MainActivity::class.java)) }
        }
    }

    override fun onResume() {
        super.onResume(); polling = true
        if (::webView.isInitialized) { webView.onResume(); webView.post(pollRunnable) }
    }
    override fun onPause() {
        polling = false
        if (::webView.isInitialized) { webView.removeCallbacks(pollRunnable); webView.onPause() }
        super.onPause()
    }
    @Deprecated("file chooser + projection")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            44 -> {
                val uris = if (resultCode == RESULT_OK && data != null) {
                    val clip = data.clipData
                    if (clip != null) Array(clip.itemCount) { clip.getItemAt(it).uri }
                    else data.data?.let { arrayOf(it) }
                } else null
                fileCallback?.onReceiveValue(uris); fileCallback = null
            }
            45 -> {
                if (resultCode == RESULT_OK && data != null) {
                    ai.osmo.control.ScreenCaptureService.start(this, resultCode, data)
                    lastPushedState = null; pushState()
                }
            }
        }
    }
    override fun onDestroy() { polling = false; voice?.destroy(); tts?.shutdown(); webView.destroy(); super.onDestroy() }
}
