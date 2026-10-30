package ai.anibus.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Anibus palette: near-black slate, muted glass surfaces, a single
// restrained teal accent. No rainbow gradients.
val AmbushBlack = Color(0xFF0B0F14)
val SurfaceGlass = Color(0xFF151C24)
val SurfaceGlassHigh = Color(0xFF1D2731)
val OutlineDim = Color(0xFF2A3641)
val InkPrimary = Color(0xFFE6EEF2)
val InkSecondary = Color(0xFF93A5B1)
val SpiritTeal = Color(0xFF5EEAD4)
val SpiritFaint = Color(0xFF3B6F6A)

private val AnibusColors = darkColorScheme(
    primary = SpiritTeal,
    onPrimary = AmbushBlack,
    secondary = SpiritFaint,
    background = AmbushBlack,
    onBackground = InkPrimary,
    surface = SurfaceGlass,
    onSurface = InkPrimary,
    surfaceVariant = SurfaceGlassHigh,
    onSurfaceVariant = InkSecondary,
    outline = OutlineDim,
)

@Composable
fun AnibusTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AnibusColors,
        content = content,
    )
}
