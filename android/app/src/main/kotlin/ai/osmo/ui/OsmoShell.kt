package ai.osmo.ui

import ai.osmo.ui.theme.osmoWindowClass
import ai.osmo.ui.theme.OsmoWindowClass
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object OsmoTokens {
    val Background = Color(0xFF000000); val Surface = Color(0xFF121316)
    val SurfaceRaised = Color(0xFF1C1E22); val Accent = Color(0xFFFFFFFF)
    val AccentDim = Color(0xFF3A3F47); val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF9AA0A6); val Danger = Color(0xFFE12D48)
    val Warning = Color(0xFFFFC857); val Blue = Color(0xFF2B7FFF); val Avatar = Color(0xFF14B8A6)
}

enum class OsmoSection(val label: String, val glyph: String) {
    CHAT("Chat", "◐"), GOALS("Goals", "◎"), FEED("Feed", "▤"), APPROVALS("Approvals", "✓"), CAMERA("Camera", "▣")
}

/**
 * Stage1 shell matching mockup: glass sidebar + bottom Chat/Goals/Feed/Approvals/Camera.
 * Sidebar/settings/history are callbacks into real screens; no fake destinations.
 */
@Composable
fun OsmoShell(
    chat: @Composable (openSidebar: () -> Unit) -> Unit,
    goals: @Composable () -> Unit,
    feed: @Composable () -> Unit,
    approvals: @Composable () -> Unit,
    camera: @Composable () -> Unit,
    recents: List<String> = emptyList(),
    onRecent: (String) -> Unit = {},
    onNewChat: () -> Unit = {},
    onSettings: () -> Unit = {},
    onLibrary: () -> Unit = {},
    onPlugins: () -> Unit = {},
    onScheduled: () -> Unit = {},
    onProjects: () -> Unit = {},
    onImages: () -> Unit = {},
) {
    var section by remember { mutableStateOf(OsmoSection.CHAT) }
    var sidebar by remember { mutableStateOf(false) }
    if (sidebar) BackHandler { sidebar = false }
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val wc = osmoWindowClass(maxWidth.value.toInt())
        val permanentSidebar = wc == OsmoWindowClass.LARGE
        Row(Modifier.fillMaxSize()) {
            if (permanentSidebar) Sidebar(Modifier.width(300.dp), recents, onRecent, onNewChat, onSettings,
                onLibrary, onPlugins, onScheduled, onProjects, onImages) { sidebar = false }
            Column(Modifier.weight(1f).fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    when (section) {
                        OsmoSection.CHAT -> chat { sidebar = true }
                        OsmoSection.GOALS -> goals(); OsmoSection.FEED -> feed()
                        OsmoSection.APPROVALS -> approvals(); OsmoSection.CAMERA -> camera()
                    }
                }
                BottomBar(section, wc == OsmoWindowClass.SMALL) { section = it }
            }
        }
        if (!permanentSidebar) {
            if (sidebar) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable { sidebar = false })
            AnimatedVisibility(sidebar, enter = slideInHorizontally { -it }, exit = slideOutHorizontally { -it }) {
                Sidebar(Modifier.width(if (wc == OsmoWindowClass.SMALL) 280.dp else 320.dp).fillMaxHeight(),
                    recents, onRecent, onNewChat, onSettings, onLibrary, onPlugins, onScheduled, onProjects, onImages) { sidebar = false }
            }
        }
    }
}

@Composable
private fun BottomBar(section: OsmoSection, compact: Boolean, onPick: (OsmoSection) -> Unit) {
    val shape = RoundedCornerShape(28.dp)
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = if (compact) 6.dp else 12.dp, vertical = 8.dp)
            .clip(shape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f))
            .border(1.dp, MaterialTheme.colorScheme.outline, shape).padding(6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        OsmoSection.entries.forEach { item ->
            val sel = item == section
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(22.dp))
                    .background(if (sel) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                    .clickable { onPick(item) }.padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(item.glyph, color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp)
                if (!compact) Text(item.label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp,
                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun Sidebar(
    modifier: Modifier, recents: List<String>, onRecent: (String) -> Unit, onNewChat: () -> Unit,
    onSettings: () -> Unit, onLibrary: () -> Unit, onPlugins: () -> Unit,
    onScheduled: () -> Unit, onProjects: () -> Unit, onImages: () -> Unit, close: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    Column(modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))
        .statusBarsPadding().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("OSMO", color = MaterialTheme.colorScheme.onSurface, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            CircleBtn("⌕") { /* search field below is always visible */ }
        }
        Spacer(Modifier.height(14.dp))
        androidx.compose.foundation.text.BasicTextField(
            value = query, onValueChange = { query = it },
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant).padding(14.dp),
            decorationBox = { inner -> Box { if (query.isEmpty()) Text("Search chats", color = MaterialTheme.colorScheme.onSurfaceVariant); inner() } },
        )
        Spacer(Modifier.height(18.dp))
        listOf("▦  Images" to onImages, "▥  Library" to onLibrary, "▭  Projects" to onProjects,
            "◷  Scheduled" to onScheduled, "⬡  Plugins" to onPlugins).forEach { (label, act) ->
            Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp,
                modifier = Modifier.fillMaxWidth().clickable { act(); close() }.padding(vertical = 13.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("Recents", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        val shown = recents.filter { query.isBlank() || it.contains(query, true) }
        if (shown.isEmpty()) Text("No conversations yet", color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 12.dp))
        shown.take(12).forEach { r ->
            Text(r, color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
                modifier = Modifier.fillMaxWidth().clickable { onRecent(r); close() }.padding(vertical = 11.dp))
        }
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clip(RoundedCornerShape(50)).background(OsmoTokens.Blue)
                .clickable { onNewChat(); close() }.padding(horizontal = 22.dp, vertical = 14.dp)) {
                Text("✎  Chat", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(48.dp).clip(CircleShape).background(OsmoTokens.Avatar)
                .clickable { onSettings(); close() }, contentAlignment = Alignment.Center) {
                Text("AR", color = Color.White, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun CircleBtn(glyph: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
        .clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(glyph, color = MaterialTheme.colorScheme.onSurface, fontSize = 18.sp)
    }
}

@Composable fun SectionHeader(title: String, subtitle: String? = null) {
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(20.dp)) {
        Text(title, color = MaterialTheme.colorScheme.onBackground, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        subtitle?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp)) }
    }
}
@Composable fun EmptyState(message: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
    }
}
@Composable fun StatusPill(label: String, active: Boolean) {
    Row(Modifier.clip(RoundedCornerShape(999.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
        .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant))
        Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, modifier = Modifier.padding(start = 8.dp))
    }
}
