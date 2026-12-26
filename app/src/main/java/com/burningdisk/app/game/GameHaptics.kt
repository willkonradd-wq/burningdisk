package com.burningdisk.app.game

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.burningdisk.app.data.GameSystem

/**
 * Vibration that feels like the console being played:
 *  - a button press "feel" per system (a crisp click for 8-bit and handhelds,
 *    a softer bump for 16/32-bit pads, a deeper thud for the 3D-era pads,
 *    a light tick for touch-screen games), and
 *  - the game's own rumble (Rumble Pak, DualShock-style motors, rumble carts),
 *    with the strong motor felt as a firm buzz and the weak one as a light one.
 * [strength] 0..1 scales everything; phones without amplitude control get
 * the closest on/off pattern instead.
 */
class GameHaptics(context: Context, private val system: GameSystem) {
    private val vibrator: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= 31) (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        else @Suppress("DEPRECATION") (context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator)
    }.getOrNull()?.takeIf { it.hasVibrator() }

    var strength = 1f
    private val amp get() = vibrator?.hasAmplitudeControl() == true

    private enum class Feel(val ms: Long, val level: Float, val primitive: Int?) {
        CLICK(9, 1f, if (Build.VERSION.SDK_INT >= 30) VibrationEffect.Composition.PRIMITIVE_CLICK else null),
        BUMP(14, 0.6f, if (Build.VERSION.SDK_INT >= 30) VibrationEffect.Composition.PRIMITIVE_TICK else null),
        THUD(24, 0.85f, if (Build.VERSION.SDK_INT >= 31) VibrationEffect.Composition.PRIMITIVE_THUD else null),
        TICK(6, 0.4f, if (Build.VERSION.SDK_INT >= 31) VibrationEffect.Composition.PRIMITIVE_LOW_TICK else null),
    }

    private val feel = when (system) {
        GameSystem.NES, GameSystem.GB, GameSystem.GBC -> Feel.CLICK
        GameSystem.SNES, GameSystem.GBA -> Feel.BUMP
        GameSystem.N64, GameSystem.PSX -> Feel.THUD
        GameSystem.NDS -> Feel.TICK
    }

    /** A button or d-pad direction was pressed on the touch controls. */
    fun press() {
        val v = vibrator ?: return
        if (strength <= 0f) return
        runCatching {
            val p = feel.primitive
            if (Build.VERSION.SDK_INT >= 30 && p != null && v.areAllPrimitivesSupported(p)) {
                v.vibrate(VibrationEffect.startComposition().addPrimitive(p, (feel.level * strength).coerceIn(0.05f, 1f)).compose())
            } else {
                val a = if (amp) (255 * feel.level * strength).toInt().coerceIn(1, 255) else VibrationEffect.DEFAULT_AMPLITUDE
                v.vibrate(VibrationEffect.createOneShot(feel.ms, a))
            }
        }
    }

    private var rumbling = false

    /** The game turned its rumble motors on or off ([weak], [strong] are 0..1). */
    fun rumble(weak: Float, strong: Float) {
        val v = vibrator ?: return
        val level = maxOf(strong, weak * 0.55f) * strength
        runCatching {
            if (level <= 0.02f) {
                if (rumbling) v.cancel()
                rumbling = false
                return
            }
            // Long enough to bridge to the game's next update; it re-sends or stops it.
            val effect = if (amp) {
                VibrationEffect.createOneShot(4000, (255 * level).toInt().coerceIn(1, 255))
            } else if (strong > 0f) {
                VibrationEffect.createOneShot(4000, VibrationEffect.DEFAULT_AMPLITUDE)
            } else {
                // No strength control: a light motor becomes a soft pulse.
                VibrationEffect.createWaveform(longArrayOf(0, 18, 30), 1)
            }
            v.vibrate(effect)
            rumbling = true
        }
    }

    fun stop() {
        if (rumbling) runCatching { vibrator?.cancel() }
        rumbling = false
    }
}
