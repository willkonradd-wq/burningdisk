package com.burningdisk.app.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.burningdisk.app.data.AppSettings
import com.burningdisk.app.data.BackgroundStyle
import com.burningdisk.app.data.Motion
import com.burningdisk.app.data.SettingsStore
import com.burningdisk.app.ui.theme.Bd
import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The home backdrop, drawn the way the user set it up in Settings:
 * PS4-style waves, rising embers, a calm gradient or their own picture.
 * [tint] shifts toward the focused game's colour when that option is on.
 */
@Composable
fun AppBackground(
    modifier: Modifier = Modifier,
    tint: Color? = null,
    settingsOverride: AppSettings? = null,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val store = SettingsStore.get(LocalContext.current)
    val stored by store.state.collectAsState()
    val s = settingsOverride ?: stored
    val accent = if (s.followGameColor && tint != null) lerpColor(Bd.Ember, tint, 0.35f) else Bd.Ember
    val phase = animatedPhase(s.motion, if (s.background == BackgroundStyle.EMBERS) 30_000 else 14_000)

    Box(modifier.fillMaxSize()) {
        when (s.background) {
            BackgroundStyle.WAVES -> Canvas(Modifier.fillMaxSize()) {
                baseGradient(accent)
                val p = phase.value
                wave(p, 0.62f, 0.08f, 1.3f, Color.White.copy(alpha = 0.10f), 2.2f)
                wave(p * 1.4f + 1f, 0.66f, 0.06f, 1.9f, accent.copy(alpha = 0.40f), 1.4f)
                wave(-p + 2f, 0.70f, 0.05f, 1.1f, Bd.Flame.copy(alpha = 0.22f), 1.0f)
                wave(p * 0.7f + 4f, 0.74f, 0.07f, 2.4f, Color.White.copy(alpha = 0.06f), 3.2f)
            }
            BackgroundStyle.EMBERS -> Canvas(Modifier.fillMaxSize()) {
                baseGradient(accent)
                embers(phase.value / (2 * PI.toFloat()), accent)
            }
            BackgroundStyle.GRADIENT -> Canvas(Modifier.fillMaxSize()) {
                baseGradient(accent)
                drawRect(
                    Brush.radialGradient(
                        listOf(Bd.Flame.copy(alpha = 0.18f), Color.Transparent),
                        center = Offset(size.width * (0.75f + 0.08f * sin(phase.value)), size.height * 0.9f),
                        radius = size.width * 0.6f,
                    ),
                )
            }
            BackgroundStyle.IMAGE -> {
                val image = rememberBackgroundImage(s.backgroundImage)
                if (image != null) {
                    Image(
                        bitmap = image,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().then(if (s.backgroundBlur) Modifier.blur(14.dp) else Modifier),
                    )
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = s.backgroundDim * 0.8f), Color.Black.copy(alpha = s.backgroundDim), accent.copy(alpha = 0.35f)),
                            ),
                        ),
                    )
                } else {
                    Canvas(Modifier.fillMaxSize()) { baseGradient(accent) }
                }
            }
        }
        content()
    }
}

/** 0..2π, looping. Returns a constant when motion is off so nothing animates. */
@Composable
private fun animatedPhase(motion: Motion, baseMillis: Int): State<Float> {
    if (motion == Motion.OFF) return remember { androidx.compose.runtime.mutableFloatStateOf(1.2f) }
    val t = rememberInfiniteTransition(label = "bg")
    return t.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween((baseMillis / motion.speed).toInt(), easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
}

@Composable
private fun rememberBackgroundImage(path: String?): ImageBitmap? {
    val context = LocalContext.current
    val version by SettingsStore.get(context).imageVersion.collectAsState()
    val image by produceState<ImageBitmap?>(null, path, version) {
        value = if (path == null) null else withContext(Dispatchers.IO) {
            runCatching { BitmapFactory.decodeFile(File(path).absolutePath)?.asImageBitmap() }.getOrNull()
        }
    }
    return image
}

private fun DrawScope.baseGradient(accent: Color) {
    drawRect(
        Brush.verticalGradient(
            0f to Bd.Night,
            0.55f to Bd.Deep,
            1f to lerpColor(Bd.Deep, accent, 0.55f),
        ),
    )
    drawRect(
        Brush.radialGradient(
            listOf(accent.copy(alpha = 0.35f), Color.Transparent),
            center = Offset(size.width * 0.2f, size.height * 0.15f),
            radius = maxOf(size.width, size.height) * 0.7f,
        ),
    )
}

private fun DrawScope.wave(phase: Float, baseline: Float, amp: Float, freq: Float, color: Color, thickness: Float) {
    val w = size.width
    val h = size.height
    val path = Path()
    val steps = 64
    for (i in 0..steps) {
        val x = w * i / steps
        val y = h * baseline + h * amp * sin(freq * 2 * PI.toFloat() * i / steps + phase)
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    for (i in steps downTo 0) {
        val x = w * i / steps
        val y = h * baseline + h * amp * sin(freq * 2 * PI.toFloat() * i / steps + phase + 0.6f) + h * 0.012f * thickness
        path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color)
}

private data class Ember(val x: Float, val seed: Float, val laps: Int, val sway: Int, val radius: Float, val warm: Boolean)

private val emberField: List<Ember> = run {
    val r = java.util.Random(7)
    List(46) {
        Ember(
            x = r.nextFloat(),
            seed = r.nextFloat(),
            laps = 1 + r.nextInt(3),
            sway = 1 + r.nextInt(3),
            radius = 1.5f + r.nextFloat() * 3.5f,
            warm = r.nextFloat() < 0.4f,
        )
    }
}

/** Glowing specks drifting upward. [t] runs 0..1 and loops seamlessly. */
private fun DrawScope.embers(t: Float, accent: Color) {
    val unit = size.minDimension / 400f
    for (e in emberField) {
        val y = 1f - ((e.seed + t * e.laps) % 1f)
        val x = e.x + 0.025f * sin(2 * PI.toFloat() * (t * e.sway + e.seed))
        val fade = (y * 1.4f).coerceIn(0f, 1f) // dim out as they rise
        val color = if (e.warm) Bd.Gold else lerpColor(Bd.Flame, accent, 0.3f)
        val center = Offset(x * size.width, y * size.height)
        val r = e.radius * unit
        drawCircle(
            Brush.radialGradient(listOf(color.copy(alpha = 0.45f * fade), Color.Transparent), center, r * 5),
            radius = r * 5,
            center = center,
        )
        drawCircle(color.copy(alpha = 0.9f * fade), radius = r, center = center)
    }
}
