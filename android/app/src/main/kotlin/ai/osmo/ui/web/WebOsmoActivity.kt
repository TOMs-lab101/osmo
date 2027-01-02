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
    private val pollRunnable = object : Runnable {
        override fun run() { if (polling) { pushState(); webView.postDelayed(this, 500) } }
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

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            @Suppress("DEPRECATION") settings.allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION") settings.allowUniversalAccessFromFileURLs = false
            settings.mediaPlaybackRequiresUserGesture = true
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    // Real approval card logic (small asset; index.html is
                    // the preserved mockup and stays untouched).
                    runCatching {
                        val js = assets.open("osmo-ui/approval.js").bufferedReader().readText()
                        view.evaluateJavascript(js, null)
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

    private fun stateJson(): String {
        val s = conversation.uiState
        val msgs = JSONArray()
        s.messages.forEach { m ->
            msgs.put(JSONObject().put("role", if (m.role == MessageRole.USER) "user" else "ai").put("text", m.text))
        }
        val sel = conversation.selectedModel
        return JSONObject()
            .put("type", "state")
            .put("streaming", s.isThinking)
            .put("aiState", if (s.isThinking) "working" else JSONObject.NULL)
            .put("messages", msgs)
            .put("model", sel?.identity?.modelId?.value ?: "No model")
            .put("provider", sel?.identity?.providerId?.value ?: "")
            .put("approval", conversation.pendingApprovalInfo()?.let { a ->
                JSONObject().put("id", a.id).put("title", a.description)
                    .put("remaining", a.remainingSteps).put("expiresInMs", ((a.expiresInMs + 4999) / 5000) * 5000)
            } ?: JSONObject.NULL)
            .toString()
    }

    private fun pushState() {
        if (!::webView.isInitialized) return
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
    override fun onDestroy() { polling = false; webView.destroy(); super.onDestroy() }
}
