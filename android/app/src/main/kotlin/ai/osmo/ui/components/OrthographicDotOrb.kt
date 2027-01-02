package ai.osmo.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** 8x8 orthographic dot orb: crisp white 1s, then 0.6s crossfade to RGB sweep. minSdk 26. */
@Composable
fun OrthographicDotOrb(
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    gridCount: Int = 8,
    whiteHoldMs: Long = 1000L,
    rgbFadeInMs: Long = 600L,
    dimDotColor: Color = Color(0xFF3A3F47),
    cycleDurationMs: Int = 1800,
) {
    var elapsed by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = withFrameMillis { it }
        while (true) withFrameMillis { elapsed = it - start }
    }
    val rgbMix = ((elapsed - whiteHoldMs).toFloat() / rgbFadeInMs).coerceIn(0f, 1f)
    val transition = rememberInfiniteTransition(label = "orb")
    val phase by transition.animateFloat(0f, (2 * PI).toFloat(),
        infiniteRepeatable(tween(cycleDurationMs, easing = LinearEasing), RepeatMode.Restart), label = "phase")
    val hue by transition.animateFloat(0f, 360f,
        infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart), label = "hue")
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension; val c = Offset(s / 2, s / 2); val r = s / 2
        val step = s / gridCount; val maxR = step * 0.43f
        for (row in 0 until gridCount) for (col in 0 until gridCount) {
            val cx = (col + 0.5f) * step; val cy = (row + 0.5f) * step
            val dx = (cx - c.x) / r; val dy = (cy - c.y) / r
            if (sqrt(dx * dx + dy * dy) > 0.96f) continue
            val nx = col.toFloat() / (gridCount - 1); val ny = row.toFloat() / (gridCount - 1)
            val bias = (1f - nx) * 0.40f + ny * 0.60f
            val wave = (sin(nx * 3.2f - ny * 2.8f + phase) + 1f) * 0.5f
            val intensity = (bias * 0.45f + wave * 0.55f).coerceIn(0f, 1f)
            val white = lerp(dimDotColor, Color.White, intensity)
            val rgb = Color.hsv((hue + nx * 140f + ny * 140f) % 360f, 0.78f, 1f)
            val rgbState = lerp(dimDotColor, lerp(rgb, Color.White, intensity * 0.35f), intensity)
            drawCircle(lerp(white, rgbState, rgbMix), maxR * (0.34f + 0.66f * intensity.pow(0.9f)), Offset(cx, cy))
        }
    }
}
