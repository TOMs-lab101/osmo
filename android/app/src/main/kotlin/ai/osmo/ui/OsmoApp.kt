package ai.osmo.ui

import ai.osmo.conversation.ConversationViewModel
import ai.osmo.data.Message
import ai.osmo.data.MessageRole
import ai.osmo.ui.components.OrthographicDotOrb
import ai.osmo.ui.theme.OsmoAppearance
import ai.osmo.ui.theme.OsmoTheme
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Stage1+2: mockup shell + chat wired to real ConversationViewModel/engine. */
@Composable
fun OsmoApp(
    conversationViewModel: ConversationViewModel,
    settingsViewModel: SettingsViewModel,
    history: ai.osmo.data.HistoryRepository? = null,
) {
    var appearance by remember { mutableStateOf(OsmoAppearance.BLACK) }
    var overlay by remember { mutableStateOf<String?>(null) } // settings|history|apps|plugins
    OsmoTheme(appearance) {
        when (overlay) {
            "settings" -> { BackHandler { overlay = null }
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    AppearanceRow(appearance) { appearance = it }
                    Box(Modifier.weight(1f)) {
                        SettingsScreen(settingsViewModel, onClose = { overlay = null },
                            onSelectModel = { conversationViewModel.selectModel(it); settingsViewModel.selectModel(it) })
                    }
                }; return@OsmoTheme }
            "history" -> { BackHandler { overlay = null }
                HistoryScreen(history = history, onClose = { overlay = null }); return@OsmoTheme }
            "apps" -> { BackHandler { overlay = null }
                AppsScreen(onAppChosen = { label ->
                    overlay = null; conversationViewModel.onDraftChange("Open $label"); conversationViewModel.sendMessage()
                }); return@OsmoTheme }
            "plugins" -> { BackHandler { overlay = null }
                Column { SectionHeader("Plugins", "Phone Control is real; others planned")
                    EmptyState("Phone Control: connected via Accessibility.\nOther plugins: Planned — not faked.") }
                return@OsmoTheme }
        }
        OsmoShell(
            chat = { openSidebar -> ChatScreen(conversationViewModel, settingsViewModel, openSidebar) },
            goals = { Column { SectionHeader("Goals", "Planned — no goal storage yet")
                EmptyState("Goals are Planned. No fake goals are shown.") } },
            feed = { Column { SectionHeader("Feed", "Planned — recommendations need interests/goals")
                EmptyState("Feed is Planned. Nothing is fabricated here.") } },
            approvals = { ApprovalsScreen(conversationViewModel) },
            camera = { Column { SectionHeader("Camera", "Live see-and-talk: Planned")
                EmptyState("Camera live vision is Planned.\nOSMO cannot see through the camera yet.") } },
            recents = conversationViewModel.uiState.messages.filter { it.role == MessageRole.USER }
                .map { it.text }.distinct().takeLast(12).reversed(),
            onRecent = { conversationViewModel.onDraftChange(it) },
            onNewChat = { conversationViewModel.onDraftChange("") },
            onSettings = { overlay = "settings" },
            onLibrary = { overlay = "history" },
            onProjects = { overlay = "history" },
            onScheduled = { overlay = "history" },
            onPlugins = { overlay = "plugins" },
            onImages = { overlay = "apps" },
            approvalsBadge = if (conversationViewModel.pendingApproval() != null) 1 else 0,
        )
    }
}

@Composable
private fun AppearanceRow(current: OsmoAppearance, onPick: (OsmoAppearance) -> Unit) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Appearance", color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(end = 8.dp, top = 8.dp))
        OsmoAppearance.entries.forEach { a ->
            val sel = a == current
            Text(a.name.lowercase().replaceFirstChar { it.uppercase() },
                color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onPick(a) }.padding(horizontal = 14.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun ApprovalsScreen(vm: ConversationViewModel) {
    Column {
        SectionHeader("Approvals", "Consequential actions wait for your permission")
        val pending = vm.pendingApproval()
        if (pending == null) EmptyState("No pending approvals.")
        else {
            Text("OSMO wants to: $pending", color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(horizontal = 20.dp))
            Row(Modifier.padding(20.dp)) {
                Button(onClick = { vm.onDraftChange("approve"); vm.sendMessage() }) { Text("Approve") }
                Spacer(Modifier.width(12.dp))
                OutlinedButton(onClick = { vm.onDraftChange("deny"); vm.sendMessage() }) { Text("Deny") }
            }
        }
    }
}

@Composable
private fun ChatScreen(vm: ConversationViewModel, settings: SettingsViewModel, openSidebar: () -> Unit) {
    val state = vm.uiState
    val settingsState by settings.uiState.collectAsState()
    var liveOpen by remember { mutableStateOf(false) }
    var attachOpen by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().imePadding()) {
        // Header mockup: panel icon | centered model pill | live waveform
        Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
            IconCircleBtn("panel", openSidebar)
            Box(Modifier.align(Alignment.Center)) {
                var menu by remember { mutableStateOf(false) }
                val label = vm.selectedModel?.identity?.modelId?.value ?: "No model"
                Row(Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(50))
                    .clickable { menu = true }.padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (vm.selectedModel != null) Box(Modifier.size(7.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface))
                    Text((if (vm.selectedModel != null) "  " else "") + label, color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    OsmoIcon("chevron", MaterialTheme.colorScheme.onSurfaceVariant, 16.dp)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    val models = settingsState.models.values.flatten()
                    if (models.isEmpty()) DropdownMenuItem(
                        text = { Text("No models — add a provider in Settings") }, onClick = { menu = false })
                    models.forEach { m ->
                        DropdownMenuItem(text = { Text(m.identity.modelId.value) }, onClick = {
                            vm.selectModel(m); settings.selectModel(m); menu = false })
                    }
                }
            }
            Box(Modifier.align(Alignment.CenterEnd)) { IconCircleBtn("waveform") { liveOpen = true } }
        }
        if (state.messages.isEmpty() && !state.isThinking) {
            Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp)) {
                Spacer(Modifier.weight(0.55f))
                Text("What can OSMO", color = MaterialTheme.colorScheme.onBackground, fontSize = 34.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally))
                Text("do for you?", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 34.sp,
                    fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally))
                Spacer(Modifier.weight(1f))
                listOf(Triple("play", "Search badminton in YouTube", "Search badminton in YouTube"),
                    Triple("draft", "Draft a WhatsApp message", "Open WhatsApp and draft a message"),
                    Triple("sparkle", "Explain recursion simply", "Explain recursion simply"),
                    Triple("shield", "What needs my approval?", "What needs my approval?")).forEach { (icon, label, prompt) ->
                    Row(Modifier.fillMaxWidth().clickable { vm.onDraftChange(prompt); vm.sendMessage() }
                        .padding(vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) {
                        OsmoIcon(icon, MaterialTheme.colorScheme.onSurfaceVariant, 21.dp)
                        Text(label, color = MaterialTheme.colorScheme.onBackground, fontSize = 17.sp,
                            fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 16.dp))
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                }
                Spacer(Modifier.height(10.dp))
            }
        } else ConversationArea(state.messages, state.isThinking, Modifier.weight(1f))
        if (state.timeline.isNotEmpty() || state.isThinking) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.isThinking) OrthographicDotOrb(size = 20.dp)
                    Text(if (state.isThinking) "  Thinking…" else "Last activity",
                        color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    if (state.isThinking) TextButton(onClick = vm::cancelActiveTurn) { Text("Stop") }
                }
                state.timeline.takeLast(5).forEach {
                    Text("› $it", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp) }
            }
        }
        Composer(state.draft, vm::onDraftChange, vm::sendMessage, state.isThinking, vm::cancelActiveTurn) { attachOpen = true }
    }
    if (attachOpen) AlertDialog(onDismissRequest = { attachOpen = false },
        title = { Text("Add to conversation") },
        text = { Text("Images / files: Planned — attachment pipeline not wired yet. Nothing is faked.") },
        confirmButton = { TextButton(onClick = { attachOpen = false }) { Text("OK") } })
    if (liveOpen) LiveSheet { liveOpen = false }
}

@Composable
private fun LiveSheet(onClose: () -> Unit) {
    // Honest planned live talk: sheet + waveform only, no fake hearing/speaking.
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable(onClick = onClose),
        contentAlignment = Alignment.BottomCenter) {
        Column(Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(30.dp))
            .background(Color(0xFF121316)).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Live talk — Planned", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Voice session is not wired yet. Use mic in Ask OSMO for voice input.",
                color = Color(0xFF9AA0A6), modifier = Modifier.padding(vertical = 12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("∿∿∿∿∿", color = Color.White, fontSize = 22.sp); Spacer(Modifier.width(24.dp))
                Box(Modifier.size(52.dp).clip(CircleShape).background(Color(0xFFE12D48)).clickable(onClick = onClose),
                    contentAlignment = Alignment.Center) { Text("✕", color = Color.White) }
            }
        }
    }
}

@Composable
private fun Composer(draft: String, onChange: (String) -> Unit, onSend: () -> Unit,
                     thinking: Boolean, onStop: () -> Unit, onAttach: () -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clip(shape)
        .background(MaterialTheme.colorScheme.surface)
        .border(1.dp, MaterialTheme.colorScheme.outline, shape).padding(6.dp),
        verticalAlignment = Alignment.Bottom) {
        IconCircleBtn("plus", onAttach)
        if (thinking) {
            Row(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                OrthographicDotOrb(size = 20.dp)
                Text("  Thinking", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            CircleBtn("■", onStop)
        } else {
            BasicTextField(draft, onChange, Modifier.weight(1f).heightIn(min = 44.dp, max = 140.dp).padding(10.dp),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { if (draft.isNotBlank()) onSend() }), maxLines = 4,
                decorationBox = { inner -> Box { if (draft.isEmpty())
                    Text("Ask OSMO…", color = MaterialTheme.colorScheme.onSurfaceVariant); inner() } })
            VoiceMicButton(onChange)
            Box(Modifier.size(44.dp).clip(CircleShape)
                .background(if (draft.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                .clickable(enabled = draft.isNotBlank(), onClick = onSend), contentAlignment = Alignment.Center) {
                OsmoIcon("arrow", MaterialTheme.colorScheme.onPrimary, 20.dp)
            }
        }
    }
}

@Composable
private fun ConversationArea(messages: List<Message>, thinking: Boolean, modifier: Modifier) {
    if (messages.isEmpty()) { Box(modifier.fillMaxWidth()); return }
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size, messages.lastOrNull()?.text, thinking) {
        if (messages.isNotEmpty()) listState.scrollToItem(messages.lastIndex, Int.MAX_VALUE)
    }
    LazyColumn(modifier.fillMaxWidth(), state = listState, verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(16.dp)) {
        items(messages, key = { it.id }, contentType = { it.role }) { MessageRow(it) }
        if (thinking) item { Row(verticalAlignment = Alignment.CenterVertically) {
            OrthographicDotOrb(size = 20.dp)
            Text("  Thinking…", color = MaterialTheme.colorScheme.onSurfaceVariant) } }
    }
}

@Composable
private fun MessageRow(message: Message) {
    val isUser = message.role == MessageRole.USER
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxW = if (maxWidth > 600.dp) 560.dp else maxWidth * 0.88f
        Column(Modifier.align(if (isUser) Alignment.CenterEnd else Alignment.CenterStart)
            .widthIn(max = maxW).clip(RoundedCornerShape(20.dp))
            .background(if (isUser) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
            .padding(horizontal = 16.dp, vertical = 12.dp)) {
            SelectionContainer { MessageBody(message.text) }
        }
    }
}

@Composable
private fun MessageBody(text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        messageSegments(text).forEach { segment ->
            when (segment) {
                is MessageSegment.Text -> Text(inlineCodeAnnotatedString(segment.text),
                    color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, lineHeight = 23.sp)
                is MessageSegment.Code -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface).padding(12.dp)) {
                    if (segment.language.isNotEmpty()) Text(segment.language.uppercase(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.sp, letterSpacing = 1.2.sp)
                    Text(segment.code, color = MaterialTheme.colorScheme.onSurface,
                        fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp)
                }
            }
        }
    }
}

@Composable
private fun VoiceMicButton(onText: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val listening = remember { mutableStateOf(false) }
    val voice = remember { VoiceInput(context) }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) voice.start(onText = onText, onError = { listening.value = false },
            onListening = { listening.value = it })
    }
    // Pixel motion while recording voice note (mockup), real speech recognition underneath.
    if (listening.value) {
        Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(8) { i -> Box(Modifier.padding(horizontal = 1.dp).size(4.dp)
                .background(if (i % 3 == 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)) }
        }
    }
    MicrophoneButton(
        state = when { !voice.isAvailable -> MicrophoneUiState.UNAVAILABLE
            listening.value -> MicrophoneUiState.LISTENING else -> MicrophoneUiState.READY },
        onClick = if (!voice.isAvailable) null else ({
            if (listening.value) { voice.stop(); listening.value = false }
            else launcher.launch(android.Manifest.permission.RECORD_AUDIO)
        }),
    )
}
