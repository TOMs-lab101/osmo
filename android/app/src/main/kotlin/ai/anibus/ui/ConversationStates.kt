package ai.anibus.ui

import ai.anibus.ui.theme.OutlineDim
import ai.anibus.ui.theme.SpiritTeal
import ai.anibus.ui.theme.SurfaceGlass
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class MicrophoneUiState { UNAVAILABLE, READY, LISTENING, PROCESSING }

/** Presentation only. The caller supplies the real voice state and a real start/stop action. */
@Composable
fun MicrophoneButton(
    state: MicrophoneUiState,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val enabled = state != MicrophoneUiState.UNAVAILABLE && onClick != null && state != MicrophoneUiState.PROCESSING
    val description = when (state) {
        MicrophoneUiState.UNAVAILABLE -> "Voice input unavailable"
        MicrophoneUiState.READY -> "Start voice input"
        MicrophoneUiState.LISTENING -> "Stop listening"
        MicrophoneUiState.PROCESSING -> "Processing voice input"
    }
    androidx.compose.material3.IconButton(
        onClick = { onClick?.invoke() },
        enabled = enabled,
        modifier = modifier
            .size(48.dp)
            .semantics { contentDescription = description },
    ) {
        if (state == MicrophoneUiState.PROCESSING) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = SpiritTeal,
                strokeWidth = 2.dp,
            )
        } else {
            MicrophoneGlyph(
                crossedOut = state == MicrophoneUiState.UNAVAILABLE,
                color = if (state == MicrophoneUiState.LISTENING) SpiritTeal else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MicrophoneGlyph(crossedOut: Boolean, color: Color) {
    Canvas(Modifier.size(21.dp)) {
        val unit = size.width / 24f
        val stroke = Stroke(width = 1.8f * unit, cap = StrokeCap.Round)
        drawRoundRect(
            color = color,
            topLeft = Offset(8f * unit, 2f * unit),
            size = Size(8f * unit, 12f * unit),
            cornerRadius = CornerRadius(4f * unit),
            style = stroke,
        )
        val cradle = Path().apply {
            moveTo(5f * unit, 11f * unit)
            quadraticTo(5f * unit, 18f * unit, 12f * unit, 18f * unit)
            quadraticTo(19f * unit, 18f * unit, 19f * unit, 11f * unit)
        }
        drawPath(cradle, color, style = stroke)
        drawLine(color, Offset(12f * unit, 18f * unit), Offset(12f * unit, 21f * unit), strokeWidth = 1.8f * unit, cap = StrokeCap.Round)
        drawLine(color, Offset(9f * unit, 21f * unit), Offset(15f * unit, 21f * unit), strokeWidth = 1.8f * unit, cap = StrokeCap.Round)
        if (crossedOut) {
            drawLine(color, Offset(4f * unit, 4f * unit), Offset(20f * unit, 20f * unit), strokeWidth = 2f * unit, cap = StrokeCap.Round)
        }
    }
}

@Composable
fun ProcessingIndicator(label: String, modifier: Modifier = Modifier) {
    StateSurface(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = SpiritTeal, strokeWidth = 2.dp)
            Spacer(Modifier.width(11.dp))
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}

@Composable
fun ConversationErrorCard(
    title: String,
    detail: String,
    retryLabel: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    StateSurface(modifier) {
        Column {
            StateEyebrow("COULDN'T COMPLETE")
            Spacer(Modifier.height(6.dp))
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
            if (detail.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 19.sp)
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onRetry, modifier = Modifier.height(48.dp)) { Text(retryLabel) }
        }
    }
}

enum class ToolCardStatus { RUNNING, COMPLETED, FAILED, AWAITING_APPROVAL }

@Composable
fun ToolExecutionCard(
    title: String,
    detail: String?,
    status: ToolCardStatus,
    modifier: Modifier = Modifier,
) {
    val label = when (status) {
        ToolCardStatus.RUNNING -> "IN PROGRESS"
        ToolCardStatus.COMPLETED -> "COMPLETED"
        ToolCardStatus.FAILED -> "FAILED"
        ToolCardStatus.AWAITING_APPROVAL -> "APPROVAL NEEDED"
    }
    StateSurface(modifier) {
        Column {
            StateEyebrow(label)
            Spacer(Modifier.height(5.dp))
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
            if (!detail.isNullOrBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 19.sp)
            }
            if (status == ToolCardStatus.RUNNING) {
                Spacer(Modifier.height(10.dp))
                androidx.compose.material3.LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = SpiritTeal,
                    trackColor = OutlineDim,
                )
            }
        }
    }
}

/** Action controls are only shown when a real approval request and callbacks are supplied. */
@Composable
fun ApprovalCard(
    actionSummary: String,
    targetDescription: String,
    onApprove: () -> Unit,
    onDeny: () -> Unit,
    modifier: Modifier = Modifier,
) {
    StateSurface(modifier, accent = true) {
        Column {
            StateEyebrow("YOUR APPROVAL NEEDED")
            Spacer(Modifier.height(6.dp))
            Text(actionSummary, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
            if (targetDescription.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(targetDescription, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 19.sp)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onApprove, modifier = Modifier.height(48.dp)) { Text("Approve") }
                OutlinedButton(onClick = onDeny, modifier = Modifier.height(48.dp)) { Text("Deny") }
            }
        }
    }
}

@Composable
private fun StateSurface(
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, if (accent) SpiritTeal.copy(alpha = 0.35f) else OutlineDim, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        color = SurfaceGlass,
    ) {
        Column(Modifier.padding(horizontal = 15.dp, vertical = 13.dp)) { content() }
    }
}

@Composable
private fun StateEyebrow(text: String) {
    Text(
        text = text,
        color = SpiritTeal,
        fontSize = 9.sp,
        letterSpacing = 1.5.sp,
        fontWeight = FontWeight.SemiBold,
    )
}
