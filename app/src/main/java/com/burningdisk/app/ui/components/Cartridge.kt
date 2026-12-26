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
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.draw.drawWithContent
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
import androidx.compose.ui.graphics.drawscope.scale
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
    val depth: Float = 0.12f,    // thickness, as a fraction of the width
)

private data class RectF(val x: Float, val y: Float, val w: Float, val h: Float)

private fun specFor(system: GameSystem): CartSpec = when (system) {
    GameSystem.GB -> CartSpec(0.88f, Color(0xFFB9B8B1), RectF(0.12f, 0.12f, 0.76f, 0.56f), 0.05f, cutTopRight = 0.12f, depth = 0.11f)
    GameSystem.GBC -> CartSpec(0.88f, Color(0xFF34343B), RectF(0.12f, 0.12f, 0.76f, 0.56f), 0.05f, cutTopRight = 0.12f, depth = 0.11f)
    GameSystem.GBA -> CartSpec(1.55f, Color(0xFF4C4C59), RectF(0.08f, 0.13f, 0.84f, 0.62f), 0.07f, depth = 0.08f)
    GameSystem.NES -> CartSpec(0.9f, Color(0xFF8C8C8C), RectF(0.1f, 0.27f, 0.8f, 0.66f), 0.03f, depth = 0.2f)
    GameSystem.SNES -> CartSpec(1.22f, Color(0xFFA7A7B2), RectF(0.17f, 0.11f, 0.66f, 0.6f), 0.09f, depth = 0.15f)
    GameSystem.N64 -> CartSpec(1.3f, Color(0xFF3C3C42), RectF(0.12f, 0.1f, 0.76f, 0.55f), 0.05f, topInset = 0.06f, depth = 0.16f)
    GameSystem.NDS -> CartSpec(1.06f, Color(0xFF2C2C31), RectF(0.08f, 0.1f, 0.84f, 0.72f), 0.06f, cutTopLeft = 0.1f, depth = 0.06f)
    GameSystem.PSX -> CartSpec(1f, Color(0xFF16161A), RectF(0.11f, 0.03f, 0.86f, 0.94f), 0.02f, disc = true, depth = 0.1f)
}

/**
 * The game as a solid 3D cartridge (or disc case for PS1): a box with the label on
 * the front, a moulded back and four lit sides, drawn in perspective. [tilt] turns
 * it left/right and [pitch] up/down, in degrees; when [idle] it sways gently.
 *
 * The front and back are drawn flat once into graphics layers, then each frame they're
 * warped onto the box's faces (a perspective matrix per face) and the visible sides are
 * filled in, lit from the top left. Faces turned away are skipped, which is all a box
 * needs to look right from any angle.
 */
@Composable
fun CartridgeArt(game: Game, modifier: Modifier = Modifier, tilt: Float = 0f, pitch: Float = 0f, idle: Boolean = false, systemLabel: Boolean = false) {
    val spec = specFor(game.system)
    val sway = if (idle) {
        val t = rememberInfiniteTransition(label = "sway")
        val v by t.animateFloat(-7f, 7f, infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Reverse), label = "sway")
        v
    } else 0f
    val yaw = tilt + sway
    val tip = 6f + pitch

    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        // Fit the cart into the space, leaving room for its thickness and perspective.
        val boxW = maxWidth * 0.84f
        val boxH = maxHeight * 0.84f
        val w = if (boxW / boxH > spec.aspect) boxH * spec.aspect else boxW
        val h = if (boxW / boxH > spec.aspect) boxH else boxW / spec.aspect
        val front = rememberGraphicsLayer()
        val back = rememberGraphicsLayer()

        // The two faces, recorded flat (never drawn here directly).
        Box(Modifier.size(w, h).drawWithContent { front.record { this@drawWithContent.drawContent() } }) {
            Canvas(Modifier.fillMaxSize()) { drawCartBody(spec, back = false) }
            val l = spec.label
            Box(
                Modifier
                    .offset(w * l.x, h * l.y)
                    .size(w * l.w, h * l.h)
                    .clip(RoundedCornerShape(if (spec.disc) 1.dp else 3.dp)),
            ) {
                GameArt(game.title, game.system, game.isHack, Modifier.fillMaxSize(), coverPath = game.coverPath, corner = 0.dp, systemLabel = systemLabel)
            }
        }
        Box(Modifier.size(w, h).drawWithContent { back.record { this@drawWithContent.drawContent() } }) {
            // Drawn mirrored, so seen from behind the cut corners land on the right side.
            Canvas(Modifier.fillMaxSize()) { scale(-1f, 1f) { drawCartBody(spec, back = true) } }
        }

        Canvas(Modifier.fillMaxSize()) {
            drawCart3D(spec, front, back, w.toPx(), h.toPx(), yaw, tip)
        }
    }
}

private class V3(val x: Float, val y: Float, val z: Float)

private fun DrawScope.drawCart3D(spec: CartSpec, front: GraphicsLayer, back: GraphicsLayer, w: Float, h: Float, yawDeg: Float, pitchDeg: Float) {
    val d = w * spec.depth
    val yaw = Math.toRadians(yawDeg.toDouble())
    val pit = Math.toRadians(pitchDeg.toDouble())
    val cy = kotlin.math.cos(yaw).toFloat(); val sy = kotlin.math.sin(yaw).toFloat()
    val cp = kotlin.math.cos(pit).toFloat(); val sp = kotlin.math.sin(pit).toFloat()
    fun rot(x: Float, y: Float, z: Float): V3 {
        val x1 = x * cy + z * sy
        val z1 = -x * sy + z * cy
        return V3(x1, y * cp - z1 * sp, y * sp + z1 * cp)
    }
    val cam = 3.4f * maxOf(w, h)
    val center = Offset(size.width / 2f, size.height / 2f)
    fun proj(v: V3): Offset { val f = cam / (cam + v.z); return Offset(center.x + v.x * f, center.y + v.y * f) }

    val hw = w / 2; val hh = h / 2; val hd = d / 2
    // Corners as seen from outside each face: top-left, top-right, bottom-right, bottom-left.
    val frontQ = listOf(rot(-hw, -hh, -hd), rot(hw, -hh, -hd), rot(hw, hh, -hd), rot(-hw, hh, -hd))
    val backQ = listOf(rot(hw, -hh, hd), rot(-hw, -hh, hd), rot(-hw, hh, hd), rot(hw, hh, hd))
    // Side walls: one strip per edge of the silhouette, so cut and rounded corners
    // get matching bevelled edges. Each wall's outward normal comes from its edge.
    val outlinePts = outlinePoints(spec, w, h).map { Offset(it.x - hw, it.y - hh) }
    val sides = outlinePts.indices.map { i ->
        val p0 = outlinePts[i]
        val p1 = outlinePts[(i + 1) % outlinePts.size]
        val ex = p1.x - p0.x; val ey = p1.y - p0.y
        val len = kotlin.math.sqrt(ex * ex + ey * ey).coerceAtLeast(0.0001f)
        listOf(rot(p0.x, p0.y, -hd), rot(p1.x, p1.y, -hd), rot(p1.x, p1.y, hd), rot(p0.x, p0.y, hd)) to rot(ey / len, -ex / len, 0f)
    }.filter { (q, _) -> q[0] != q[1] }
    // Light from the top left, slightly in front.
    val lx = -0.45f; val ly = -0.6f; val lz = -0.66f
    fun lit(n: V3) = (n.x * lx + n.y * ly + n.z * lz).coerceIn(0f, 1f)
    fun facing(n: V3) = n.z < -0.001f

    // Soft shadow on the "floor" under the cart.
    drawOval(
        androidx.compose.ui.graphics.Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent)),
        topLeft = Offset(center.x - w * 0.55f, center.y + h * 0.42f),
        size = Size(w * 1.1f, h * 0.18f),
    )

    for ((quad, n) in sides.filter { facing(it.second) }.sortedByDescending { (q, _) -> q.sumOf { it.z.toDouble() } }) {
        val p = quad.map(::proj)
        val path = Path().apply { moveTo(p[0].x, p[0].y); p.drop(1).forEach { lineTo(it.x, it.y) }; close() }
        val shade = 0.28f + 0.5f * lit(n)
        val c = lerpColor(Color.Black, spec.body, shade)
        drawPath(path, c)
        drawPath(path, c, style = Stroke(width = 1.5f))   // seal hairline gaps between strips
    }

    val frontN = rot(0f, 0f, -1f)
    val (quad, layer, n) = if (facing(frontN)) Triple(frontQ, front, frontN) else Triple(backQ, back, rot(0f, 0f, 1f))
    val dst = quad.map(::proj)
    val m = android.graphics.Matrix()
    val ok = m.setPolyToPoly(
        floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0,
        floatArrayOf(dst[0].x, dst[0].y, dst[1].x, dst[1].y, dst[2].x, dst[2].y, dst[3].x, dst[3].y), 0, 4,
    )
    if (!ok) return
    val canvas = drawContext.canvas.nativeCanvas
    canvas.save()
    canvas.concat(m)
    drawLayer(layer)
    // Light the face: darker as it turns away, with a gloss that slides across it.
    drawPath(outline(spec, Size(w, h)), Color.Black.copy(alpha = (1f - (0.55f + 0.45f * lit(n))) * 0.8f))
    val shift = (yawDeg / 40f).coerceIn(-1.2f, 1.2f)
    val gx = w * (0.35f - shift * 0.35f)
    drawPath(
        outline(spec, Size(w, h)),
        androidx.compose.ui.graphics.Brush.linearGradient(
            listOf(Color.Transparent, Color.White.copy(alpha = 0.14f), Color.Transparent),
            start = Offset(gx - w * 0.35f, 0f),
            end = Offset(gx + w * 0.35f, h),
        ),
    )
    canvas.restore()
}

/**
 * The cart's silhouette as a closed list of points (clockwise from the top left),
 * with rounded corners broken into short steps. The front, back and the 3D side
 * walls are all built from these same points, so the edges follow every cut corner.
 */
private fun outlinePoints(spec: CartSpec, w: Float, h: Float): List<Offset> {
    val r = spec.corner * w
    val cr = spec.cutTopRight * w
    val cl = spec.cutTopLeft * w
    val ti = spec.topInset * w
    val pts = ArrayList<Offset>()
    fun arc(cx: Float, cy: Float, from: Double) {
        if (r <= 0.5f) { pts += Offset(cx + r * kotlin.math.cos(from + Math.PI / 4).toFloat() * 1.41f, cy + r * kotlin.math.sin(from + Math.PI / 4).toFloat() * 1.41f); return }
        for (k in 0..5) {
            val a = from + k / 5.0 * Math.PI / 2
            pts += Offset(cx + r * kotlin.math.cos(a).toFloat(), cy + r * kotlin.math.sin(a).toFloat())
        }
    }
    val shaped = cr > 0f || cl > 0f || ti > 0f
    if (!shaped) {
        arc(w - r, r, -Math.PI / 2)        // top right
        arc(w - r, h - r, 0.0)             // bottom right
        arc(r, h - r, Math.PI / 2)         // bottom left
        arc(r, r, Math.PI)                 // top left
        return pts
    }
    // Same shape as the outline path: straight cuts and N64 shoulders, rounded bottom.
    pts += Offset(ti + cl, 0f)
    pts += Offset(w - ti - cr, 0f)
    if (cr > 0f || ti > 0f) pts += Offset(w - ti, cr)
    if (ti > 0f) pts += Offset(w, h * 0.18f)
    arc(w - r, h - r, 0.0)
    arc(r, h - r, Math.PI / 2)
    if (ti > 0f) pts += Offset(0f, h * 0.18f)
    if (cl > 0f || ti > 0f) pts += Offset(ti, cl)
    return pts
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

private fun DrawScope.drawCartBody(spec: CartSpec, back: Boolean = false) {
    val body = outline(spec, size)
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
