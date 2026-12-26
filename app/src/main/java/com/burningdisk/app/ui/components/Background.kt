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
import androidx.compose.ui.geometry.Size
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
import kotlin.math.cos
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
    val phase = animatedPhase(
        s.motion,
        when (s.background) {
            BackgroundStyle.EMBERS, BackgroundStyle.BOKEH -> 30_000
            BackgroundStyle.STARFIELD, BackgroundStyle.PIXELS -> 20_000
            BackgroundStyle.AURORA -> 24_000
            else -> 14_000
        },
    )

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
            BackgroundStyle.SYNTHWAVE -> Canvas(Modifier.fillMaxSize()) { synthwave(phase.value / TAU, accent) }
            BackgroundStyle.STARFIELD -> Canvas(Modifier.fillMaxSize()) { starfield(phase.value / TAU, accent) }
            BackgroundStyle.PIXELS -> Canvas(Modifier.fillMaxSize()) { pixelRain(phase.value / TAU, accent) }
            BackgroundStyle.AURORA -> Canvas(Modifier.fillMaxSize()) { aurora(phase.value, accent) }
            BackgroundStyle.CRT -> Canvas(Modifier.fillMaxSize()) { crt(phase.value / TAU, accent) }
            BackgroundStyle.BOKEH -> Canvas(Modifier.fillMaxSize()) { bokeh(phase.value / TAU, accent) }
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

private const val TAU = (2 * PI).toFloat()

/** 80s retro grid: a sun on the horizon and lines rushing toward you. [t] loops 0..1. */
private fun DrawScope.synthwave(t: Float, accent: Color) {
    val w = size.width; val h = size.height; val horizon = h * 0.58f
    drawRect(Brush.verticalGradient(0f to Bd.Night, 0.58f to lerpColor(Bd.Deep, accent, 0.5f), 1f to Bd.Night))
    // Sun with the classic stripes cut through its lower half.
    val sunC = Offset(w * 0.5f, horizon - h * 0.02f); val sunR = minOf(w, h) * 0.22f
    drawCircle(Brush.verticalGradient(listOf(Bd.Gold, Bd.Flame, accent), startY = sunC.y - sunR, endY = sunC.y + sunR), sunR, sunC)
    for (i in 0 until 6) {
        val y = sunC.y + sunR * (0.1f + i * 0.15f)
        drawRect(Bd.Night.copy(alpha = 0.9f), Offset(sunC.x - sunR, y), Size(sunR * 2, sunR * (0.025f + i * 0.012f)))
    }
    drawRect(Bd.Night, Offset(0f, horizon), Size(w, h - horizon))
    val line = accent.copy(alpha = 0.55f)
    // Floor lines: spacing grows toward the viewer, scrolling with t.
    for (i in 0 until 14) {
        val z = ((i + t) / 14f)
        val y = horizon + (h - horizon) * z * z
        drawLine(line.copy(alpha = 0.55f * z), Offset(0f, y), Offset(w, y), strokeWidth = 1.5f + 2f * z)
    }
    for (i in -10..10) {
        val x0 = w * 0.5f + i * w * 0.02f
        val x1 = w * 0.5f + i * w * 0.16f
        drawLine(line, Offset(x0, horizon), Offset(x1, h), strokeWidth = 1.5f)
    }
}

private data class Star(val a: Float, val seed: Float, val speed: Float)
private val stars = run { val r = java.util.Random(11); List(140) { Star(r.nextFloat() * TAU, r.nextFloat(), 0.6f + r.nextFloat() * 0.8f) } }

/** Stars streaming out from the centre, like a jump to light speed. */
private fun DrawScope.starfield(t: Float, accent: Color) {
    drawRect(Brush.radialGradient(listOf(lerpColor(Bd.Deep, accent, 0.35f), Bd.Night), radius = maxOf(size.width, size.height) * 0.7f))
    val c = Offset(size.width / 2, size.height / 2); val maxR = maxOf(size.width, size.height) * 0.75f
    for (s in stars) {
        val d = (s.seed + t * s.speed) % 1f
        val r = maxR * d * d
        val dir = Offset(cos(s.a), sin(s.a))
        val head = c + dir * r
        val tail = c + dir * (r * 0.86f)
        val col = if (s.seed < 0.2f) Bd.Gold else Color.White
        drawLine(col.copy(alpha = (d * 1.6f).coerceIn(0f, 1f)), tail, head, strokeWidth = 1f + 3f * d)
    }
}

private data class Drop(val col: Int, val seed: Float, val speed: Float, val len: Int)
private val drops = run { val r = java.util.Random(5); List(36) { Drop(r.nextInt(24), r.nextFloat(), 1f + r.nextInt(2), 3 + r.nextInt(6)) } }

/** Chunky pixels falling down the screen in columns. */
private fun DrawScope.pixelRain(t: Float, accent: Color) {
    baseGradient(accent)
    val px = size.width / 24f
    val rows = (size.height / px).toInt() + 10
    for (d in drops) {
        val head = ((d.seed + t * d.speed) % 1f) * rows
        for (k in 0 until d.len) {
            val row = (head - k).toInt()
            val a = (1f - k / d.len.toFloat()) * 0.55f
            val col = if (k == 0) Bd.Gold else lerpColor(Bd.Flame, accent, 0.4f)
            drawRect(col.copy(alpha = a), Offset(d.col * px + px * 0.08f, row * px + px * 0.08f), Size(px * 0.84f, px * 0.84f))
        }
    }
}

/** Soft ribbons of light that drift and fold over each other. */
private fun DrawScope.aurora(p: Float, accent: Color) {
    drawRect(Brush.verticalGradient(listOf(Bd.Night, lerpColor(Bd.Night, accent, 0.25f))))
    val bands = listOf(accent to 0.30f, Bd.Flame to 0.42f, Bd.Gold to 0.52f)
    bands.forEachIndexed { i, (col, base) ->
        val path = Path(); val steps = 48; val w = size.width; val h = size.height
        for (k in 0..steps) {
            val x = w * k / steps
            val y = h * (base + 0.06f * sin(p + i * 1.7f + k * 0.18f) + 0.03f * sin(p * 2 + k * 0.4f))
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        for (k in steps downTo 0) {
            val x = w * k / steps
            val y = h * (base + 0.16f + 0.05f * sin(p * 1.3f + i + k * 0.15f))
            path.lineTo(x, y)
        }
        path.close()
        drawPath(path, Brush.verticalGradient(listOf(Color.Transparent, col.copy(alpha = 0.28f), Color.Transparent), startY = h * base - h * 0.05f, endY = h * (base + 0.25f)))
    }
}

/** An old TV's glow: fine scanlines with a slow bright bar rolling down. */
private fun DrawScope.crt(t: Float, accent: Color) {
    baseGradient(accent)
    val h = size.height; val w = size.width
    val bar = h * ((t * 2f) % 1f)
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.18f), Color.Transparent), startY = bar - h * 0.12f, endY = bar + h * 0.12f))
    val gap = 4f * (size.minDimension / 400f).coerceAtLeast(1f)
    var y = 0f
    while (y < h) { drawRect(Color.Black.copy(alpha = 0.22f), Offset(0f, y), Size(w, gap / 2)); y += gap }
    drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)), radius = maxOf(w, h) * 0.75f))
}

private data class Orb(val x: Float, val y: Float, val r: Float, val seed: Float, val warm: Boolean)
private val orbs = run { val r = java.util.Random(3); List(18) { Orb(r.nextFloat(), r.nextFloat(), 0.04f + r.nextFloat() * 0.1f, r.nextFloat(), r.nextFloat() < 0.5f) } }

/** Out-of-focus lights drifting slowly, like a camera looking past the screen. */
private fun DrawScope.bokeh(t: Float, accent: Color) {
    baseGradient(accent)
    for (o in orbs) {
        val a = TAU * (t + o.seed)
        val c = Offset(size.width * (o.x + 0.04f * sin(a)), size.height * (o.y + 0.03f * cos(a)))
        val r = size.minDimension * o.r
        val col = if (o.warm) Bd.Gold else lerpColor(Bd.Flame, accent, 0.5f)
        val pulse = 0.12f + 0.08f * (0.5f + 0.5f * sin(a * 2))
        drawCircle(Brush.radialGradient(listOf(col.copy(alpha = pulse), col.copy(alpha = pulse * 0.5f), Color.Transparent), c, r), r, c)
    }
}
