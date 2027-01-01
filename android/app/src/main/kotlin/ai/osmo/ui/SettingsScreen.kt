package ai.osmo.ui

import ai.osmo.provider.ApiProtocol
import ai.osmo.provider.ModelInfo
import ai.osmo.provider.ProviderRuntime
import ai.osmo.ui.theme.InkPrimary
import ai.osmo.ui.theme.InkSecondary
import ai.osmo.ui.theme.OutlineDim
import ai.osmo.ui.theme.SpiritTeal
import ai.osmo.ui.theme.SurfaceGlass
import ai.osmo.ui.theme.SurfaceGlassHigh
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.URI

/**
 * Full-screen provider settings: registry management (add/remove providers),
 * credential save/clear (keys are never echoed back), real connection probes,
 * and model selection. Renders only information that actually came out of the
 * runtime/adapter.
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onClose: () -> Unit,
    onSelectModel: (ModelInfo) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val captureStatus = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    val consentLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val data = result.data
        if (result.resultCode == android.app.Activity.RESULT_OK && data != null) {
            ai.osmo.control.ScreenCaptureService.start(context, result.resultCode, data)
            captureStatus.value = "Screenshot observation active. Osmo uses it only when the accessibility view is not enough."
        } else {
            captureStatus.value = "Screenshot permission denied. Osmo will use accessibility observation only."
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF090D12),
                        MaterialTheme.colorScheme.background,
                        Color(0xFF080B0F),
                    ),
                ),
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // ------------------------------------------------------------------
        // Header
        // ------------------------------------------------------------------
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onClose) {
                Text("Back", color = SpiritTeal, fontSize = 15.sp)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                "Settings",
                color = InkPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        // ------------------------------------------------------------------
        // Scrollable body
        // ------------------------------------------------------------------
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            // --------------------------------------------------------------
            // Provider form (add or edit)
            // --------------------------------------------------------------
            SectionLabel("Permissions")
            val connected = ai.osmo.control.OsmoAccessibilityService.instance != null
            val enabledInSettings = ai.osmo.control.PermissionChecker.check(context).accessibility
            val accessibilityOn = connected
            Text(
                when {
                    connected -> "Phone control: connected. Osmo can observe and operate the screen, with approval for sensitive actions."
                    enabledInSettings -> "Phone control: enabled in Settings but not connected (Android/MIUI stopped the service). Toggle it off and on once, or exempt OSMO from battery optimization."
                    else -> "Phone control: off. Enable Osmo in Accessibility settings so it can observe and operate the screen."
                },
                color = InkSecondary, fontSize = 13.sp,
            )
            if (!accessibilityOn) {
                TextButton(onClick = {
                    context.startActivity(
                        android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }) { Text("Open Accessibility settings", color = SpiritTeal, fontSize = 13.sp) }
            }
            Spacer(Modifier.height(16.dp))

            SectionLabel("Floating assistant")
            Text(
                "A small Osmo bubble over other apps. Tap to return to Osmo, long-press to dismiss. Needs display-over-apps permission.",
                color = InkSecondary, fontSize = 13.sp,
            )
            Row {
                TextButton(onClick = {
                    if (android.provider.Settings.canDrawOverlays(context)) {
                        context.startService(android.content.Intent(context, ai.osmo.ui.FloatingAssistantService::class.java))
                    } else {
                        context.startActivity(
                            android.content.Intent(
                                android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:" + context.packageName),
                            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }) { Text("Show floating Osmo", color = SpiritTeal, fontSize = 13.sp) }
                TextButton(onClick = {
                    context.stopService(android.content.Intent(context, ai.osmo.ui.FloatingAssistantService::class.java))
                }) { Text("Hide", color = InkSecondary, fontSize = 13.sp) }
            }
            Spacer(Modifier.height(16.dp))

            SectionLabel("Screen observation")
            Text(
                "Accessibility first. Screenshots are a fallback and need your permission each session.",
                color = InkSecondary,
                fontSize = 13.sp,
            )
            Row {
                TextButton(onClick = {
                    val consent = ai.osmo.control.ScreenCaptureConsent(context)
                    consentLauncher.launch(consent.consentIntent())
                }) { Text("Allow screenshot observation", color = SpiritTeal, fontSize = 13.sp) }
                TextButton(onClick = {
                    ai.osmo.control.ScreenCaptureService.stop(context)
                    captureStatus.value = "Screenshot observation stopped."
                }) { Text("Stop", color = InkSecondary, fontSize = 13.sp) }
            }
            captureStatus.value?.let { status ->
                Text(status, color = InkSecondary, fontSize = 12.sp)
            }
            Spacer(Modifier.height(16.dp))

            val editing = state.editingProviderId
            SectionLabel(if (editing != null) "Edit provider" else "Add provider")
            if (editing == null) {
                SectionLabel("Quick add (known endpoints, bring your own key)")
                // Presets only fill name + base URL; pricing/free-tier is not claimed.
                for (preset in ai.osmo.routing.ProviderPresets.all) {
                    TextButton(onClick = { viewModel.applyPreset(preset) }) {
                        Text(preset.displayName, color = SpiritTeal, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            val formError = state.formError
            if (formError != null) {
                Text(
                    formError,
                    color = Color(0xFFF87171),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }

            OutlinedTextField(
                value = state.nameText,
                onValueChange = viewModel::onProviderNameChange,
                label = { Text("Provider name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            SectionLabel("API protocol")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (protocol in ApiProtocol.entries) {
                    val selected = state.protocol == protocol
                    Text(
                        text = protocol.displayName,
                        color = if (selected) Color(0xFF081018) else InkPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .background(
                                if (selected) SpiritTeal else SurfaceGlass,
                                RoundedCornerShape(10.dp),
                            )
                            .clickable { viewModel.onProtocolChange(protocol) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = state.baseUrlText,
                onValueChange = viewModel::onBaseUrlChange,
                label = { Text("API base URL") },
                placeholder = { Text(ProviderRuntime.defaultBaseUrl(state.protocol)) },
                supportingText = { Text("Leave blank to use the protocol's default endpoint.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = state.defaultModelText,
                onValueChange = viewModel::onDefaultModelChange,
                label = { Text("Default model (optional)") },
                supportingText = { Text("Pre-selected automatically when this provider is set active.") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = state.keyText,
                onValueChange = viewModel::onApiKeyChange,
                label = {
                    Text(
                        if (editing != null && state.credentialPresent[editing] == true) {
                            "API key (leave blank to keep current)"
                        } else {
                            "API key"
                        },
                    )
                },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = viewModel::submitProvider,
                    modifier = Modifier.weight(1f),
                    enabled = state.nameText.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(
                        if (editing != null) "Save changes" else "Save & Test",
                        fontSize = 15.sp,
                    )
                }
                if (editing != null) {
                    TextButton(onClick = viewModel::cancelEdit) {
                        Text("Cancel", color = InkSecondary, fontSize = 14.sp)
                    }
                }
            }

            // --------------------------------------------------------------
            // Saved providers
            // --------------------------------------------------------------
            Spacer(Modifier.height(24.dp))
            SectionLabel("Providers")
            if (state.providers.isEmpty()) {
                Text(
                    "No providers yet. Add an OpenAI-compatible provider above to get started.",
                    color = InkSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Start,
                )
            }
            for (config in state.providers) {
                ProviderCard(config = config, state = state, viewModel = viewModel, onSelectModel = onSelectModel)
                Spacer(Modifier.height(12.dp))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        color = InkSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun ProviderCard(
    config: ProviderRuntime.OpenAiCompatibleConfig,
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onSelectModel: (ai.osmo.provider.ModelInfo) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceGlass, RoundedCornerShape(14.dp))
            .padding(16.dp),
    ) {
        Text(
            config.displayName,
            color = InkPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
        val host = runCatching { URI(config.apiBaseUrl).host }.getOrNull() ?: config.apiBaseUrl
        Text(host, color = InkSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        Text(
            if (state.credentialPresent[config.id] == true) "Key saved" else "No key set",
            color = if (state.credentialPresent[config.id] == true) SpiritTeal else InkSecondary,
            fontSize = 12.sp,
        )

        val status = state.connectionStatus[config.id]
        Spacer(Modifier.height(4.dp))
        when (status) {
            is ConnectionStatus.Testing -> Text("Testing…", color = InkSecondary, fontSize = 12.sp)
            is ConnectionStatus.Ok -> Text(
                "Connected · ${status.discoveredCount} models found",
                color = SpiritTeal,
                fontSize = 12.sp,
            )
            is ConnectionStatus.Failed -> Text(
                "Connection failed (${status.code}): ${status.detail}",
                color = Color(0xFFF87171),
                fontSize = 12.sp,
            )
            null -> Text("Not tested", color = InkSecondary, fontSize = 12.sp)
            else -> Text("Not tested", color = InkSecondary, fontSize = 12.sp)
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TextButton(onClick = { viewModel.editProvider(config.id) }) {
                Text("Edit", color = SpiritTeal, fontSize = 12.sp)
            }
            TextButton(onClick = { viewModel.testConnection(config.id) }) {
                Text("Test connection", color = SpiritTeal, fontSize = 12.sp)
            }
            TextButton(onClick = { viewModel.loadModels(config.id) }) {
                Text("Load models", color = SpiritTeal, fontSize = 12.sp)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TextButton(onClick = { viewModel.clearCredential(config.id) }) {
                Text("Remove key", color = InkSecondary, fontSize = 12.sp)
            }
            TextButton(onClick = { viewModel.removeProvider(config.id) }) {
                Text("Remove provider", color = Color(0xFFF87171), fontSize = 12.sp)
            }
        }

        // --------------------------------------------------------------
        // Manual models
        // --------------------------------------------------------------
        Spacer(Modifier.height(4.dp))
        SectionLabel("Manual models")
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.manualDrafts[config.id] ?: "",
                onValueChange = { viewModel.onManualDraftChange(config.id, it) },
                label = { Text("Model id") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { viewModel.submitManualModel(config.id) },
                enabled = !state.manualDrafts[config.id].isNullOrBlank(),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Add", fontSize = 12.sp)
            }
        }

        // --------------------------------------------------------------
        // Models
        // --------------------------------------------------------------
        val models = state.models[config.id].orEmpty()
        if (models.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            SectionLabel("Models")
            for (model in models) {
                val manual = config.manualModels.any { it.equals(model.identity.modelId.value, ignoreCase = true) }
                val selected = state.selectedModelId == model.identity
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (selected) SurfaceGlassHigh else Color.Transparent,
                            RoundedCornerShape(10.dp),
                        )
                        .clickable {
                            viewModel.selectModel(model)
                            onSelectModel(model)
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            model.identity.modelId.value,
                            color = if (selected) SpiritTeal else InkPrimary,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        if (manual) {
                            Spacer(Modifier.width(6.dp))
                            Text("(manual)", color = InkSecondary, fontSize = 11.sp)
                        }
                    }
                    model.contextTokens?.let { tokens ->
                        Text(
                            "${tokens / 1000}k context",
                            color = InkSecondary,
                            fontSize = 11.sp,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}

