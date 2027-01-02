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

/**
 * Original mockup UI (assets/osmo-ui/index.html) in WebView, real backend
 * via restricted bridge. Compose UI kept as fallback (MainActivity).
 * Local assets only; external links open in browser; keys never to JS.
 */
class WebOsmoActivity : ComponentActivity() {
    private lateinit var webView: WebView
    private lateinit var conversation: ConversationViewModel
    private lateinit var settings: SettingsViewModel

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
        setContentView(webView)
        // Poll real state -> JS (streaming, approvals). Cheap 400ms.
        webView.post(object : Runnable {
            override fun run() { pushState(); webView.postDelayed(this, 400) }
        })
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
            .put("approval", conversation.pendingApproval() ?: JSONObject.NULL)
            .toString()
    }

    private fun pushState() {
        if (!::webView.isInitialized) return
        val json = JSONObject.quote(stateJson())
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

        @JavascriptInterface fun approve() = sendMessage("approve")
        @JavascriptInterface fun deny() = sendMessage("deny")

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

    override fun onDestroy() { webView.destroy(); super.onDestroy() }
}
