package ai.osmo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** OSMO design tokens: deep black, neon teal accent. */
object OsmoTokens {
    val Background = Color(0xFF050607)
    val Surface = Color(0xFF0D1114)
    val SurfaceRaised = Color(0xFF151B20)
    val Accent = Color(0xFF2EE6C8)
    val AccentDim = Color(0xFF1B8A78)
    val TextPrimary = Color(0xFFF2F5F4)
    val TextSecondary = Color(0xFF9FB3AD)
    val Danger = Color(0xFFFF6B6B)
    val Warning = Color(0xFFFFC857)
}

enum class OsmoSection(val label: String) {
    HOME("Home"), TASKS("Tasks"), APPS("Apps"), APPROVALS("Approvals"), SETTINGS("Settings")
}

/** Bottom navigation shell. Content lambdas connect to real screens. */
@Composable
fun OsmoShell(
    home: @Composable () -> Unit,
    tasks: @Composable () -> Unit,
    apps: @Composable () -> Unit,
    approvals: @Composable () -> Unit,
    settings: @Composable () -> Unit,
) {
    var section by remember { mutableStateOf(OsmoSection.HOME) }
    Column(Modifier.fillMaxSize().background(OsmoTokens.Background)) {
        Box(Modifier.weight(1f)) {
            when (section) {
                OsmoSection.HOME -> home()
                OsmoSection.TASKS -> tasks()
                OsmoSection.APPS -> apps()
                OsmoSection.APPROVALS -> approvals()
                OsmoSection.SETTINGS -> settings()
            }
        }
        Row(
            Modifier.fillMaxWidth().background(OsmoTokens.Surface)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            OsmoSection.entries.forEach { item ->
                val selected = item == section
                Box(
                    Modifier.clip(RoundedCornerShape(14.dp))
                        .background(if (selected) OsmoTokens.SurfaceRaised else Color.Transparent)
                        .clickable { section = item }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        item.label,
                        color = if (selected) OsmoTokens.Accent else OsmoTokens.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
fun SectionHeader(title: String, subtitle: String? = null) {
    Column(Modifier.fillMaxWidth().padding(20.dp)) {
        Text(title, color = OsmoTokens.TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        subtitle?.let {
            Text(it, color = OsmoTokens.TextSecondary, fontSize = 14.sp,
                modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
fun EmptyState(message: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(message, color = OsmoTokens.TextSecondary, fontSize = 15.sp)
    }
}

/** Live assistant status pill: idle / thinking / executing / approval. */
@Composable
fun StatusPill(label: String, active: Boolean) {
    Row(
        Modifier.clip(RoundedCornerShape(999.dp))
            .background(OsmoTokens.SurfaceRaised)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.clip(RoundedCornerShape(999.dp))
                .background(if (active) OsmoTokens.Accent else OsmoTokens.TextSecondary)
                .padding(4.dp)
        )
        Text(label, color = OsmoTokens.TextPrimary, fontSize = 13.sp,
            modifier = Modifier.padding(start = 8.dp))
    }
}
