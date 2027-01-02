package ai.osmo.ui

import ai.osmo.ui.theme.osmoWindowClass
import ai.osmo.ui.theme.OsmoWindowClass
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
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
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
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

enum class OsmoSection(val label: String, val icon: String) {
    CHAT("Chat", "chat"), GOALS("Goals", "target"), FEED("Feed", "feed"), APPROVALS("Approvals", "shield"), CAMERA("Camera", "camera")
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
    approvalsBadge: Int = 0,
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
                BottomBar(section, wc == OsmoWindowClass.SMALL, approvalsBadge) { section = it }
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
private fun BottomBar(section: OsmoSection, compact: Boolean, badge: Int, onPick: (OsmoSection) -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding()
            .padding(horizontal = if (compact) 8.dp else 14.dp, vertical = 6.dp)
            .clip(shape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
            .border(1.dp, MaterialTheme.colorScheme.outline, shape).padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        OsmoSection.entries.forEach { item ->
            val sel = item == section
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(24.dp))
                    .background(if (sel) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                    .clickable { onPick(item) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(contentAlignment = Alignment.TopEnd) {
                    OsmoIcon(item.icon, if (sel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, 23.dp)
                    if (item == OsmoSection.APPROVALS && badge > 0) Box(
                        Modifier.offset(x = 10.dp, y = (-5).dp).size(17.dp).clip(CircleShape).background(Color.White),
                        contentAlignment = Alignment.Center) {
                        Text("$badge", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                }
                Text(item.label, color = if (sel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = if (compact) 10.sp else 11.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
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
    var searchOpen by remember { mutableStateOf(false) }
    // Opaque panel (mockup glass over black, but no text bleed-through on device):
    // solid surface, no alpha. Insets keep Chat/AR clear of the nav bar.
    Column(modifier.background(MaterialTheme.colorScheme.surface)
        .statusBarsPadding().navigationBarsPadding()
        .padding(horizontal = 20.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("OSMO", color = MaterialTheme.colorScheme.onSurface, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            IconCircleBtn("search") { searchOpen = !searchOpen; if (!searchOpen) query = "" }
        }
        AnimatedVisibility(searchOpen, enter = expandVertically(), exit = shrinkVertically()) {
            Column {
                Spacer(Modifier.height(12.dp))
                BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 16.dp, vertical = 13.dp),
                    decorationBox = { inner -> Box { if (query.isEmpty()) Text("Search chats", color = MaterialTheme.colorScheme.onSurfaceVariant); inner() } },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        listOf(Triple("images", "Images", onImages), Triple("library", "Library", onLibrary),
            Triple("folder", "Projects", onProjects), Triple("clock", "Scheduled", onScheduled),
            Triple("plugins", "Plugins", onPlugins)).forEach { (icon, label, act) ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { act(); close() }
                .padding(horizontal = 4.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically) {
                OsmoIcon(icon, MaterialTheme.colorScheme.onSurface, 24.dp)
                Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 17.sp,
                    modifier = Modifier.padding(start = 18.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Recents", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        val shown = recents.filter { query.isBlank() || it.contains(query, true) }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (shown.isEmpty()) Text(if (query.isBlank()) "No conversations yet" else "No matches",
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
            shown.take(30).forEach { r ->
                Text(r, color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .clickable { onRecent(r); close() }.padding(horizontal = 4.dp, vertical = 10.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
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


@Composable
fun IconCircleBtn(icon: String, onClick: () -> Unit) {
    Box(Modifier.size(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
        .clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        OsmoIcon(icon, MaterialTheme.colorScheme.onSurface, 22.dp)
    }
}

/** Lightweight Canvas icons (no icon-font dependency): mockup line style, API 26 safe. */
@Composable
fun OsmoIcon(kind: String, tint: Color, size: androidx.compose.ui.unit.Dp = 22.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width; val h = this.size.height
        val sw = w * 0.085f; val st = Stroke(width = sw, cap = StrokeCap.Round)
        fun p(x: Float, y: Float) = Offset(w * x, h * y)
        fun line(a: Offset, b: Offset) = drawLine(tint, a, b, sw, StrokeCap.Round)
        fun rect(x: Float, y: Float, rw: Float, rh: Float, r: Float = 0.12f) =
            drawRoundRect(tint, p(x, y), Size(w * rw, h * rh), CornerRadius(w * r, w * r), style = st)
        fun circle(x: Float, y: Float, r: Float, fill: Boolean = false) =
            if (fill) drawCircle(tint, w * r, p(x, y)) else drawCircle(tint, w * r, p(x, y), style = st)
        when (kind) {
            "panel" -> { rect(0.14f, 0.16f, 0.72f, 0.68f, 0.16f); line(p(0.38f, 0.16f), p(0.38f, 0.84f)) }
            "waveform" -> listOf(0.22f to 0.34f, 0.38f to 0.62f, 0.5f to 0.86f, 0.62f to 0.62f, 0.78f to 0.34f)
                .forEach { (x, len) -> line(p(x, 0.5f - len / 2), p(x, 0.5f + len / 2)) }
            "chat" -> { val path = Path().apply { moveTo(w*0.16f,h*0.2f); lineTo(w*0.84f,h*0.2f); lineTo(w*0.84f,h*0.68f); lineTo(w*0.42f,h*0.68f); lineTo(w*0.24f,h*0.86f); lineTo(w*0.24f,h*0.68f); lineTo(w*0.16f,h*0.68f); close() }; drawPath(path, tint, style = st) }
            "target" -> { circle(0.5f, 0.5f, 0.36f); circle(0.5f, 0.5f, 0.2f); circle(0.5f, 0.5f, 0.055f, true) }
            "feed" -> { rect(0.18f, 0.14f, 0.64f, 0.72f); line(p(0.3f,0.34f),p(0.7f,0.34f)); line(p(0.3f,0.5f),p(0.7f,0.5f)); line(p(0.3f,0.66f),p(0.56f,0.66f)) }
            "shield" -> { val path = Path().apply { moveTo(w*0.5f,h*0.12f); lineTo(w*0.82f,h*0.24f); lineTo(w*0.82f,h*0.52f); cubicTo(w*0.82f,h*0.74f,w*0.66f,h*0.86f,w*0.5f,h*0.92f); cubicTo(w*0.34f,h*0.86f,w*0.18f,h*0.74f,w*0.18f,h*0.52f); lineTo(w*0.18f,h*0.24f); close() }; drawPath(path, tint, style = st); line(p(0.36f,0.5f),p(0.47f,0.62f)); line(p(0.47f,0.62f),p(0.66f,0.38f)) }
            "camera" -> { rect(0.12f, 0.28f, 0.76f, 0.52f, 0.14f); circle(0.5f, 0.54f, 0.16f); line(p(0.36f,0.28f),p(0.44f,0.18f)); line(p(0.44f,0.18f),p(0.6f,0.18f)); line(p(0.6f,0.18f),p(0.66f,0.28f)) }
            "play" -> { rect(0.14f, 0.2f, 0.72f, 0.6f, 0.14f); val path = Path().apply { moveTo(w*0.44f,h*0.36f); lineTo(w*0.64f,h*0.5f); lineTo(w*0.44f,h*0.64f); close() }; drawPath(path, tint) }
            "draft" -> { circle(0.5f, 0.5f, 0.36f); line(p(0.34f,0.44f),p(0.66f,0.44f)); line(p(0.34f,0.6f),p(0.56f,0.6f)) }
            "sparkle" -> { val path = Path().apply { moveTo(w*0.5f,h*0.1f); lineTo(w*0.6f,h*0.4f); lineTo(w*0.9f,h*0.5f); lineTo(w*0.6f,h*0.6f); lineTo(w*0.5f,h*0.9f); lineTo(w*0.4f,h*0.6f); lineTo(w*0.1f,h*0.5f); lineTo(w*0.4f,h*0.4f); close() }; drawPath(path, tint, style = st) }
            "mic" -> { rect(0.38f, 0.12f, 0.24f, 0.48f, 0.12f); drawArc(tint, 0f, 180f, false, p(0.24f,0.3f), Size(w*0.52f,h*0.52f), style = st); line(p(0.5f,0.82f),p(0.5f,0.92f)) }
            "plus" -> { line(p(0.5f,0.24f),p(0.5f,0.76f)); line(p(0.24f,0.5f),p(0.76f,0.5f)) }
            "arrow" -> { line(p(0.5f,0.8f),p(0.5f,0.24f)); line(p(0.3f,0.44f),p(0.5f,0.22f)); line(p(0.7f,0.44f),p(0.5f,0.22f)) }
            "search" -> { circle(0.44f, 0.44f, 0.28f); line(p(0.64f,0.64f),p(0.86f,0.86f)) }
            "images" -> { rect(0.14f,0.18f,0.62f,0.62f); circle(0.36f,0.4f,0.07f,true); line(p(0.18f,0.74f),p(0.44f,0.5f)); line(p(0.44f,0.5f),p(0.6f,0.66f)); line(p(0.6f,0.66f),p(0.74f,0.56f)) }
            "library" -> { line(p(0.28f,0.16f),p(0.28f,0.84f)); line(p(0.5f,0.16f),p(0.5f,0.84f)); line(p(0.72f,0.2f),p(0.62f,0.84f)) }
            "folder" -> { val path = Path().apply { moveTo(w*0.14f,h*0.3f); lineTo(w*0.42f,h*0.3f); lineTo(w*0.52f,h*0.42f); lineTo(w*0.86f,h*0.42f); lineTo(w*0.86f,h*0.8f); lineTo(w*0.14f,h*0.8f); close() }; drawPath(path, tint, style = st) }
            "clock" -> { circle(0.5f,0.5f,0.37f); line(p(0.5f,0.5f),p(0.5f,0.3f)); line(p(0.5f,0.5f),p(0.66f,0.58f)) }
            "plugins" -> { circle(0.5f,0.5f,0.37f); circle(0.5f,0.5f,0.12f); line(p(0.5f,0.13f),p(0.5f,0.3f)); line(p(0.5f,0.7f),p(0.5f,0.87f)); line(p(0.13f,0.5f),p(0.3f,0.5f)); line(p(0.7f,0.5f),p(0.87f,0.5f)) }
            "chevron" -> { line(p(0.3f,0.4f),p(0.5f,0.62f)); line(p(0.7f,0.4f),p(0.5f,0.62f)) }
            else -> circle(0.5f, 0.5f, 0.3f)
        }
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
