package id.ragantara.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Dihasilkan dari tokens.json
data class Palette(val bg: Color, val surface: Color, val border: Color, val borderInput: Color, val text: Color, val textMuted: Color, val accent: Color, val onAccent: Color, val accentText: Color, val highlight: Color, val onHighlight: Color, val danger: Color, val onDanger: Color, val success: Color)

val LightPalette = Palette(Color(0xFFF4F7F5), Color(0xFFFFFFFF), Color(0xFFD5DEDA), Color(0xFF6B7C78), Color(0xFF14252D), Color(0xFF4A5C63), Color(0xFF16A6A0), Color(0xFF14252D), Color(0xFF0B6E6A), Color(0xFFC6F36B), Color(0xFF14252D), Color(0xFFB42318), Color(0xFFFFFFFF), Color(0xFF1D6B43))
val DarkPalette = Palette(Color(0xFF0E1A20), Color(0xFF14252D), Color(0xFF2A404A), Color(0xFF6F8892), Color(0xFFF4F7F5), Color(0xFFA9BBC1), Color(0xFF16A6A0), Color(0xFF0E1A20), Color(0xFF4FC9C3), Color(0xFFC6F36B), Color(0xFF14252D), Color(0xFFFF8A80), Color(0xFF14252D), Color(0xFF7DD9A5))

val LocalPalette = staticCompositionLocalOf { LightPalette }

// Ganti dengan FontFamily dari res/font setelah berkas Plus Jakarta Sans ditambahkan
private val Sans = FontFamily.SansSerif
private fun style(size: Int, line: Int, weight: Int) =
    TextStyle(fontFamily = Sans, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight))

private val Type = Typography(
    labelMedium = style(12, 16, 600), bodyMedium = style(14, 20, 400), bodyLarge = style(16, 24, 400),
    titleLarge = style(20, 28, 700), headlineMedium = style(28, 34, 700),
    displayLarge = style(56, 60, 800).copy(fontFeatureSettings = "tnum"),
)

@Composable
fun RagantaraTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val p = if (dark) DarkPalette else LightPalette
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = p.accent, onPrimary = p.onAccent, background = p.bg, onBackground = p.text,
        surface = p.surface, onSurface = p.text, onSurfaceVariant = p.textMuted,
        surfaceContainer = p.surface, surfaceContainerLow = p.surface,
        secondaryContainer = p.highlight, onSecondaryContainer = p.onHighlight,
        outline = p.borderInput, outlineVariant = p.border, error = p.danger, onError = p.onDanger,
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = Type, content = content)
    }
}
