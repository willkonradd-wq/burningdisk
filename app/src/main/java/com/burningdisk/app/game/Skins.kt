package com.burningdisk.app.game

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.burningdisk.app.data.GameSystem

/**
 * A look for the on-screen controller: the backdrop behind the game and
 * controls, and how the buttons are coloured. Some skins colour individual
 * face buttons the way the real console did.
 */
data class PadSkin(
    val label: String,
    val backdrop: List<Color>,
    val fill: Color,
    val pressed: Color,
    val edge: Color,
    val text: Color,
    val faceFill: Map<String, Color> = emptyMap(),
    val faceText: Map<String, Color> = emptyMap(),
) {
    fun fillFor(label: String) = faceFill[label] ?: fill
    fun textFor(label: String) = faceText[label] ?: text
}

enum class SkinChoice(val label: String) {
    AUTO("Match console"),
    GLASS("Glass"),
    BURNING("Burning"),
    POCKET("Brick"),
    INDIGO("Indigo"),
    SUPER("Four Colour"),
    FAMI("Retro Red"),
    STATION("Shapes"),
    NEON("Neon");

    /** The skin to draw for a game on [system]. */
    fun resolve(system: GameSystem): PadSkin = when (this) {
        AUTO -> when (system) {
            GameSystem.GB, GameSystem.GBC -> Skins.pocket
            GameSystem.GBA -> Skins.indigo
            GameSystem.SNES -> Skins.superSkin
            GameSystem.NES -> Skins.fami
            GameSystem.PSX -> Skins.station
            GameSystem.N64 -> Skins.burning
            GameSystem.NDS -> Skins.glass
        }
        GLASS -> Skins.glass
        BURNING -> Skins.burning
        POCKET -> Skins.pocket
        INDIGO -> Skins.indigo
        SUPER -> Skins.superSkin
        FAMI -> Skins.fami
        STATION -> Skins.station
        NEON -> Skins.neon
    }
}

object Skins {
    val glass = PadSkin(
        "Glass",
        listOf(Color(0xFF0B0B10), Color(0xFF17171D)),
        fill = Color.White.copy(alpha = 0.22f),
        pressed = Color.White.copy(alpha = 0.58f),
        edge = Color.White.copy(alpha = 0.48f),
        text = Color.White,
    )
    val burning = PadSkin(
        "Burning",
        listOf(Color(0xFF14040A), Color(0xFF3A0A10), Color(0xFF6B1410)),
        fill = Color(0xFFB3121C).copy(alpha = 0.6f),
        pressed = Color(0xFFFF6A13),
        edge = Color(0xFFFFC93C).copy(alpha = 0.75f),
        text = Color.White,
    )
    val pocket = PadSkin(
        "Pocket",
        listOf(Color(0xFFCBC9BE), Color(0xFFB4B2A6)),
        fill = Color(0xFF34343A),
        pressed = Color(0xFF5A5A63),
        edge = Color(0xFF1E1E22).copy(alpha = 0.6f),
        text = Color(0xFFEDEDED),
        faceFill = mapOf("A" to Color(0xFF8E1C4B), "B" to Color(0xFF8E1C4B)),
    )
    val indigo = PadSkin(
        "Indigo",
        listOf(Color(0xFF443399), Color(0xFF2A1F66)),
        fill = Color(0xFFDCDCE6),
        pressed = Color(0xFFFFFFFF),
        edge = Color.White.copy(alpha = 0.55f),
        text = Color(0xFF2A1F66),
    )
    val superSkin = PadSkin(
        "Super",
        listOf(Color(0xFFDADAE2), Color(0xFFBEBEC8)),
        fill = Color(0xFF55555F),
        pressed = Color(0xFF7A7A86),
        edge = Color(0xFF2E2E36).copy(alpha = 0.5f),
        text = Color.White,
        faceFill = mapOf(
            "A" to Color(0xFFD0312D), "B" to Color(0xFFF2C21B),
            "X" to Color(0xFF3D5FC4), "Y" to Color(0xFF2F9E4F),
        ),
    )
    val fami = PadSkin(
        "Fami",
        listOf(Color(0xFFDCDCDC), Color(0xFFBDBDBD)),
        fill = Color(0xFF2B2B2B),
        pressed = Color(0xFF4A4A4A),
        edge = Color.Black.copy(alpha = 0.45f),
        text = Color.White,
        faceFill = mapOf("A" to Color(0xFFC8102E), "B" to Color(0xFFC8102E)),
    )
    val station = PadSkin(
        "Station",
        listOf(Color(0xFF2B2D33), Color(0xFF1A1B20)),
        fill = Color(0xFF3C3F47),
        pressed = Color(0xFF575B66),
        edge = Color.White.copy(alpha = 0.22f),
        text = Color(0xFFE4E4E8),
        faceText = mapOf(
            "△" to Color(0xFF3FBF8F), "○" to Color(0xFFE5484D),
            "✕" to Color(0xFF6B9BFF), "□" to Color(0xFFE879C9),
        ),
    )
    val neon = PadSkin(
        "Neon",
        listOf(Color(0xFF04040A), Color(0xFF0A0A1C)),
        fill = Color(0xFF00FFF0).copy(alpha = 0.08f),
        pressed = Color(0xFF00FFF0).copy(alpha = 0.4f),
        edge = Color(0xFF00FFF0),
        text = Color(0xFF00FFF0),
    )
}

val LocalPadSkin = staticCompositionLocalOf { Skins.glass }
