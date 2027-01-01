package ai.osmo.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private data class SpherePoint(val x: Float, val y: Float, val z: Float)

@Composable
fun HalftoneDotGlobe(
    modifier: Modifier = Modifier,
    size: Dp = 140.dp,
    dotCount: Int = 650,
    voiceAmplitude: Float = 0f,
    isSpeaking: Boolean = false,
    rotationDurationMs: Int = 14000,
) {
    val transition = rememberInfiniteTransition(label = "globe")
    val rotation by transition.animateFloat(0f, (2.0 * PI).toFloat(),
        infiniteRepeatable(tween(rotationDurationMs, easing = LinearEasing), RepeatMode.Restart), label = "rot")
    val amp by animateFloatAsState(if (isSpeaking) voiceAmplitude.coerceIn(0f, 1f) else 0f,
        spring(dampingRatio = 0.65f, stiffness = 320f), label = "amp")
    val points = remember(dotCount) {
        val golden = (1.0 + sqrt(5.0)) / 2.0
        List(dotCount) { i ->
            val theta = 2.0 * PI * i / golden
            val phi = acos(1.0 - 2.0 * (i + 0.5) / dotCount)
            SpherePoint((sin(phi) * cos(theta)).toFloat(), cos(phi).toFloat(), (sin(phi) * sin(theta)).toFloat())
        }
    }
    Canvas(modifier.size(size)) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val radius = this.size.minDimension / 2f * 0.88f * (1f + amp * 0.16f)
        val cosA = cos(rotation); val sinA = sin(rotation)
        val maxDot = radius * 0.046f * (1f + amp * 0.25f)
        for (p in points) {
            val rx = p.x * cosA - p.z * sinA
            val rz = p.x * sinA + p.z * cosA
            if (rz < -0.08f) continue
            val depth = ((rz + 0.08f) / 1.08f).coerceIn(0f, 1f)
            val light = max(0f, rx * 0.45f + p.y * -0.55f + rz * 0.70f)
            val intensity = (depth.pow(1.4f) * (0.22f + 0.78f * light.pow(1.3f)) + amp * 0.25f * depth).coerceIn(0f, 1f)
            if (intensity < 0.04f) continue
            drawCircle(Color.White.copy(alpha = 0.12f + 0.88f * intensity),
                maxDot * (0.18f + 0.82f * intensity),
                Offset(center.x + rx * radius, center.y + p.y * radius))
        }
    }
}
