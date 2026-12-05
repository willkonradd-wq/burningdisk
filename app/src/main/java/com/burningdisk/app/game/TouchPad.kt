package com.burningdisk.app.game

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.burningdisk.app.data.PadStyle
import com.swordfish.libretrodroid.GLRetroView
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Where touch input goes. Implemented by the game screen. */
interface PadSink {
    fun key(keyCode: Int, pressed: Boolean)
    fun motion(source: Int, x: Float, y: Float)
}

// Base colours; the whole pad is faded by the user's opacity setting.
private val Fill = Color.White.copy(alpha = 0.22f)
private val FillPressed = Color.White.copy(alpha = 0.58f)
private val Edge = Color.White.copy(alpha = 0.48f)
private val Label = Color.White

/** How the pad looks and feels, from Settings. */
data class PadLook(val opacity: Float = 0.75f, val haptics: Boolean = true)

val LocalPadLook = staticCompositionLocalOf { PadLook() }

private data class Face(val label: String, val key: Int)

/** Full on-screen controller for a system, drawn over the game. */
@Composable
fun TouchPad(style: PadStyle, sink: PadSink, modifier: Modifier = Modifier) {
    val look = LocalPadLook.current
    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer { alpha = look.opacity }
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        when (style) {
            PadStyle.NES, PadStyle.GB -> {
                DPad(sink, Modifier.align(Alignment.BottomStart))
                TwoButtons(Face("B", KeyEvent.KEYCODE_BUTTON_B), Face("A", KeyEvent.KEYCODE_BUTTON_A), sink, Modifier.align(Alignment.BottomEnd))
                StartSelect(sink)
            }
            PadStyle.GBA -> {
                DPad(sink, Modifier.align(Alignment.BottomStart))
                TwoButtons(Face("B", KeyEvent.KEYCODE_BUTTON_B), Face("A", KeyEvent.KEYCODE_BUTTON_A), sink, Modifier.align(Alignment.BottomEnd))
                Shoulders(listOf(Face("L", KeyEvent.KEYCODE_BUTTON_L1)), listOf(Face("R", KeyEvent.KEYCODE_BUTTON_R1)), sink)
                StartSelect(sink)
            }
            PadStyle.SNES, PadStyle.NDS -> {
                DPad(sink, Modifier.align(Alignment.BottomStart))
                Diamond(
                    top = Face("X", KeyEvent.KEYCODE_BUTTON_X),
                    right = Face("A", KeyEvent.KEYCODE_BUTTON_A),
                    bottom = Face("B", KeyEvent.KEYCODE_BUTTON_B),
                    left = Face("Y", KeyEvent.KEYCODE_BUTTON_Y),
                    sink = sink,
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
                Shoulders(listOf(Face("L", KeyEvent.KEYCODE_BUTTON_L1)), listOf(Face("R", KeyEvent.KEYCODE_BUTTON_R1)), sink)
                StartSelect(sink)
            }
            PadStyle.PSX -> {
                DPad(sink, Modifier.align(Alignment.BottomStart))
                Diamond(
                    top = Face("△", KeyEvent.KEYCODE_BUTTON_X),
                    right = Face("○", KeyEvent.KEYCODE_BUTTON_A),
                    bottom = Face("✕", KeyEvent.KEYCODE_BUTTON_B),
                    left = Face("□", KeyEvent.KEYCODE_BUTTON_Y),
                    sink = sink,
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
                Shoulders(
                    listOf(Face("L2", KeyEvent.KEYCODE_BUTTON_L2), Face("L1", KeyEvent.KEYCODE_BUTTON_L1)),
                    listOf(Face("R1", KeyEvent.KEYCODE_BUTTON_R1), Face("R2", KeyEvent.KEYCODE_BUTTON_R2)),
                    sink,
                )
                StartSelect(sink)
            }
            PadStyle.N64 -> {
                // mupen64plus-next: A = RetroPad B, B = RetroPad Y, Z = L2, C buttons = right stick.
                Stick(sink, GLRetroView.MOTION_SOURCE_ANALOG_LEFT, Modifier.align(Alignment.BottomStart))
                N64Right(sink, Modifier.align(Alignment.BottomEnd))
                Shoulders(
                    listOf(Face("L", KeyEvent.KEYCODE_BUTTON_L1), Face("Z", KeyEvent.KEYCODE_BUTTON_L2)),
                    listOf(Face("R", KeyEvent.KEYCODE_BUTTON_R1)),
                    sink,
                )
                StartSelect(sink, showSelect = false)
            }
        }
    }
}

// ------------------------------------------------------------------ pieces

/** A press-and-hold button. Each one tracks its own finger, so several can be held at once. */
@Composable
private fun PadButton(
    label: String,
    size: Dp,
    shape: Shape = CircleShape,
    width: Dp = size,
    fontSize: Int = 18,
    onChange: (Boolean) -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val vibrate = LocalPadLook.current.haptics
    Box(
        Modifier
            .size(width = width, height = size)
            .clip(shape)
            .background(if (pressed) FillPressed else Fill)
            .border(1.5.dp, Edge, shape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    if (vibrate) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onChange(true)
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                    pressed = false
                    onChange(false)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Text(label, color = Label, fontSize = fontSize.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun KeyButton(face: Face, sink: PadSink, size: Dp = 60.dp, shape: Shape = CircleShape, width: Dp = size, fontSize: Int = 18) {
    PadButton(face.label, size, shape, width, fontSize) { sink.key(face.key, it) }
}

@Composable
private fun TwoButtons(b: Face, a: Face, sink: PadSink, modifier: Modifier) {
    Box(modifier.size(width = 170.dp, height = 130.dp)) {
        Box(Modifier.align(Alignment.BottomStart)) { KeyButton(b, sink, 68.dp) }
        Box(Modifier.align(Alignment.TopEnd)) { KeyButton(a, sink, 68.dp) }
    }
}

@Composable
private fun Diamond(top: Face, right: Face, bottom: Face, left: Face, sink: PadSink, modifier: Modifier) {
    Box(modifier.size(168.dp)) {
        Box(Modifier.align(Alignment.TopCenter)) { KeyButton(top, sink, 56.dp) }
        Box(Modifier.align(Alignment.CenterEnd)) { KeyButton(right, sink, 56.dp) }
        Box(Modifier.align(Alignment.BottomCenter)) { KeyButton(bottom, sink, 56.dp) }
        Box(Modifier.align(Alignment.CenterStart)) { KeyButton(left, sink, 56.dp) }
    }
}

@Composable
private fun BoxScope.Shoulders(left: List<Face>, right: List<Face>, sink: PadSink) {
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.align(Alignment.TopStart), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        left.forEach { KeyButton(it, sink, size = 42.dp, shape = shape, width = 84.dp, fontSize = 15) }
    }
    Row(Modifier.align(Alignment.TopEnd), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        right.forEach { KeyButton(it, sink, size = 42.dp, shape = shape, width = 84.dp, fontSize = 15) }
    }
}

@Composable
private fun BoxScope.StartSelect(sink: PadSink, showSelect: Boolean = true) {
    val shape = RoundedCornerShape(50)
    Row(Modifier.align(Alignment.BottomCenter), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (showSelect) KeyButton(Face("SELECT", KeyEvent.KEYCODE_BUTTON_SELECT), sink, size = 30.dp, shape = shape, width = 74.dp, fontSize = 10)
        KeyButton(Face("START", KeyEvent.KEYCODE_BUTTON_START), sink, size = 30.dp, shape = shape, width = 74.dp, fontSize = 10)
    }
}

/** 8-way d-pad: one finger, slide to change direction. */
@Composable
private fun DPad(sink: PadSink, modifier: Modifier, size: Dp = 160.dp) {
    var dir by remember { mutableStateOf(IntOffset(0, 0)) }
    val haptics = LocalHapticFeedback.current
    val vibrate = LocalPadLook.current.haptics
    Box(
        modifier
            .size(size)
            .pointerInput(Unit) {
                fun update(pos: Offset) {
                    val cx = this.size.width / 2f
                    val cy = this.size.height / 2f
                    val dx = pos.x - cx
                    val dy = pos.y - cy
                    val dead = this.size.width * 0.12f
                    val next = if (hypot(dx, dy) < dead) IntOffset(0, 0) else {
                        // Split the circle into 8 slices of 45°.
                        val angle = Math.toDegrees(atan2(dy, dx).toDouble())
                        val slice = ((angle + 360 + 22.5) % 360 / 45).toInt()
                        when (slice) {
                            0 -> IntOffset(1, 0); 1 -> IntOffset(1, 1); 2 -> IntOffset(0, 1); 3 -> IntOffset(-1, 1)
                            4 -> IntOffset(-1, 0); 5 -> IntOffset(-1, -1); 6 -> IntOffset(0, -1); else -> IntOffset(1, -1)
                        }
                    }
                    if (next != dir) {
                        if (vibrate && next != IntOffset(0, 0)) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        dir = next
                        sink.motion(GLRetroView.MOTION_SOURCE_DPAD, next.x.toFloat(), next.y.toFloat())
                    }
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    update(down.position)
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
                        if (change.pressed) update(change.position)
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                    dir = IntOffset(0, 0)
                    sink.motion(GLRetroView.MOTION_SOURCE_DPAD, 0f, 0f)
                }
            },
    ) {
        val arm = size / 3
        val shape = RoundedCornerShape(8.dp)
        fun on(x: Int, y: Int) = (x != 0 && dir.x == x) || (y != 0 && dir.y == y)
        Box(Modifier.align(Alignment.TopCenter).size(arm).clip(shape).background(if (on(0, -1)) FillPressed else Fill).border(1.5.dp, Edge, shape))
        Box(Modifier.align(Alignment.BottomCenter).size(arm).clip(shape).background(if (on(0, 1)) FillPressed else Fill).border(1.5.dp, Edge, shape))
        Box(Modifier.align(Alignment.CenterStart).size(arm).clip(shape).background(if (on(-1, 0)) FillPressed else Fill).border(1.5.dp, Edge, shape))
        Box(Modifier.align(Alignment.CenterEnd).size(arm).clip(shape).background(if (on(1, 0)) FillPressed else Fill).border(1.5.dp, Edge, shape))
        Box(Modifier.align(Alignment.Center).size(arm).background(Fill))
    }
}

/** Analog stick (N64). Sends -1..1 on both axes. */
@Composable
private fun Stick(sink: PadSink, source: Int, modifier: Modifier, size: Dp = 160.dp) {
    var knob by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Fill)
            .border(1.5.dp, Edge, CircleShape)
            .pointerInput(Unit) {
                val radius = this.size.width / 2f
                fun update(pos: Offset) {
                    var dx = (pos.x - radius) / radius
                    var dy = (pos.y - radius) / radius
                    val len = hypot(dx, dy)
                    if (len > 1f) { dx /= len; dy /= len }
                    knob = Offset(dx, dy)
                    sink.motion(source, dx, dy)
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    update(down.position)
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
                        if (change.pressed) update(change.position)
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                    knob = Offset.Zero
                    sink.motion(source, 0f, 0f)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val travel = size / 2 - 32.dp
        Box(
            Modifier
                .offset { IntOffset((knob.x * travel.toPx()).roundToInt(), (knob.y * travel.toPx()).roundToInt()) }
                .size(64.dp)
                .clip(CircleShape)
                .background(FillPressed),
        )
    }
}

/** N64 right side: big A and B plus the four C buttons (sent as the right stick). */
@Composable
private fun N64Right(sink: PadSink, modifier: Modifier) {
    var c by remember { mutableStateOf(IntOffset(0, 0)) }
    fun setC(x: Int, y: Int, pressed: Boolean) {
        c = if (pressed) IntOffset(if (x != 0) x else c.x, if (y != 0) y else c.y)
        else IntOffset(if (x != 0 && c.x == x) 0 else c.x, if (y != 0 && c.y == y) 0 else c.y)
        sink.motion(GLRetroView.MOTION_SOURCE_ANALOG_RIGHT, c.x.toFloat(), c.y.toFloat())
    }
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            KeyButton(Face("B", KeyEvent.KEYCODE_BUTTON_Y), sink, 58.dp)
            Spacer(Modifier.height(10.dp))
            Row {
                Spacer(Modifier.width(30.dp))
                KeyButton(Face("A", KeyEvent.KEYCODE_BUTTON_B), sink, 66.dp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.size(130.dp)) {
            Box(Modifier.align(Alignment.TopCenter)) { PadButton("C▲", 42.dp, fontSize = 12) { setC(0, -1, it) } }
            Box(Modifier.align(Alignment.BottomCenter)) { PadButton("C▼", 42.dp, fontSize = 12) { setC(0, 1, it) } }
            Box(Modifier.align(Alignment.CenterStart)) { PadButton("C◀", 42.dp, fontSize = 12) { setC(-1, 0, it) } }
            Box(Modifier.align(Alignment.CenterEnd)) { PadButton("C▶", 42.dp, fontSize = 12) { setC(1, 0, it) } }
        }
    }
}

@Suppress("unused")
private fun near(a: Float, b: Float) = abs(a - b) < 0.001f
