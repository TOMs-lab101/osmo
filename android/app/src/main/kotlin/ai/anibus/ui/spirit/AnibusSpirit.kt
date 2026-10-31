package ai.anibus.ui.spirit

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.sin
import ai.anibus.ui.theme.SpiritFaint
import ai.anibus.ui.theme.SpiritTeal

/**
 * The Anibus spirit: a shadow creature — a hooded silhouette with tall
 * jackal-like ears and two slow-glowing eyes. Drawn procedurally so it can
 * breathe and sway without any image asset.
 */
@Composable
fun AnibusSpirit(modifier: Modifier = Modifier, animated: Boolean = false) {
    val breathe: Float
    val swayT: Float
    val glow: Float
    if (animated) {
        val breath = rememberInfiniteTransition(label = "breath")
        val animatedBreath by breath.animateFloat(
            label = "breathe",
            initialValue = 0.98f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3400, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
        )
        val animatedSway by breath.animateFloat(
            label = "sway",
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 5400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
        )
        val animatedGlow by breath.animateFloat(
            label = "glow",
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2600, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
        )
        breathe = animatedBreath
        swayT = animatedSway
        glow = animatedGlow
    } else {
        breathe = 1f
        swayT = 0f
        glow = 0.72f
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val anchorY = h * 0.92f // the "ground" the figure sits above

        val sway = sin(swayT * 2f * Math.PI.toFloat()) * w * 0.015f

        translate(left = sway, top = 0f) {
            scale(breathe, pivot = Offset(cx, anchorY)) {
                // Faint aura behind the figure.
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            SpiritFaint.copy(alpha = 0.28f * glow),
                            Color.Transparent,
                        ),
                        center = Offset(cx, h * 0.52f),
                        radius = w * 0.52f,
                    ),
                    radius = w * 0.52f,
                    center = Offset(cx, h * 0.52f),
                )

                // Robe / body: a tapering shadow pooling on the floor.
                val body = Path().apply {
                    moveTo(cx - w * 0.230f, h * 0.560f)
                    cubicTo(
                        cx - w * 0.270f, h * 0.700f,
                        cx - w * 0.330f, h * 0.830f,
                        cx - w * 0.340f, anchorY,
                    )
                    lineTo(cx + w * 0.340f, anchorY)
                    cubicTo(
                        cx + w * 0.330f, h * 0.830f,
                        cx + w * 0.270f, h * 0.700f,
                        cx + w * 0.230f, h * 0.560f,
                    )
                    close()
                }
                drawPath(body, Color(0xFF141B23).copy(alpha = 0.97f))

                // Head: broad dark skull, muzzle hinting forward.
                val head = Path().apply {
                    moveTo(cx, h * 0.180f)
                    cubicTo(
                        cx + w * 0.140f, h * 0.185f,
                        cx + w * 0.175f, h * 0.310f,
                        cx + w * 0.140f, h * 0.430f,
                    )
                    cubicTo(
                        cx + w * 0.115f, h * 0.520f,
                        cx + w * 0.060f, h * 0.560f,
                        cx, h * 0.560f,
                    )
                    cubicTo(
                        cx - w * 0.060f, h * 0.560f,
                        cx - w * 0.115f, h * 0.520f,
                        cx - w * 0.140f, h * 0.430f,
                    )
                    cubicTo(
                        cx - w * 0.175f, h * 0.310f,
                        cx - w * 0.140f, h * 0.185f,
                        cx, h * 0.180f,
                    )
                    close()
                }
                drawPath(head, Color(0xFF1E2830))

                // Tall jackal ears.
                val leftEar = Path().apply {
                    moveTo(cx - w * 0.145f, h * 0.260f)
                    cubicTo(
                        cx - w * 0.170f, h * 0.170f,
                        cx - w * 0.135f, h * 0.055f,
                        cx - w * 0.115f, h * 0.020f,
                    )
                    cubicTo(
                        cx - w * 0.080f, h * 0.085f,
                        cx - w * 0.055f, h * 0.200f,
                        cx - w * 0.060f, h * 0.310f,
                    )
                    close()
                }
                val rightEar = Path().apply {
                    moveTo(cx + w * 0.145f, h * 0.260f)
                    cubicTo(
                        cx + w * 0.170f, h * 0.170f,
                        cx + w * 0.135f, h * 0.055f,
                        cx + w * 0.115f, h * 0.020f,
                    )
                    cubicTo(
                        cx + w * 0.080f, h * 0.085f,
                        cx + w * 0.055f, h * 0.200f,
                        cx + w * 0.060f, h * 0.310f,
                    )
                    close()
                }
                drawPath(leftEar, Color(0xFF17202A))
                drawPath(rightEar, Color(0xFF17202A))

                // Faint teal rim along the top of the head.
                val rim = Stroke(width = w * 0.012f, cap = StrokeCap.Round)
                val rimPath = Path().apply {
                    moveTo(cx - w * 0.075f, h * 0.215f)
                    quadraticBezierTo(cx, h * 0.130f, cx + w * 0.075f, h * 0.215f)
                }
                drawPath(
                    rimPath,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            SpiritTeal.copy(alpha = 0.75f),
                            Color.Transparent,
                        ),
                    ),
                    style = rim,
                )

                // Eyes: slow-burning embers inside the dark.
                val eyeGlow = Brush.radialGradient(
                    colors = listOf(
                        SpiritTeal.copy(alpha = 0.95f),
                        SpiritTeal.copy(alpha = 0.55f),
                        Color.Transparent,
                    ),
                    center = Offset(cx, h * 0.385f),
                    radius = w * 0.10f,
                )
                drawCircle(brush = eyeGlow, radius = w * 0.085f, center = Offset(cx - w * 0.062f, h * 0.385f))
                drawCircle(brush = eyeGlow, radius = w * 0.085f, center = Offset(cx + w * 0.062f, h * 0.385f))
                drawCircle(
                    color = Color(0xFF6FE9D6),
                    radius = w * 0.030f,
                    center = Offset(cx - w * 0.062f, h * 0.385f),
                )
                drawCircle(
                    color = Color(0xFF6FE9D6),
                    radius = w * 0.030f,
                    center = Offset(cx + w * 0.062f, h * 0.385f),
                )

                // A shadow mouth-line: quiet, waiting.
                drawLine(
                    color = Color(0xFF0E1319).copy(alpha = 0.85f),
                    start = Offset(cx - w * 0.030f, h * 0.480f),
                    end = Offset(cx + w * 0.030f, h * 0.480f),
                    strokeWidth = w * 0.014f,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
