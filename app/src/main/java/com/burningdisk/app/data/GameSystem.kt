package com.burningdisk.app.data

import androidx.compose.ui.graphics.Color

/** Core option passed to a libretro core at startup. */
data class CoreOption(val key: String, val value: String)

enum class PadStyle { NES, SNES, GB, GBA, N64, NDS, PSX }

/**
 * Every console BurningDisk can run, the libretro core that runs it and how
 * its touch pad looks. Core configs follow Lemuroid's proven defaults.
 */
enum class GameSystem(
    val shortName: String,
    val fullName: String,
    val coreLibrary: String,
    val extensions: List<String>,
    val accent: Color,
    val pad: PadStyle,
    val options: List<CoreOption> = emptyList(),
    /** Extra files that may sit next to the main one (e.g. .bin tracks for a .cue). */
    val companionExtensions: List<String> = emptyList(),
) {
    NES(
        "NES", "Nintendo Entertainment System", "libfceumm_libretro_android.so",
        listOf("nes"), Color(0xFFD62828), PadStyle.NES,
    ),
    SNES(
        "SNES", "Super Nintendo", "libsnes9x_libretro_android.so",
        listOf("sfc", "smc"), Color(0xFF6C4AB6), PadStyle.SNES,
    ),
    GB(
        "GB", "Game Boy", "libgambatte_libretro_android.so",
        listOf("gb"), Color(0xFF7A9E3E), PadStyle.GB,
        options = listOf(
            CoreOption("gambatte_gb_colorization", "internal"),
            CoreOption("gambatte_gb_internal_palette", "GB - Pocket"),
        ),
    ),
    GBC(
        "GBC", "Game Boy Color", "libgambatte_libretro_android.so",
        listOf("gbc"), Color(0xFF2A9D8F), PadStyle.GB,
        options = listOf(CoreOption("gambatte_gbc_color_correction", "disabled")),
    ),
    GBA(
        "GBA", "Game Boy Advance", "libmgba_libretro_android.so",
        listOf("gba"), Color(0xFF4361EE), PadStyle.GBA,
    ),
    N64(
        "N64", "Nintendo 64", "libmupen64plus_next_gles3_libretro_android.so",
        listOf("n64", "z64", "v64"), Color(0xFF2B9348), PadStyle.N64,
        options = listOf(
            CoreOption("mupen64plus-43screensize", "320x240"),
            CoreOption("mupen64plus-FrameDuping", "True"),
        ),
    ),
    NDS(
        "DS", "Nintendo DS", "libdesmume_libretro_android.so",
        listOf("nds"), Color(0xFF8D99AE), PadStyle.NDS,
        options = listOf(
            CoreOption("desmume_pointer_type", "touch"),
            CoreOption("desmume_frameskip", "1"),
            // The current DS core defaults to its ARM JIT, which shows only a black screen
            // on 64-bit phones. The interpreter works everywhere.
            CoreOption("desmume_cpu_mode", "interpreter"),
            CoreOption("desmume_opengl_mode", "disabled"),
            CoreOption("desmume_internal_resolution", "256x192"),
        ),
    ),
    PSX(
        "PS1", "PlayStation", "libpcsx_rearmed_libretro_android.so",
        listOf("chd", "pbp", "cue", "iso", "m3u"), Color(0xFF9D0208), PadStyle.PSX,
        options = listOf(CoreOption("pcsx_rearmed_drc", "disabled")),
        companionExtensions = listOf("bin", "img", "sub", "ccd"),
    );

    companion object {
        fun forExtension(ext: String): GameSystem? {
            val e = ext.lowercase()
            return entries.firstOrNull { e in it.extensions }
        }

        fun isCompanion(ext: String): Boolean =
            entries.any { ext.lowercase() in it.companionExtensions }

        /** Every extension the import picker should accept. */
        val allExtensions: List<String> =
            entries.flatMap { it.extensions + it.companionExtensions }.distinct()
    }
}

/** Which SNES emulator to use. Snes9x is non-commercial, so the Play edition only has bsnes. */
enum class SnesCore(val label: String, val library: String, val options: List<CoreOption>) {
    SNES9X("Snes9x (faster, saves battery)", "libsnes9x_libretro_android.so", emptyList()),
    BSNES(
        "bsnes (most accurate)",
        "libbsnes_libretro_android.so",
        // The fast PPU/DSP modes keep bsnes at full speed on phones.
        listOf(CoreOption("bsnes_ppu_fast", "ON"), CoreOption("bsnes_dsp_fast", "ON")),
    ),
}

val storeEdition: Boolean get() = com.burningdisk.app.BuildConfig.STORE_EDITION

/**
 * Names shown to people. The Play edition never names a console maker's
 * products (store policy on trademarks), so it uses generic descriptions;
 * the friends edition uses the familiar names.
 */
val GameSystem.label: String get() = if (!storeEdition) shortName else when (this) {
    GameSystem.NES -> "8-bit"
    GameSystem.SNES -> "16-bit"
    GameSystem.GB -> "Mono"
    GameSystem.GBC -> "Color"
    GameSystem.GBA -> "32-bit"
    GameSystem.N64 -> "64-bit"
    GameSystem.NDS -> "Dual"
    GameSystem.PSX -> "Disc"
}

val GameSystem.longLabel: String get() = if (!storeEdition) fullName else when (this) {
    GameSystem.NES -> "8-bit console"
    GameSystem.SNES -> "16-bit console"
    GameSystem.GB -> "Mono handheld"
    GameSystem.GBC -> "Color handheld"
    GameSystem.GBA -> "32-bit handheld"
    GameSystem.N64 -> "64-bit console"
    GameSystem.NDS -> "Dual-screen handheld"
    GameSystem.PSX -> "Disc console"
}

/** "Plays …" for help text. */
val supportedSystemsText: String get() =
    if (storeEdition) "Plays classic 8-bit to 64-bit consoles, color and mono handhelds, dual-screen handhelds and disc-based games."
    else "Plays GB, GBC, GBA, NES, SNES, N64, DS and PS1."

/** How to import disc games. */
val discImportTip: String get() =
    if (storeEdition) "For disc games, pick the .cue together with its .bin files."
    else "For PS1 discs, pick the .cue together with its .bin files."

private fun snesCore(choice: SnesCore) = if (storeEdition) SnesCore.BSNES else choice

/** The emulator core file for this console, honouring the SNES choice. */
fun GameSystem.coreFor(snes: SnesCore): String =
    if (this == GameSystem.SNES) snesCore(snes).library else coreLibrary

/** Core options for this console, honouring the SNES choice. */
fun GameSystem.coreOptions(snes: SnesCore, portrait: Boolean): List<CoreOption> =
    optionsFor(portrait) + if (this == GameSystem.SNES) snesCore(snes).options else emptyList()

/** Width / height of the picture, used to size the game area in portrait. */
fun GameSystem.aspect(portrait: Boolean): Float = when (this) {
    GameSystem.GB, GameSystem.GBC -> 10f / 9f
    GameSystem.GBA -> 3f / 2f
    GameSystem.NDS -> if (portrait) 256f / 384f else 512f / 192f
    else -> 4f / 3f
}

/** DS screens side by side in landscape, stacked in portrait. */
fun GameSystem.optionsFor(portrait: Boolean): List<CoreOption> =
    if (this == GameSystem.NDS) {
        options.filterNot { it.key == "desmume_screens_layout" } +
            CoreOption("desmume_screens_layout", if (portrait) "top/bottom" else "left/right")
    } else {
        options
    }


/**
 * Size of the picture sent to the TV, in pixels (always even, as video encoders need).
 * The fastest setting sends the console's own resolution; the TV upscales it.
 */
fun GameSystem.castSize(q: com.burningdisk.app.data.CastQuality, portrait: Boolean): Pair<Int, Int> {
    val a = aspect(portrait)
    fun even(v: Float) = (kotlin.math.round(v / 2f) * 2).toInt().coerceAtLeast(2)
    return if (q.maxWidth <= 0) {
        val h = when (this) {
            GameSystem.GB, GameSystem.GBC -> 144
            GameSystem.GBA -> 160
            GameSystem.NDS -> if (portrait) 384 else 192
            else -> 240
        }
        even(h * a) to h
    } else {
        val w = kotlin.math.min(q.maxWidth.toFloat(), q.maxHeight * a)
        even(w) to even(w / a)
    }
}
