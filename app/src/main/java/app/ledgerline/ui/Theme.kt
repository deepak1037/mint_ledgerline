package app.ledgerline.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/*
 * Ledgerline's look: a deep ink and pale ice ledger with one hot pink accent.
 * Status colours: blue for on track, amber for close, pink-red for over.
 */
val Ink = Color(0xFF06222E)
val Ice = Color(0xFFE6F3F8)
val Pink = Color(0xFFFF2E7E)

@Immutable
data class LedgerColors(
    val ok: Color, val warn: Color, val over: Color, val income: Color, val accent: Color,
    val hero: Color, val heroInk: Color, val muted: Color, val line: Color, val soft: Color, val track: Color,
)

private val LightExtra = LedgerColors(
    ok = Color(0xFF1D7FA6), warn = Color(0xFFC77800), over = Color(0xFFD0105C), income = Color(0xFF0D7A8C),
    accent = Pink, hero = Ink, heroInk = Ice, muted = Color(0xFF4D6872), line = Color(0xFFCFE3EA), soft = Color(0xFFF2F9FB),
    track = Color(0xFFDCECF2),
)
private val DarkExtra = LedgerColors(
    ok = Color(0xFF4FB6DC), warn = Color(0xFFFFB84D), over = Color(0xFFFF6FA3), income = Color(0xFF5FD0E0),
    accent = Color(0xFFFF4F92), hero = Color(0xFF0A2F3E), heroInk = Ice, muted = Color(0xFF93AFBA), line = Color(0xFF16404F),
    soft = Color(0xFF0F3443), track = Color(0xFF16404F),
)

val LocalLedgerColors = staticCompositionLocalOf { LightExtra }

object L {
    val colors: LedgerColors @Composable get() = LocalLedgerColors.current
}

private val LightScheme = lightColorScheme(
    primary = Ink, onPrimary = Color.White, secondary = Color(0xFFD0105C), onSecondary = Color.White,
    tertiary = Pink, background = Ice, onBackground = Ink, surface = Color.White, onSurface = Ink,
    surfaceVariant = Color(0xFFF2F9FB), onSurfaceVariant = Color(0xFF4D6872), outline = Color(0xFFB6D2DC),
    outlineVariant = Color(0xFFCFE3EA), surfaceContainer = Color.White, surfaceContainerHigh = Color.White,
    surfaceContainerLow = Color(0xFFF2F9FB), secondaryContainer = Color(0xFFFFD9E6), onSecondaryContainer = Ink,
    primaryContainer = Color(0xFFD4EAF2), onPrimaryContainer = Ink, error = Color(0xFFD0105C),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFFF6FA3), onPrimary = Color(0xFF041A23), secondary = Color(0xFFFF6FA3), onSecondary = Color(0xFF041A23),
    tertiary = Pink, background = Color(0xFF041A23), onBackground = Color(0xFFE4F2F7), surface = Color(0xFF0B2A37),
    onSurface = Color(0xFFE4F2F7), surfaceVariant = Color(0xFF0F3443), onSurfaceVariant = Color(0xFF93AFBA),
    outline = Color(0xFF2A5768), outlineVariant = Color(0xFF16404F), surfaceContainer = Color(0xFF0B2A37),
    surfaceContainerHigh = Color(0xFF0F3443), surfaceContainerLow = Color(0xFF082431),
    secondaryContainer = Color(0xFF4A1830), onSecondaryContainer = Color(0xFFE4F2F7),
    primaryContainer = Color(0xFF16404F), onPrimaryContainer = Color(0xFFE4F2F7), error = Color(0xFFFF6FA3),
)

private val Sans = FontFamily.SansSerif
private val Type = Typography(
    displaySmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 40.sp, lineHeight = 44.sp, letterSpacing = (-0.8).sp),
    headlineMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.4).sp),
    headlineSmall = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = Sans, fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = Sans, fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 14.sp),
    labelMedium = TextStyle(fontFamily = Sans, fontWeight = FontWeight.Medium, fontSize = 13.sp),
)

@Composable
fun LedgerTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLedgerColors provides if (dark) DarkExtra else LightExtra) {
        MaterialTheme(colorScheme = if (dark) DarkScheme else LightScheme, typography = Type, content = content)
    }
}
