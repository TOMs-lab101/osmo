package ai.osmo.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// Mockup source of truth: pure black (default), white, or system. No tint.
val AmbushBlack = Color(0xFF000000)
val SurfaceGlass = Color(0xFF101114)
val SurfaceGlassHigh = Color(0xFF232529)
val OutlineDim = Color(0xFF26282E)
val InkPrimary = Color(0xFFFFFFFF)
val InkSecondary = Color(0xFF9AA0A6)
val SpiritTeal = Color(0xFFFFFFFF) // legacy name; accent is now ink, not teal
val SpiritFaint = Color(0xFF3A3F47)

enum class OsmoAppearance { BLACK, WHITE, SYSTEM }
enum class OsmoWindowClass { SMALL, NORMAL, LARGE }
fun osmoWindowClass(widthDp: Int) = when { widthDp < 360 -> OsmoWindowClass.SMALL; widthDp >= 600 -> OsmoWindowClass.LARGE; else -> OsmoWindowClass.NORMAL }

val LocalOsmoDark = staticCompositionLocalOf { true }

/** Glass: real blur only API31+; lightweight solid fallback on older phones. */
fun Modifier.osmoGlass(): Modifier =
    if (Build.VERSION.SDK_INT >= 31) this.blur(18.dp) else this

private val BlackColors = darkColorScheme(
    primary = Color.White, onPrimary = Color.Black, secondary = InkSecondary,
    background = Color.Black, onBackground = Color.White,
    surface = SurfaceGlass, onSurface = Color.White,
    surfaceVariant = SurfaceGlassHigh, onSurfaceVariant = InkSecondary, outline = OutlineDim,
)
private val WhiteColors = lightColorScheme(
    primary = Color.Black, onPrimary = Color.White, secondary = Color(0xFF5F6368),
    background = Color.White, onBackground = Color.Black,
    surface = Color(0xFFF1F3F4), onSurface = Color.Black,
    surfaceVariant = Color(0xFFE8EAED), onSurfaceVariant = Color(0xFF5F6368), outline = Color(0xFFDADCE0),
)

@Composable
fun OsmoTheme(appearance: OsmoAppearance = OsmoAppearance.BLACK, content: @Composable () -> Unit) {
    val dark = when (appearance) {
        OsmoAppearance.BLACK -> true
        OsmoAppearance.WHITE -> false
        OsmoAppearance.SYSTEM -> isSystemInDarkTheme()
    }
    CompositionLocalProvider(LocalOsmoDark provides dark) {
        MaterialTheme(colorScheme = if (dark) BlackColors else WhiteColors,
            typography = Typography(
                headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 34.sp, letterSpacing = (-0.5).sp),
                titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 26.sp, letterSpacing = (-0.4).sp),
                bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 23.sp),
                bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 20.sp),
                labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
            ), content = content)
    }
}
