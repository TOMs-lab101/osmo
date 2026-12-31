package ai.osmo.ui

import ai.osmo.conversation.ConversationViewModel
import ai.osmo.data.Message
import ai.osmo.data.MessageRole
import ai.osmo.ui.spirit.OsmoSpirit
import ai.osmo.ui.theme.OsmoTheme
import ai.osmo.ui.theme.OutlineDim
import ai.osmo.ui.theme.SpiritTeal
import ai.osmo.ui.theme.SurfaceGlass
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.material.icons.Icons.Default
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler

@Composable
fun OsmoApp(
    conversationViewModel: ConversationViewModel,
    settingsViewModel: SettingsViewModel,
    history: ai.osmo.data.HistoryRepository? = null,
) {
    OsmoTheme {
        OsmoShell(
            home = { OsmoScreen(conversationViewModel, settingsViewModel, history) },
            tasks = {
                Column {
                    SectionHeader("Tasks", "Running, completed and failed tasks")
                    HistoryScreen(history = history, onClose = {})
                }
            },
            apps = {
                AppsScreen(onAppChosen = { label ->
                    conversationViewModel.onDraftChange("Open $label")
                    conversationViewModel.sendMessage()
                })
            },
            approvals = {
                Column {
                    SectionHeader("Approvals", "Consequential actions wait for your permission")
                    val pending = conversationViewModel.pendingApproval()
                    if (pending == null) {
                        EmptyState("No pending approvals.")
                    } else {
                        Text(
                            "OSMO wants to: $pending",
                            color = OsmoTokens.TextPrimary,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                        Row(Modifier.padding(20.dp)) {
                            Button(onClick = {
                                conversationViewModel.onDraftChange("approve")
                                conversationViewModel.sendMessage()
                            }) { Text("Approve") }
                            Spacer(Modifier.width(12.dp))
                            Button(onClick = {
                                conversationViewModel.onDraftChange("deny")
                                conversationViewModel.sendMessage()
                            }) { Text("Deny") }
                        }
                    }
                }
            },
            settings = {
                SettingsScreen(
                    viewModel = settingsViewModel,
                    onClose = {},
                    onSelectModel = conversationViewModel::selectModel,
                )
            },
        )
    }
}

@Composable
private fun OsmoScreen(
    conversationViewModel: ConversationViewModel,
    settingsViewModel: SettingsViewModel,
    history: ai.osmo.data.HistoryRepository? = null,
) {
    val state = conversationViewModel.uiState
    val showSettings = remember { mutableStateOf(false) }
    val showHistory = remember { mutableStateOf(false) }
    if (showHistory.value) {
        BackHandler { showHistory.value = false }
        HistoryScreen(history = history, onClose = { showHistory.value = false })
        return
    }

    // Full-screen switch: when Settings is open it is the only thing composed,
    // so nothing of the conversation leaks through. System back (and the
    // back gesture) close Settings via this handler.
    if (showSettings.value) {
        BackHandler { showSettings.value = false }
        SettingsScreen(
            viewModel = settingsViewModel,
            onClose = { showSettings.value = false },
            onSelectModel = conversationViewModel::selectModel,
        )
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF090D12), MaterialTheme.colorScheme.background, Color(0xFF080B0F)),
                ),
            )
            .statusBarsPadding()
            .imePadding(),
    ) {
        ConversationHeader(
            modelLabel = conversationViewModel.selectedModel?.identity?.modelId?.value,
            onSettingsClick = { showSettings.value = true },
            onHistoryClick = { showHistory.value = true },
        )
        ConversationArea(state.messages, Modifier.weight(1f))
        if (state.timeline.isNotEmpty() || state.isThinking) {
            AgentActivityCard(
                isWorking = state.isThinking,
                lines = state.timeline.takeLast(5),
                onStop = conversationViewModel::cancelActiveTurn,
            )
        }
        if (state.messages.isEmpty() && !state.isThinking) {
            QuickTaskChips(onPick = conversationViewModel::onDraftChange)
        }
        InputBar(
            draft = state.draft,
            onDraftChange = conversationViewModel::onDraftChange,
            onSend = conversationViewModel::sendMessage,
        )
        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun ConversationHeader(modelLabel: String?, onSettingsClick: () -> Unit, onHistoryClick: () -> Unit = {}) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = "Osmo",
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                letterSpacing = 3.2.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = modelLabel?.let { "PHONE OPERATOR · $it" } ?: "PHONE OPERATOR · NO MODEL SELECTED",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 9.sp,
                letterSpacing = 1.8.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Spacer(Modifier.weight(1f))
        Button(onClick = onHistoryClick) { Text("History", color = MaterialTheme.colorScheme.onSurface) }
        Spacer(Modifier.width(8.dp))
        Button(onClick = onSettingsClick) {
            Text(
                text = "Settings",
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun ConversationArea(messages: List<Message>, modifier: Modifier = Modifier) {
    if (messages.isEmpty()) {
        EmptyConversation(modifier)
        return
    }

    val listState = rememberLazyListState()
    val lastMessage = messages.lastOrNull()
    LaunchedEffect(lastMessage?.id, lastMessage?.text) {
        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        // Follow new/streaming content only when the reader is already near the end.
        if (lastVisible >= messages.lastIndex - 1 || lastVisible < 0) {
            listState.scrollToItem(messages.lastIndex, Int.MAX_VALUE)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        state = listState,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 20.dp),
    ) {
        items(messages, key = { it.id }, contentType = { it.role }) { message ->
            MessageRow(message)
        }
    }
}

@Composable
private fun EmptyConversation(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        OsmoSpirit(modifier = Modifier.size(width = 76.dp, height = 94.dp), animated = false)
        Spacer(Modifier.height(18.dp))
        Text(
            text = "Give Osmo a task.",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Osmo observes your screen, acts step by step, and verifies each action. Sensitive actions ask for your approval first.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        )
    }
}

@Composable
private fun MessageRow(message: Message) {
    when (message.role) {
        MessageRole.USER -> MessageBubble(message, isUser = true)
        MessageRole.AGENT -> MessageBubble(message, isUser = false)
        MessageRole.SYSTEM -> SystemNotice(message)
    }
}

@Composable
private fun MessageBubble(message: Message, isUser: Boolean) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxBubbleWidth = if (maxWidth > 600.dp) 560.dp else maxWidth * 0.9f
        val shape = if (isUser) {
            RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
        } else {
            RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
        }
        Column(
            modifier = Modifier
                .align(if (isUser) Alignment.CenterEnd else Alignment.CenterStart)
                .widthIn(max = maxBubbleWidth)
                .clip(shape)
                .background(if (isUser) Color(0xFF18322F) else SurfaceGlass.copy(alpha = 0.92f))
                .border(1.dp, if (isUser) SpiritTeal.copy(alpha = 0.16f) else OutlineDim.copy(alpha = 0.72f), shape)
                .padding(horizontal = 16.dp, vertical = 13.dp),
        ) {
            Text(
                text = if (isUser) "YOU" else "Osmo",
                color = if (isUser) SpiritTeal.copy(alpha = 0.92f) else MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 9.sp,
                letterSpacing = 1.7.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(7.dp))
            SelectionContainer { MessageBody(message.text) }
        }
    }
}

@Composable
private fun SystemNotice(message: Message) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF111920))
            .border(1.dp, SpiritTeal.copy(alpha = 0.20f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 4.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(SpiritTeal.copy(alpha = 0.8f)),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                text = "NOTICE",
                color = SpiritTeal.copy(alpha = 0.88f),
                fontSize = 9.sp,
                letterSpacing = 1.7.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(5.dp))
            SelectionContainer { MessageBody(message.text) }
        }
    }
}

@Composable
private fun MessageBody(text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        messageSegments(text).forEach { segment ->
            when (segment) {
                is MessageSegment.Text -> Text(
                    text = inlineCodeAnnotatedString(segment.text),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    lineHeight = 23.sp,
                )
                is MessageSegment.Code -> CodeBlock(segment)
            }
        }
    }
}

@Composable
private fun CodeBlock(block: MessageSegment.Code) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0A1015))
            .border(1.dp, OutlineDim.copy(alpha = 0.68f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (block.language.isNotEmpty()) {
            Text(
                text = block.language.uppercase(),
                color = SpiritTeal.copy(alpha = 0.78f),
                fontSize = 9.sp,
                letterSpacing = 1.2.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Text(
            text = block.code,
            color = Color(0xFFD1E4E1),
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
    }
}

@Composable
private fun InputBar(
    draft: String,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    val canSend = draft.isNotBlank()
    val shape = RoundedCornerShape(25.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(shape)
            .background(Color(0xFF131B22).copy(alpha = 0.98f))
            .border(1.dp, OutlineDim, shape)
            .padding(start = 14.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        BasicTextField(
            value = draft,
            onValueChange = onDraftChange,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp, max = 160.dp)
                .padding(vertical = 13.dp),
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                lineHeight = 21.sp,
            ),
            cursorBrush = SolidColor(SpiritTeal),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Send,
            ),
            keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
            maxLines = 4,
            decorationBox = { innerTextField -> Box {
                if (draft.isEmpty()) {
                    Text(
                        text = "Message Osmo",
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.82f),
                        fontSize = 15.sp,
                    )
                }
                innerTextField()
            }},
        )
        VoiceMicButton(onText = onDraftChange)
        IconButton(
            onClick = onSend,
            enabled = canSend,
            modifier = Modifier
                .padding(start = 2.dp)
                .size(48.dp)
                .clip(CircleShape),
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = SpiritTeal,
                contentColor = Color(0xFF07110F),
                disabledContainerColor = Color(0xFF263331),
                disabledContentColor = Color(0xFF71817F),
            ),
        ) {
            Text(
                text = "Send",
                color = Color(0xFF07110F),
            )
        }
    }
}


/** Live agent activity: state, recent verified steps, persistent Stop. */
@Composable
private fun AgentActivityCard(isWorking: Boolean, lines: List<String>, onStop: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(shape)
            .background(Color(0xFF10181F))
            .border(1.dp, OutlineDim, shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(8.dp).clip(CircleShape)
                    .background(if (isWorking) SpiritTeal else Color(0xFF71817F)),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (isWorking) "Osmo is working" else "Last activity",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            if (isWorking) {
                Button(onClick = onStop) { Text("Stop") }
            }
        }
        lines.forEach { line ->
            Text(
                text = "› $line",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

/** Real starter tasks; tapping fills the input so the user reviews before sending. */
@Composable
private fun QuickTaskChips(onPick: (String) -> Unit) {
    val tasks = listOf("open settings", "go home", "scroll down", "what is on my screen?")
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tasks.forEach { task ->
            val shape = RoundedCornerShape(50)
            Text(
                text = task,
                color = SpiritTeal,
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(shape)
                    .border(1.dp, OutlineDim, shape)
                    .background(Color(0xFF10181F))
                    .clickable { onPick(task) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
}


/** Voice task input via system speech recognition; degrades to text when unavailable. */
@Composable
private fun VoiceMicButton(onText: (String) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val listening = remember { mutableStateOf(false) }
    val voice = remember { VoiceInput(context) }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            voice.start(onText = onText, onError = { listening.value = false }, onListening = { listening.value = it })
        }
    }
    MicrophoneButton(
        state = when {
            !voice.isAvailable -> MicrophoneUiState.UNAVAILABLE
            listening.value -> MicrophoneUiState.LISTENING
            else -> MicrophoneUiState.READY
        },
        onClick = if (!voice.isAvailable) null else {
            {
                if (listening.value) {
                    voice.stop(); listening.value = false
                } else {
                    permissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                }
            }
        },
    )
}
