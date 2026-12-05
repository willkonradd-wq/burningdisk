package com.burningdisk.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.burningdisk.app.data.GameSystem
import com.burningdisk.app.ui.theme.Bd
import kotlin.math.PI
import kotlin.math.sin

/** The PS4-style animated wave backdrop, in red. [tint] shifts toward the focused game. */
@Composable
fun WaveBackground(tint: Color = Bd.Ember, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit = {}) {
    val t = rememberInfiniteTransition(label = "waves")
    val phase by t.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.verticalGradient(
                    0f to Bd.Night,
                    0.55f to Bd.Deep,
                    1f to lerpColor(Bd.Deep, tint, 0.55f),
                ),
            )
            drawRect(
                Brush.radialGradient(
                    listOf(tint.copy(alpha = 0.35f), Color.Transparent),
                    center = Offset(size.width * 0.2f, size.height * 0.15f),
                    radius = size.width * 0.7f,
                ),
            )
            wave(phase, 0.62f, 0.08f, 1.3f, Color.White.copy(alpha = 0.10f), 2.2f)
            wave(phase * 1.4f + 1f, 0.66f, 0.06f, 1.9f, tint.copy(alpha = 0.40f), 1.4f)
            wave(-phase + 2f, 0.70f, 0.05f, 1.1f, Bd.Flame.copy(alpha = 0.22f), 1.0f)
            wave(phase * 0.7f + 4f, 0.74f, 0.07f, 2.4f, Color.White.copy(alpha = 0.06f), 3.2f)
        }
        content()
    }
}

private fun DrawScope.wave(phase: Float, baseline: Float, amp: Float, freq: Float, color: Color, thickness: Float) {
    val w = size.width
    val h = size.height
    val top = Path()
    val steps = 64
    for (i in 0..steps) {
        val x = w * i / steps
        val y = h * baseline + h * amp * sin(freq * 2 * PI.toFloat() * i / steps + phase)
        if (i == 0) top.moveTo(x, y) else top.lineTo(x, y)
    }
    for (i in steps downTo 0) {
        val x = w * i / steps
        val y = h * baseline + h * amp * sin(freq * 2 * PI.toFloat() * i / steps + phase + 0.6f) +
            h * 0.012f * thickness
        top.lineTo(x, y)
    }
    top.close()
    drawPath(top, color)
}

fun lerpColor(a: Color, b: Color, f: Float) = Color(
    red = a.red + (b.red - a.red) * f,
    green = a.green + (b.green - a.green) * f,
    blue = a.blue + (b.blue - a.blue) * f,
    alpha = a.alpha + (b.alpha - a.alpha) * f,
)

/** Generated cover art: system colour, big initials, system badge, flame for hacks. */
@Composable
fun GameArt(title: String, system: GameSystem, isHack: Boolean, modifier: Modifier = Modifier, focused: Boolean = false) {
    val initials = title.split(' ', '-', ':')
        .filter { it.isNotBlank() && it.first().isLetterOrDigit() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifEmpty { "?" }
    Box(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(
                Brush.linearGradient(
                    listOf(lerpColor(system.accent, Color.White, 0.15f), lerpColor(system.accent, Color.Black, 0.55f)),
                ),
            )
            .then(if (focused) Modifier.border(2.dp, Color.White, RoundedCornerShape(6.dp)) else Modifier),
    ) {
        Text(
            initials,
            modifier = Modifier.align(Alignment.Center),
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            system.shortName,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .padding(horizontal = 5.dp, vertical = 1.dp),
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
        )
        if (isHack) {
            Icon(
                Icons.Filled.LocalFireDepartment,
                contentDescription = "ROM hack",
                tint = Bd.Gold,
                modifier = Modifier.align(Alignment.TopEnd).padding(5.dp),
            )
        }
    }
}

@Composable
fun TagChip(text: String, modifier: Modifier = Modifier, strong: Boolean = false) {
    Text(
        text,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (strong) Bd.Flame.copy(alpha = 0.85f) else Bd.Glass)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        color = Color.White,
        fontSize = 11.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
}

/** Translucent rounded panel used for the PS4-style info cards. */
@Composable
fun GlassPanel(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Bd.Panel)
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
            .padding(14.dp),
        content = content,
    )
}
