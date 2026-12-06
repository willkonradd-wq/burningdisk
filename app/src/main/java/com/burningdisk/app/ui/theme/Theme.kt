package com.burningdisk.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Colour themes the user can pick in Settings. */
enum class Palette(val label: String, val night: Color, val deep: Color, val ember: Color, val flame: Color) {
    CRIMSON("Crimson", Color(0xFF12060A), Color(0xFF2A0A10), Color(0xFFB3121C), Color(0xFFFF3B3B)),
    INFERNO("Inferno", Color(0xFF140904), Color(0xFF2A1206), Color(0xFFC2410C), Color(0xFFFF7A1A)),
    CLASSIC_BLUE("Classic blue", Color(0xFF050B16), Color(0xFF08162E), Color(0xFF0B4DA2), Color(0xFF3B8BFF)),
    EMERALD("Emerald", Color(0xFF03110C), Color(0xFF07241A), Color(0xFF0F7A4A), Color(0xFF2FD27F)),
    VIOLET("Violet", Color(0xFF0D0518), Color(0xFF1C0B33), Color(0xFF6D28D9), Color(0xFFA970FF)),
    MIDNIGHT("Midnight", Color(0xFF0A0A0A), Color(0xFF161616), Color(0xFF3A3A3A), Color(0xFFC9C9C9)),
}

/**
 * App colours. The palette-based ones are backed by Compose state, so
 * changing the theme in Settings recolours every screen immediately.
 */
object Bd {
    var palette by mutableStateOf(Palette.CRIMSON)

    val Night: Color get() = palette.night
    val Deep: Color get() = palette.deep
    val Ember: Color get() = palette.ember
    val Flame: Color get() = palette.flame
    val Muted: Color get() = lerp(Color(0xFFE2D4D6), palette.flame, 0.15f)
    val Panel: Color get() = palette.night.copy(alpha = 0.62f)

    val Gold = Color(0xFFFFC247)
    val Text = Color(0xFFFFF5F5)
    val Glass = Color(0x33FFFFFF)
    val GlassStrong = Color(0x55FFFFFF)
}

private val type = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Light, letterSpacing = 0.5.sp),
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
)

@Composable
fun BurningDiskTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Bd.Flame,
        onPrimary = Color.White,
        secondary = Bd.Gold,
        background = Bd.Night,
        onBackground = Bd.Text,
        surface = lerp(Bd.Night, Bd.Deep, 0.6f),
        onSurface = Bd.Text,
        surfaceVariant = lerp(Bd.Deep, Bd.Ember, 0.25f),
        onSurfaceVariant = Bd.Muted,
        outline = Color(0x66FFFFFF),
    )
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
