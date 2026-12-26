package com.burningdisk.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.burningdisk.app.data.Game
import com.burningdisk.app.data.GameSystem

/**
 * How each console's game looks as a physical object. Sizes are fractions of
 * the body; [label] is where the box art sits. Shapes are generic (no logos).
 */
private data class CartSpec(
    val aspect: Float,          // width / height
    val body: Color,
    val label: RectF,
    val corner: Float,          // fraction of width
    val cutTopRight: Float = 0f, // Game Boy style corner cut
    val cutTopLeft: Float = 0f,  // DS card notch
    val topInset: Float = 0f,    // N64 sloped shoulders
    val disc: Boolean = false,   // PlayStation: jewel case
)

private data class RectF(val x: Float, val y: Float, val w: Float, val h: Float)

private fun specFor(system: GameSystem): CartSpec = when (system) {
    GameSystem.GB -> CartSpec(0.88f, Color(0xFFB9B8B1), RectF(0.12f, 0.12f, 0.76f, 0.56f), 0.05f, cutTopRight = 0.12f)
    GameSystem.GBC -> CartSpec(0.88f, Color(0xFF34343B), RectF(0.12f, 0.12f, 0.76f, 0.56f), 0.05f, cutTopRight = 0.12f)
    GameSystem.GBA -> CartSpec(1.55f, Color(0xFF4C4C59), RectF(0.08f, 0.13f, 0.84f, 0.62f), 0.07f)
    GameSystem.NES -> CartSpec(0.9f, Color(0xFF8C8C8C), RectF(0.1f, 0.27f, 0.8f, 0.66f), 0.03f)
    GameSystem.SNES -> CartSpec(1.22f, Color(0xFFA7A7B2), RectF(0.17f, 0.11f, 0.66f, 0.6f), 0.09f)
    GameSystem.N64 -> CartSpec(1.3f, Color(0xFF3C3C42), RectF(0.12f, 0.1f, 0.76f, 0.55f), 0.05f, topInset = 0.06f)
    GameSystem.NDS -> CartSpec(1.06f, Color(0xFF2C2C31), RectF(0.08f, 0.1f, 0.84f, 0.72f), 0.06f, cutTopLeft = 0.1f)
    GameSystem.PSX -> CartSpec(1f, Color(0xFF16161A), RectF(0.11f, 0.03f, 0.86f, 0.94f), 0.02f, disc = true)
}

/**
 * The game as a 3D cartridge (or disc case for PS1), with its box art on the
 * label. [tilt] turns it in degrees; when [idle] it sways gently on its own.
 */
@Composable
fun CartridgeArt(game: Game, modifier: Modifier = Modifier, tilt: Float = 0f, pitch: Float = 0f, idle: Boolean = false, systemLabel: Boolean = false) {
    val spec = specFor(game.system)
    val sway = if (idle) {
        val t = rememberInfiniteTransition(label = "sway")
        val v by t.animateFloat(-7f, 7f, infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Reverse), label = "sway")
        v
    } else 0f
    val angle = tilt + sway
    // Turned past 90° on either axis we're looking at the back: no label, just plastic.
    val facing = kotlin.math.cos(Math.toRadians(angle.toDouble())) * kotlin.math.cos(Math.toRadians(pitch.toDouble())) >= 0.0

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        // Fit the cart into the space, leaving room for its thickness.
        val boxW = maxWidth * 0.9f
        val boxH = maxHeight * 0.9f
        val w = if (boxW / boxH > spec.aspect) boxH * spec.aspect else boxW
        val h = if (boxW / boxH > spec.aspect) boxH else boxW / spec.aspect
        Box(
            Modifier
                .size(w, h)
                .graphicsLayer {
                    rotationY = angle
                    rotationX = 4f + pitch
                    cameraDistance = 16f * density
                },
        ) {
            // Body with a visible edge on the side it turns toward.
            Canvas(Modifier.fillMaxSize()) { drawCartBody(spec, angle, back = !facing) }
            if (facing) {
            val l = spec.label
            Box(
                Modifier
                    .offset(w * l.x, h * l.y)
                    .size(w * l.w, h * l.h)
                    .clip(RoundedCornerShape(if (spec.disc) 1.dp else 3.dp)),
            ) {
                GameArt(game.title, game.system, game.isHack, Modifier.fillMaxSize(), coverPath = game.coverPath, corner = 0.dp, systemLabel = systemLabel)
            }
            // Gloss across the label and body that slides as it turns.
            Canvas(Modifier.fillMaxSize()) { drawGloss(spec, angle) }
            }
        }
    }
}

private fun outline(spec: CartSpec, s: Size): Path {
    val w = s.width
    val h = s.height
    val r = spec.corner * w
    val path = Path()
    if (spec.cutTopRight > 0f || spec.cutTopLeft > 0f || spec.topInset > 0f) {
        val cr = spec.cutTopRight * w
        val cl = spec.cutTopLeft * w
        val ti = spec.topInset * w
        path.moveTo(ti + cl, 0f)
        path.lineTo(w - ti - cr, 0f)
        path.lineTo(w - ti, cr)                     // cut corner (or none)
        if (ti > 0f) path.lineTo(w, h * 0.18f)      // N64 shoulder slope
        path.lineTo(w, h - r)
        path.quadraticTo(w, h, w - r, h)
        path.lineTo(r, h)
        path.quadraticTo(0f, h, 0f, h - r)
        if (ti > 0f) path.lineTo(0f, h * 0.18f)
        path.lineTo(ti, cl)
        path.close()
    } else {
        path.addRoundRect(RoundRect(0f, 0f, w, h, CornerRadius(r, r)))
    }
    return path
}

private fun DrawScope.drawCartBody(spec: CartSpec, angle: Float, back: Boolean = false) {
    val body = outline(spec, size)
    val depth = size.width * 0.06f
    // Thickness: a darker copy shifted away from the viewer.
    val dx = if (angle >= 0f) -depth else depth
    for (i in 6 downTo 1) {
        translate(dx * i / 6f, depth * 0.35f * i / 6f) {
            drawPath(body, lerpColor(spec.body, Color.Black, 0.55f - i * 0.03f))
        }
    }
    // Front face, lit from the top-left.
    drawPath(
        body,
        Brush.linearGradient(
            listOf(lerpColor(spec.body, Color.White, 0.22f), spec.body, lerpColor(spec.body, Color.Black, 0.28f)),
            start = Offset.Zero,
            end = Offset(size.width, size.height),
        ),
    )
    drawPath(body, Color.White.copy(alpha = 0.18f), style = Stroke(width = size.width * 0.008f))
    if (back) {
        // The back: a plain panel with a screw and a few moulded ridges.
        val w = size.width; val h = size.height
        val groove = lerpColor(spec.body, Color.Black, 0.35f)
        drawRoundRect(groove.copy(alpha = 0.5f), Offset(w * 0.18f, h * 0.18f), Size(w * 0.64f, h * 0.46f), CornerRadius(w * 0.03f, w * 0.03f), style = Stroke(width = w * 0.01f))
        drawCircle(groove, radius = w * 0.035f, center = Offset(w * 0.5f, h * 0.41f))
        for (i in 0 until 4) drawLine(groove, Offset(w * 0.3f, h * (0.74f + i * 0.045f)), Offset(w * 0.7f, h * (0.74f + i * 0.045f)), strokeWidth = h * 0.012f)
        return
    }

    val w = size.width
    val h = size.height
    val groove = lerpColor(spec.body, Color.Black, 0.35f)
    val shine = lerpColor(spec.body, Color.White, 0.25f)
    fun ridge(x0: Float, y: Float, x1: Float) {
        drawLine(groove, Offset(x0 * w, y * h), Offset(x1 * w, y * h), strokeWidth = h * 0.012f)
        drawLine(shine, Offset(x0 * w, y * h + h * 0.012f), Offset(x1 * w, y * h + h * 0.012f), strokeWidth = h * 0.006f)
    }

    if (spec.disc) {
        // Jewel case: dark spine with ridges, clear plastic rim.
        drawRect(Color(0xFF0C0C0E), Offset.Zero, Size(w * 0.1f, h))
        for (i in 0 until 14) {
            val y = h * (0.06f + i * 0.065f)
            drawLine(Color.White.copy(alpha = 0.12f), Offset(w * 0.02f, y), Offset(w * 0.08f, y), strokeWidth = h * 0.006f)
        }
        drawRect(Color.White.copy(alpha = 0.08f), Offset(w * 0.1f, 0f), Size(w * 0.9f, h), style = Stroke(width = w * 0.02f))
        return
    }

    when {
        spec.cutTopRight > 0f -> for (i in 0 until 5) ridge(0.22f, 0.78f + i * 0.035f, 0.78f)          // Game Boy grips
        spec.topInset > 0f -> for (i in 0 until 11) {                                                    // N64 back grooves
            val x = 0.2f + i * 0.06f
            drawLine(groove, Offset(x * w, h * 0.72f), Offset(x * w, h * 0.94f), strokeWidth = w * 0.012f)
        }
        spec.aspect < 1f -> for (i in 0 until 5) ridge(0.08f, 0.04f + i * 0.04f, 0.92f)                 // NES top ridges
        spec.aspect > 1.4f -> for (i in 0 until 3) ridge(0.3f, 0.82f + i * 0.05f, 0.7f)                 // GBA grips
        spec.cutTopLeft > 0f -> for (i in 0 until 3) ridge(0.3f, 0.87f + i * 0.035f, 0.7f)              // DS card grips
        else -> {                                                                                       // SNES side grips
            for (i in 0 until 6) {
                val y = 0.22f + i * 0.09f
                drawLine(groove, Offset(w * 0.04f, y * h), Offset(w * 0.11f, y * h), strokeWidth = h * 0.014f)
                drawLine(groove, Offset(w * 0.89f, y * h), Offset(w * 0.96f, y * h), strokeWidth = h * 0.014f)
            }
            ridge(0.3f, 0.82f, 0.7f)
        }
    }
    // Recess around the label.
    val l = spec.label
    drawRoundRect(
        groove.copy(alpha = 0.6f),
        topLeft = Offset((l.x - 0.015f) * w, (l.y - 0.015f) * h),
        size = Size((l.w + 0.03f) * w, (l.h + 0.03f) * h),
        cornerRadius = CornerRadius(w * 0.02f, w * 0.02f),
        style = Stroke(width = w * 0.012f),
    )
}

private fun DrawScope.drawGloss(spec: CartSpec, angle: Float) {
    val shift = (angle / 30f).coerceIn(-1f, 1f)
    val center = size.width * (0.35f - shift * 0.35f)
    drawPath(
        outline(spec, size),
        Brush.linearGradient(
            listOf(Color.Transparent, Color.White.copy(alpha = 0.16f), Color.Transparent),
            start = Offset(center - size.width * 0.35f, 0f),
            end = Offset(center + size.width * 0.35f, size.height),
        ),
    )
}
