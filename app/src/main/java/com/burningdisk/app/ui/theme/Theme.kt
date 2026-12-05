package com.burningdisk.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object Bd {
    val Night = Color(0xFF12060A)
    val Deep = Color(0xFF2A0A10)
    val Ember = Color(0xFFB3121C)
    val Flame = Color(0xFFFF3B3B)
    val Gold = Color(0xFFFFC247)
    val Text = Color(0xFFFFF5F5)
    val Muted = Color(0xFFE0B8BC)
    val Glass = Color(0x33FFFFFF)
    val GlassStrong = Color(0x55FFFFFF)
    val Panel = Color(0x8C1A0509)
}

private val scheme = darkColorScheme(
    primary = Bd.Flame,
    onPrimary = Color.White,
    secondary = Bd.Gold,
    background = Bd.Night,
    onBackground = Bd.Text,
    surface = Color(0xFF1E080D),
    onSurface = Bd.Text,
    surfaceVariant = Color(0xFF3A1218),
    onSurfaceVariant = Bd.Muted,
    outline = Color(0x66FFFFFF),
)

private val type = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Light, letterSpacing = 0.5.sp),
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Medium),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Medium),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
)

@Composable
fun BurningDiskTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = type, content = content)
}
