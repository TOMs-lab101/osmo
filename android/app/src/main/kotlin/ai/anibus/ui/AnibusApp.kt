package ai.anibus.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import ai.anibus.conversation.ConversationViewModel
import ai.anibus.ui.spirit.AnibusSpirit
import ai.anibus.ui.theme.AnibusTheme
import ai.anibus.ui.theme.OutlineDim
import ai.anibus.ui.theme.SpiritTeal

/**
 * Phase 1 screen: the Anibus presence, the conversation transcript, and the
 * input bar. Everything downstream (providers, audio, memory) hangs off the
 * ViewModel — never off the UI, and never with fake behavior.
 */
@Composable
fun AnibusApp(viewModel: ConversationViewModel = viewModel()) {
    AnibusTheme {
        AnibusScreen(viewModel)
    }
}

@Composable
private fun AnibusScreen(viewModel: ConversationViewModel = viewModel()) {
    val state = viewModel.uiState
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        PresenceHeader(
            hasMessages = state.messages.isNotEmpty(),
            showQuietHint = state.messages.isEmpty(),
        )
        ConversationArea(state.messages, Modifier.weight(1f))
        InputBar(
            draft = state.draft,
            onDraftChange = viewModel::onDraftChange,
            onSend = viewModel::sendMessage,
        )
        Spacer(Modifier.navigationBarsPadding())
    }
}

@Composable
private fun PresenceHeader(
    hasMessages: Boolean,
    showQuietHint: Boolean,
) {
    val headerHeight by animateDpAsState(
        targetValue = if (hasMessages) 88.dp else 190.dp,
        animationSpec = tween(durationMillis = 350),
        label = "headerHeight",
    )
    val spiritWidth by animateDpAsState(
        targetValue = if (hasMessages) 70.dp else 145.dp,
        animationSpec = tween(durationMillis = 350),
        label = "spiritWidth",
    )
    val spiritHeight by animateDpAsState(
        targetValue = if (hasMessages) 88.dp else 180.dp,
        animationSpec = tween(durationMillis = 350),
        label = "spiritHeight",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(headerHeight),
        contentAlignment = Alignment.BottomCenter,
    ) {
        // The spirit stands to the middle, slightly left of center; the name
        // and hint sit beside it like a still companion in the dark.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(headerHeight),
            verticalAlignment = Alignment.Bottom,
        ) {
            AnibusSpirit(
                modifier = Modifier
                    .padding(start = 12.dp)
                    .size(width = spiritWidth, height = spiritHeight),
            )
            Spacer(Modifier.width(16.dp))
            Column(
                modifier = Modifier.padding(bottom = if (hasMessages) 16.dp else 34.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = "ANIBUS",
                    color = SpiritTeal.copy(alpha = 0.92f),
                    fontSize = if (hasMessages) 16.sp else 19.sp,
                    letterSpacing = 4.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (showQuietHint) {
                    Text(
                        text = "listening. waiting for first contact.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp,
                        letterSpacing = 1.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConversationArea(
    messages: List<ai.anibus.data.Message>,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    // Keep the latest turn visible like a live transcript.
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        state = listState,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        reverseLayout = false,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 10.dp),
    ) {
        items(messages, key = { it.id }) { message ->
            MessageBubble(message)
        }
    }
}

@Composable
private fun MessageBubble(message: ai.anibus.data.Message) {
    val isUser = message.role == ai.anibus.data.MessageRole.USER
    val isSystem = message.role == ai.anibus.data.MessageRole.SYSTEM

    val bubbleShape = when {
        isUser -> RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 16.dp, bottomEnd = 4.dp)
        isSystem -> RoundedCornerShape(12.dp)
        else -> RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 16.dp)
    }

    Box(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .align(if (isUser) Alignment.CenterEnd else Alignment.CenterStart)
                .widthIn(min = 44.dp, max = 310.dp)
                .clip(bubbleShape)
                .background(
                    when {
                        isUser -> MaterialTheme.colorScheme.surfaceVariant
                        isSystem -> MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)
                        else -> MaterialTheme.colorScheme.surface
                    },
                )
                .border(
                    width = 1.dp,
                    color = when {
                        isUser -> OutlineDim.copy(alpha = 0.8f)
                        isSystem -> SpiritTeal.copy(alpha = 0.3f)
                        else -> OutlineDim.copy(alpha = 0.6f)
                    },
                    shape = bubbleShape,
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            Text(
                text = when (message.role) {
                    ai.anibus.data.MessageRole.USER -> "you"
                    ai.anibus.data.MessageRole.AGENT -> "anibus"
                    ai.anibus.data.MessageRole.SYSTEM -> "system"
                },
                color = if (isSystem) SpiritTeal.copy(alpha = 0.75f) else SpiritTeal.copy(alpha = 0.9f),
                fontSize = 10.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.padding(vertical = 1.dp))
            Text(
                text = message.text,
                color = if (isSystem) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                fontSize = 15.sp,
                lineHeight = 21.sp,
            )
        }
    }
}

@Composable
private fun InputBar(
    draft: String,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    val canSend = draft.isNotBlank()
    val barShape = RoundedCornerShape(24.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .clip(barShape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
            .border(
                width = 1.dp,
                color = OutlineDim.copy(alpha = 0.7f),
                shape = barShape,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextField(
            value = draft,
            onValueChange = onDraftChange,
            modifier = Modifier.weight(1f),
            placeholder = {
                Text(
                    text = "speak to anibus…",
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                    fontSize = 15.sp,
                )
            },
            singleLine = false,
            maxLines = 4,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                cursorColor = SpiritTeal,
                focusedTextColor = MaterialTheme.colorScheme.onSurface,
                unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
            ),
        )
        // Send is honest: enabled only with something to send; no fake "mic"
        // affordance yet because audio capture doesn't exist this phase.
        IconButton(
            onClick = onSend,
            enabled = canSend,
            modifier = Modifier
                .padding(end = 4.dp)
                .size(48.dp),
            colors = IconButtonDefaults.iconButtonColors(
                contentColor = SpiritTeal,
                disabledContentColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
            ),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Send,
                contentDescription = "Send message",
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
