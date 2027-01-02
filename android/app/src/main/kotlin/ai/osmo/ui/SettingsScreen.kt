package ai.osmo.ui

import ai.osmo.provider.ApiProtocol
import ai.osmo.provider.ModelInfo
import ai.osmo.provider.ProviderRuntime
import ai.osmo.ui.theme.OsmoAppearance
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.URI

/**
 * Settings (mockup): account first, grouped sections, detail page per group.
 * Models & Providers: expandable catalog, paste-key/Add key/Get API key,
 * active keys (masked, never echoed), custom endpoint, local connect.
 * Wired to real SettingsViewModel/ProviderRuntime (Keystore credential store).
 * Groups without backend are labelled Planned with disabled controls — not faked.
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onClose: () -> Unit,
    onSelectModel: (ModelInfo) -> Unit = {},
    appearance: OsmoAppearance = OsmoAppearance.BLACK,
    onAppearance: (OsmoAppearance) -> Unit = {},
) {
    var page by remember { mutableStateOf<String?>(null) } // null = grouped list
    BackHandler(enabled = page != null) { page = null }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
        .statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { if (page != null) page = null else onClose() }) {
                Text("‹ Back", color = MaterialTheme.colorScheme.onBackground, fontSize = 15.sp)
            }
            Text(page ?: "Settings", color = MaterialTheme.colorScheme.onBackground,
                fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
        when (page) {
            null -> SettingsHome(viewModel) { page = it }
            "Models & Providers" -> ModelsPage(viewModel, onSelectModel)
            "Appearance" -> AppearancePage(appearance, onAppearance)
            "Permissions" -> PermissionsPage()
            "Account" -> AccountPage()
            "About" -> AboutPage()
            else -> PlannedPage(page!!)
        }
    }
}

private data class Group(val name: String, val sub: String, val status: String)

@Composable
private fun SettingsHome(vm: SettingsViewModel, open: (String) -> Unit) {
    val state by vm.uiState.collectAsState()
    val active = state.providers.firstOrNull { it.id == state.activeConfigId }
    val groups = listOf(
        "Account & AI" to listOf(
            Group("Account", "Not signed in · sign-in Planned", "Planned"),
            Group("Models & Providers",
                active?.let { "Active: ${it.displayName}" } ?: "No provider yet · add a key",
                if (active != null) "Implemented" else "Partial"),
            Group("Memory", "Stored context controls", "Planned"),
            Group("Plugins", "Phone Control real · others Planned", "Partial"),
            Group("Skills", "Behaviour packs", "Planned"),
        ),
        "App" to listOf(
            Group("General", "Language, streaming, haptics", "Planned"),
            Group("Appearance", "Black / White / System", "Implemented"),
            Group("Voice", "Input, language, spoken replies", "Planned"),
            Group("Notifications", "Approvals and task alerts", "Planned"),
        ),
        "Privacy & device" to listOf(
            Group("Privacy", "Data controls", "Planned"),
            Group("Approvals", "Consequential actions ask first", "Implemented"),
            Group("Permissions", "Accessibility, overlay, screenshot", "Implemented"),
            Group("Data", "Export and delete", "Planned"),
        ),
        "About" to listOf(Group("About", "OSMO · version 0.1.0", "Implemented")),
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        // Account first (mockup). No auth backend yet: honest Sign in / Planned, no fake identity.
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(22.dp))
            .clickable { open("Account") }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(OsmoTokens.Avatar),
                contentAlignment = Alignment.Center) {
                Text("AR", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            Column(Modifier.padding(start = 14.dp).weight(1f)) {
                Text("Sign in to OSMO", color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text("No account logged in · login Planned",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }
            StatusPill("Planned", false)
        }
        groups.forEach { (title, items) ->
            Text(title.uppercase(), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))) {
                items.forEachIndexed { i, g ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(start = 16.dp))
                    Row(Modifier.fillMaxWidth().clickable { open(g.name) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(g.name, color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text(g.sub, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        }
                        StatusPill(g.status, g.status == "Implemented")
                        Text("  ›", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 18.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun AccountPage() {
    Column(Modifier.padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(OsmoTokens.Avatar),
                contentAlignment = Alignment.Center) {
                Text("AR", color = Color.White, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.padding(start = 14.dp)) {
                Text("Not signed in", color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("Login / auth backend is Planned. No account, email or sync is faked.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(20.dp))
        Button(onClick = {}, enabled = false, shape = RoundedCornerShape(14.dp)) { Text("Sign in — Planned") }
    }
}

@Composable
private fun AppearancePage(current: OsmoAppearance, onPick: (OsmoAppearance) -> Unit) {
    Column(Modifier.padding(20.dp)) {
        Text("Theme", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OsmoAppearance.entries.forEach { a ->
                val sel = a == current
                val label = when (a) { OsmoAppearance.BLACK -> "Black"; OsmoAppearance.WHITE -> "White"; OsmoAppearance.SYSTEM -> "System" }
                Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(if (sel) 2.dp else 1.dp,
                        if (sel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                        RoundedCornerShape(18.dp))
                    .clickable { onPick(a) }.padding(14.dp)) {
                    Box(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(12.dp))
                        .background(when (a) {
                            OsmoAppearance.BLACK -> Color.Black
                            OsmoAppearance.WHITE -> Color.White
                            OsmoAppearance.SYSTEM -> Color(0xFF3A3F47)
                        }).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)))
                    Spacer(Modifier.height(10.dp))
                    Text(label, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                    Text(when (a) {
                        OsmoAppearance.BLACK -> "Always black"
                        OsmoAppearance.WHITE -> "Always white"
                        OsmoAppearance.SYSTEM -> "Follows device"
                    }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Choice applies immediately. Persistence across restarts: Partial (not yet stored).",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
    }
}

@Composable
private fun PlannedPage(name: String) {
    val notes = mapOf(
        "General" to "Language, streaming and haptics settings have no backend yet.",
        "Memory" to "Memory controls are Planned. Nothing is stored or shown as remembered.",
        "Voice" to "Live voice settings are Planned. Mic dictation in chat is real.",
        "Plugins" to "Phone Control (Accessibility) is real. Other plugins are Planned.",
        "Skills" to "Skill packs are Planned.",
        "Privacy" to "Privacy controls are Planned. API keys stay in the Keystore-backed store.",
        "Approvals" to "Implemented in chat: consequential actions wait for Approve/Deny. Per-app autonomy is Planned.",
        "Notifications" to "Notification settings are Planned.",
        "Data" to "Export/delete are Planned. Conversations live in Room on this device.",
    )
    Column(Modifier.padding(20.dp)) {
        StatusPill(if (name == "Approvals" || name == "Plugins") "Partial" else "Planned", false)
        Spacer(Modifier.height(14.dp))
        Text(notes[name] ?: "Planned — backend not built yet.",
            color = MaterialTheme.colorScheme.onBackground, fontSize = 15.sp)
        Spacer(Modifier.height(18.dp))
        // Disabled control: visible agreed row, honestly not functional yet.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$name enabled", color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f))
            Switch(checked = false, onCheckedChange = null, enabled = false)
        }
    }
}

@Composable
private fun AboutPage() {
    Column(Modifier.padding(20.dp)) {
        Text("OSMO", color = MaterialTheme.colorScheme.onBackground, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("AI phone operator · version 0.1.0 · Android 8 (API 26)+",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Text("Implemented: chat/providers, phone control with approvals, history. " +
            "Planned: login, Goals, Feed, camera vision, live voice, Wi-Fi/Bluetooth.",
            color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp)
    }
}

@Composable
private fun PermissionsPage() {
    val context = LocalContext.current
    var captureStatus by remember { mutableStateOf<String?>(null) }
    val consentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == android.app.Activity.RESULT_OK && data != null) {
            ai.osmo.control.ScreenCaptureService.start(context, result.resultCode, data)
            captureStatus = "Screenshot observation active."
        } else captureStatus = "Screenshot permission denied. Accessibility only."
    }
    val connected = ai.osmo.control.OsmoAccessibilityService.instance != null
    val enabled = ai.osmo.control.PermissionChecker.check(context).accessibility
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("Phone control", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold)
        Text(when {
            connected -> "Connected. OSMO can observe and operate, with approval for sensitive actions."
            enabled -> "Enabled in Settings but not connected (MIUI stopped it). Toggle off/on, exempt from battery optimization."
            else -> "Off. Enable OSMO in Accessibility settings."
        }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        if (!connected) TextButton(onClick = {
            context.startActivity(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }) { Text("Open Accessibility settings") }
        Spacer(Modifier.height(18.dp))
        Text("Floating assistant", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold)
        Row {
            TextButton(onClick = {
                if (android.provider.Settings.canDrawOverlays(context))
                    context.startService(Intent(context, ai.osmo.ui.FloatingAssistantService::class.java))
                else context.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text("Show floating OSMO") }
            TextButton(onClick = {
                context.stopService(Intent(context, ai.osmo.ui.FloatingAssistantService::class.java))
            }) { Text("Hide") }
        }
        Spacer(Modifier.height(18.dp))
        Text("Screen observation", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold)
        Text("Accessibility first. Screenshots are a fallback, permission each session.",
            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        Row {
            TextButton(onClick = {
                consentLauncher.launch(ai.osmo.control.ScreenCaptureConsent(context).consentIntent())
            }) { Text("Allow screenshot observation") }
            TextButton(onClick = {
                ai.osmo.control.ScreenCaptureService.stop(context)
                captureStatus = "Screenshot observation stopped."
            }) { Text("Stop") }
        }
        captureStatus?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp) }
    }
}

// ---------------------------------------------------------------------------
// Models & Providers
// ---------------------------------------------------------------------------

private data class CatalogProvider(
    val name: String, val baseUrl: String?, val keysUrl: String,
    val protocol: ApiProtocol = ApiProtocol.OPENAI_COMPATIBLE,
)

/** 46 providers from the mockup video. baseUrl null = endpoint not verified;
 *  key can still be saved only via Custom endpoint (never fake-connected). */
private val Catalog = listOf(
    CatalogProvider("OpenRouter", "https://openrouter.ai/api/v1", "https://openrouter.ai/keys"),
    CatalogProvider("Fireworks AI", "https://api.fireworks.ai/inference/v1", "https://fireworks.ai/account/api-keys"),
    CatalogProvider("Anthropic", null, "https://console.anthropic.com/settings/keys", ApiProtocol.ANTHROPIC_NATIVE),
    CatalogProvider("xAI", "https://api.x.ai/v1", "https://console.x.ai"),
    CatalogProvider("xAI Grok", "https://api.x.ai/v1", "https://console.x.ai"),
    CatalogProvider("DeepSeek", "https://api.deepseek.com", "https://platform.deepseek.com/api_keys"),
    CatalogProvider("MiniMax", null, "https://platform.minimax.io"),
    CatalogProvider("MiniMax China", null, "https://platform.minimaxi.com"),
    CatalogProvider("OpenCode Zen", null, "https://opencode.ai"),
    CatalogProvider("OpenCode Go", null, "https://opencode.ai"),
    CatalogProvider("NVIDIA NIM", "https://integrate.api.nvidia.com/v1", "https://build.nvidia.com"),
    CatalogProvider("Ollama Cloud", null, "https://ollama.com"),
    CatalogProvider("LM Studio", "http://127.0.0.1:1234/v1", "https://lmstudio.ai"),
    CatalogProvider("Xiaomi MiMo", null, "https://platform.xiaomimimo.com"),
    CatalogProvider("Arcee AI", null, "https://arcee.ai"),
    CatalogProvider("GMI Cloud", null, "https://gmicloud.ai"),
    CatalogProvider("Azure Foundry", null, "https://ai.azure.com"),
    CatalogProvider("Actual Computer", null, "https://actual.computer"),
    CatalogProvider("Alibaba Cloud", null, "https://dashscope.console.aliyun.com"),
    CatalogProvider("Alibaba Cloud (Intl)", null, "https://dashscope.console.aliyun.com"),
    CatalogProvider("Alibaba Cloud (US)", null, "https://dashscope.console.aliyun.com"),
    CatalogProvider("CommandCode", null, "https://commandcode.ai"),
    CatalogProvider("CommandCode Anthropic", null, "https://commandcode.ai", ApiProtocol.ANTHROPIC_NATIVE),
    CatalogProvider("DeepInfra", "https://api.deepinfra.com/v1/openai", "https://deepinfra.com/dash/api_keys"),
    CatalogProvider("Gemini", null, "https://aistudio.google.com/apikey", ApiProtocol.GEMINI_NATIVE),
    CatalogProvider("HuggingFace", "https://router.huggingface.co/v1", "https://huggingface.co/settings/tokens"),
    CatalogProvider("Kilo Code", null, "https://kilocode.ai"),
    CatalogProvider("Kimi", null, "https://platform.moonshot.ai"),
    CatalogProvider("Kimi China", null, "https://platform.moonshot.cn"),
    CatalogProvider("Meta Model API", null, "https://developers.meta.com"),
    CatalogProvider("Nebius", null, "https://nebius.com"),
    CatalogProvider("NovitaAI", null, "https://novita.ai"),
    CatalogProvider("OpenAI API", "https://api.openai.com/v1", "https://platform.openai.com/api-keys"),
    CatalogProvider("Qwen Cloud", null, "https://dashscope.console.aliyun.com"),
    CatalogProvider("Ramp Router", null, "https://ramp.com"),
    CatalogProvider("StepFun", null, "https://platform.stepfun.com"),
    CatalogProvider("Tencent TokenHub", null, "https://cloud.tencent.com"),
    CatalogProvider("Tencent TokenPlan", null, "https://cloud.tencent.com"),
    CatalogProvider("Upstage Solar", null, "https://console.upstage.ai"),
    CatalogProvider("Vercel AI Gateway", null, "https://vercel.com/dashboard"),
    CatalogProvider("Z.AI (GLM)", null, "https://z.ai"),
    CatalogProvider("Groq", "https://api.groq.com/openai/v1", "https://console.groq.com/keys"),
    CatalogProvider("Mistral", "https://api.mistral.ai/v1", "https://console.mistral.ai/api-keys"),
    CatalogProvider("Cerebras", "https://api.cerebras.ai/v1", "https://cloud.cerebras.ai"),
    CatalogProvider("Together AI", "https://api.together.xyz/v1", "https://api.together.ai/settings/api-keys"),
    CatalogProvider("GitHub Models", "https://models.github.ai/inference", "https://github.com/settings/tokens"),
)

@Composable
private fun ModelsPage(vm: SettingsViewModel, onSelectModel: (ModelInfo) -> Unit) {
    val state by vm.uiState.collectAsState()
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf<String?>(null) }
    var keyDrafts by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var showCustom by remember { mutableStateOf(false) }
    var showLocal by remember { mutableStateOf(false) }
    var localUrl by remember { mutableStateOf("http://127.0.0.1:11434/v1") }
    var localModel by remember { mutableStateOf("") }

    fun addCatalogKey(p: CatalogProvider) {
        val key = keyDrafts[p.name]?.trim().orEmpty()
        if (key.isBlank() || p.baseUrl == null) return
        // Existing config with same name: edit it (keeps id/models), else add.
        val existing = state.providers.firstOrNull { it.displayName.equals(p.name, true) }
        if (existing != null) vm.editProvider(existing.id) else vm.cancelEdit()
        vm.onProviderNameChange(p.name)
        vm.onProtocolChange(p.protocol)
        vm.onBaseUrlChange(p.baseUrl)
        vm.onApiKeyChange(key)
        vm.submitProvider() // saves to Keystore store, then real probe via runtime
        keyDrafts = keyDrafts - p.name
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            Text("Active keys", color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            val withKeys = state.providers.filter { state.credentialPresent[it.id] == true }
            if (withKeys.isEmpty()) Text("No keys saved yet. Expand a provider below and paste a key.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 8.dp))
            withKeys.forEach { cfg ->
                val status = state.connectionStatus[cfg.id]
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp)).padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(
                            if (status is ConnectionStatus.Ok) Color(0xFF34D399) else Color(0xFF9AA0A6)))
                        Text("  ${cfg.displayName}", color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (cfg.id == state.activeConfigId) StatusPill("Active", true)
                    }
                    Text("•••••••• saved in Keystore · " + when (status) {
                        is ConnectionStatus.Ok -> "Connected · ${status.discoveredCount} models"
                        is ConnectionStatus.Testing -> "Testing…"
                        is ConnectionStatus.Failed -> "Failed (${status.code}): ${status.detail}"
                        else -> "Not tested"
                    }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    Text(runCatching { URI(cfg.apiBaseUrl).host }.getOrNull() ?: cfg.apiBaseUrl,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    Row {
                        TextButton(onClick = { vm.selectActiveConfig(cfg.id) }) { Text("Use as active") }
                        TextButton(onClick = { vm.testConnection(cfg.id) }) { Text("Test") }
                        TextButton(onClick = { vm.clearCredential(cfg.id) }) { Text("Remove key") }
                        TextButton(onClick = { vm.removeProvider(cfg.id) }) {
                            Text("Remove", color = Color(0xFFF87171)) }
                    }
                    val models = state.models[cfg.id].orEmpty()
                    models.take(30).forEach { model ->
                        val sel = state.selectedModelId == model.identity
                        Text((if (sel) "● " else "○ ") + model.identity.modelId.value,
                            color = if (sel) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth().clickable {
                                vm.selectModel(model); onSelectModel(model); vm.selectActiveConfig(cfg.id)
                            }.padding(vertical = 5.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = state.manualDrafts[cfg.id] ?: "",
                            onValueChange = { vm.onManualDraftChange(cfg.id, it) },
                            label = { Text("Manual model id") }, singleLine = true,
                            modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { vm.submitManualModel(cfg.id) },
                            enabled = !state.manualDrafts[cfg.id].isNullOrBlank()) { Text("Add") }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { showLocal = !showLocal }, shape = RoundedCornerShape(14.dp)) {
                    Text("Connect local model") }
                OutlinedButton(onClick = { showCustom = !showCustom }, shape = RoundedCornerShape(14.dp)) {
                    Text("Custom endpoint") }
            }
            AnimatedVisibility(showLocal) {
                Column(Modifier.padding(top = 12.dp)) {
                    Text("Ollama / LM Studio / vLLM on this phone or LAN. No key needed for most local runtimes.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    OutlinedTextField(localUrl, { localUrl = it }, label = { Text("Endpoint URL") },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(localModel, { localModel = it }, label = { Text("Model id") },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(onClick = {
                        vm.cancelEdit(); vm.onProviderNameChange("Local model")
                        vm.onProtocolChange(ApiProtocol.OPENAI_COMPATIBLE)
                        vm.onBaseUrlChange(localUrl.trim()); vm.onDefaultModelChange(localModel.trim())
                        vm.onApiKeyChange(""); vm.submitProvider(); showLocal = false
                    }, enabled = localUrl.isNotBlank(), shape = RoundedCornerShape(14.dp)) {
                        Text("Test & connect") }
                }
            }
            AnimatedVisibility(showCustom) {
                Column(Modifier.padding(top = 12.dp)) {
                    Text("Advanced · Custom endpoint", color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.SemiBold)
                    state.formError?.let { Text(it, color = Color(0xFFF87171), fontSize = 13.sp) }
                    OutlinedTextField(state.nameText, vm::onProviderNameChange,
                        label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(state.baseUrlText, vm::onBaseUrlChange,
                        label = { Text("Endpoint URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ApiProtocol.entries.forEach { proto ->
                            val sel = state.protocol == proto
                            Text(proto.displayName, fontSize = 12.sp,
                                color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { vm.onProtocolChange(proto) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp))
                        }
                    }
                    OutlinedTextField(state.defaultModelText, vm::onDefaultModelChange,
                        label = { Text("Default model (optional)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(state.keyText, vm::onApiKeyChange, label = { Text("API key") },
                        singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth())
                    Button(onClick = { vm.submitProvider() }, enabled = state.nameText.isNotBlank(),
                        shape = RoundedCornerShape(14.dp)) { Text("Save & test") }
                }
            }
            Spacer(Modifier.height(18.dp))
            Text("Add key · all providers", color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            OutlinedTextField(query, { query = it }, label = { Text("Search providers") },
                singleLine = true, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        }
        items(Catalog.filter { query.isBlank() || it.name.contains(query, true) }, key = { it.name }) { p ->
            val configured = state.providers.any {
                it.displayName.equals(p.name, true) && state.credentialPresent[it.id] == true }
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))) {
                Row(Modifier.fillMaxWidth().clickable {
                    expanded = if (expanded == p.name) null else p.name
                }.padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(
                        if (configured) Color(0xFF34D399) else Color(0xFF3A3F47)))
                    Text("  ${p.name}", color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 15.sp, modifier = Modifier.weight(1f))
                    if (configured) StatusPill("Key saved", true)
                    Text(if (expanded == p.name) "  ▾" else "  ›",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AnimatedVisibility(expanded == p.name) {
                    Column(Modifier.padding(horizontal = 14.dp).padding(bottom = 14.dp)) {
                        if (p.baseUrl == null) Text(
                            "Endpoint not verified for this provider. Use Custom endpoint above with its official URL — OSMO will not fake a connection.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        else Text(p.baseUrl, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                        OutlinedTextField(value = keyDrafts[p.name] ?: "",
                            onValueChange = { keyDrafts = keyDrafts + (p.name to it) },
                            label = { Text("Paste ${p.name} key") }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = { addCatalogKey(p) },
                                enabled = p.baseUrl != null && !keyDrafts[p.name].isNullOrBlank(),
                                shape = RoundedCornerShape(12.dp)) { Text("Add key") }
                            TextButton(onClick = {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(p.keysUrl))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }) { Text("Get API key ↗") }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(28.dp)) }
    }
}
