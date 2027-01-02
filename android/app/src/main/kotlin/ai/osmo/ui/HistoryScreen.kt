package ai.osmo.ui

import ai.osmo.data.HistoryRepository
import ai.osmo.ui.theme.InkSecondary
import ai.osmo.ui.theme.OutlineDim
import ai.osmo.ui.theme.SpiritTeal
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Task history from Room: what was asked, which model, honest outcome. */
@Composable
fun HistoryScreen(history: HistoryRepository?, onClose: () -> Unit) {
    val runs by (history?.observeTaskRuns()?.collectAsState(initial = emptyList())
        ?: androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(emptyList()) })

    Column(
        Modifier.fillMaxSize().background(Color(0xFF090D12)).statusBarsPadding().padding(16.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            Text(
                "Task history",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onClose) { Text("Close", color = SpiritTeal) }
        }
        Spacer(Modifier.height(8.dp))
        if (history == null) {
            Text("History is unavailable right now.", color = InkSecondary, fontSize = 14.sp)
        } else if (runs.isEmpty()) {
            Text(
                "No tasks yet. Give Osmo a task and it will appear here with its result.",
                color = InkSecondary,
                fontSize = 14.sp,
            )
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(runs, key = { it.id }) { run ->
                val shape = RoundedCornerShape(14.dp)
                Column(
                    Modifier.fillMaxWidth().clip(shape).background(Color(0xFF10181F))
                        .border(1.dp, OutlineDim, shape).padding(14.dp),
                ) {
                    Text(run.requestText, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp)
                    Spacer(Modifier.height(4.dp))
                    val whenText = SimpleDateFormat("d MMM, h:mm a", Locale.getDefault())
                        .format(Date(run.startedAt))
                    Text(
                        "$whenText · ${run.status.lowercase()}${run.modelId?.let { " · $it" } ?: ""}",
                        color = if (run.status == "FAILED") Color(0xFFE57373) else SpiritTeal,
                        fontSize = 12.sp,
                    )
                    run.detail?.takeIf { it.isNotBlank() }?.let { detail ->
                        Spacer(Modifier.height(4.dp))
                        Text(detail, color = InkSecondary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
