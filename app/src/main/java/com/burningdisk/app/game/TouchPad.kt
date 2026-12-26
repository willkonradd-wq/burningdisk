package com.burningdisk.app.game

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.burningdisk.app.data.PadLayout
import com.burningdisk.app.data.PadStyle
import com.burningdisk.app.data.Placement
import com.burningdisk.app.ui.theme.Bd
import com.swordfish.libretrodroid.GLRetroView
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Where touch input goes. Implemented by the game screen. */
interface PadSink {
    fun key(keyCode: Int, pressed: Boolean)
    fun motion(source: Int, x: Float, y: Float)

    /** Current game speed (1, 2 or 3) and the speed button's action. */
    val speed: Int
    fun cycleSpeed()

    /** Whether game sound is off, and the sound button's action. */
    val muted: Boolean
    fun toggleAudio()
}

/** How the pad looks and feels, from Settings. */
data class PadLook(val opacity: Float = 0.75f, val haptics: Boolean = true, val feel: GameHaptics? = null)

val LocalPadLook = staticCompositionLocalOf { PadLook() }

private data class Face(val label: String, val key: Int)

/** One movable piece of the on-screen controller. */
class PadControl(
    val id: String,
    val label: String,
    val default: Placement,
    val content: @Composable () -> Unit,
)

/** Hooks for layout editing. When present, controls are dragged and selected instead of pressed. */
class PadEditor(
    val selected: String?,
    val onSelect: (String) -> Unit,
    val onChange: (String, Placement) -> Unit,
)

/** The controls each console gets, with their built-in spots. */
fun padControls(style: PadStyle, sink: PadSink): List<PadControl> {
    val dpad = PadControl("dpad", "D-pad", Placement(0f, 1f)) { DPad(sink) }
    val startSelect = PadControl("startselect", "Start / Select", Placement(0.5f, 1f)) { StartSelect(sink) }
    // Consoles with two buttons per shoulder (N64 L/Z, PS1 L1/L2) fill the top row, so
    // speed and sound drop just below it instead of sitting on top of Z / L1.
    val wideShoulders = style == PadStyle.N64 || style == PadStyle.PSX
    val speed = PadControl("speed", "Speed 1× 2× 3×", if (wideShoulders) Placement(0.4f, 0.1f) else Placement(0.3f, 0f)) { SpeedButton(sink) }
    val audio = PadControl("audio", "Sound on/off", if (wideShoulders) Placement(0.6f, 0.1f) else Placement(0.7f, 0f)) { AudioButton(sink) }
    fun shoulder(id: String, label: String, x: Float, faces: List<Face>) =
        PadControl(id, label, Placement(x, 0f)) { ShoulderRow(faces, sink) }
    val l1 = Face("L", KeyEvent.KEYCODE_BUTTON_L1)
    val r1 = Face("R", KeyEvent.KEYCODE_BUTTON_R1)
    val ab = PadControl("face", "A / B", Placement(1f, 1f)) {
        TwoButtons(Face("B", KeyEvent.KEYCODE_BUTTON_B), Face("A", KeyEvent.KEYCODE_BUTTON_A), sink)
    }

    return when (style) {
        PadStyle.NES, PadStyle.GB -> listOf(dpad, ab, startSelect, speed, audio)
        PadStyle.GBA -> listOf(
            dpad,
            ab,
            shoulder("l", "L button", 0f, listOf(l1)),
            shoulder("r", "R button", 1f, listOf(r1)),
            startSelect,
            speed,
            audio,
        )
        PadStyle.SNES, PadStyle.NDS -> listOf(
            dpad,
            PadControl("face", "A / B / X / Y", Placement(1f, 1f)) {
                Diamond(
                    top = Face("X", KeyEvent.KEYCODE_BUTTON_X),
                    right = Face("A", KeyEvent.KEYCODE_BUTTON_A),
                    bottom = Face("B", KeyEvent.KEYCODE_BUTTON_B),
                    left = Face("Y", KeyEvent.KEYCODE_BUTTON_Y),
                    sink = sink,
                )
            },
            shoulder("l", "L button", 0f, listOf(l1)),
            shoulder("r", "R button", 1f, listOf(r1)),
            startSelect,
            speed,
            audio,
        )
        PadStyle.PSX -> listOf(
            dpad,
            PadControl("face", "△ ○ ✕ □", Placement(1f, 1f)) {
                Diamond(
                    top = Face("△", KeyEvent.KEYCODE_BUTTON_X),
                    right = Face("○", KeyEvent.KEYCODE_BUTTON_A),
                    bottom = Face("✕", KeyEvent.KEYCODE_BUTTON_B),
                    left = Face("□", KeyEvent.KEYCODE_BUTTON_Y),
                    sink = sink,
                )
            },
            shoulder("l", "L1 / L2", 0f, listOf(Face("L2", KeyEvent.KEYCODE_BUTTON_L2), Face("L1", KeyEvent.KEYCODE_BUTTON_L1))),
            shoulder("r", "R1 / R2", 1f, listOf(Face("R1", KeyEvent.KEYCODE_BUTTON_R1), Face("R2", KeyEvent.KEYCODE_BUTTON_R2))),
            startSelect,
            speed,
            audio,
        )
        // mupen64plus-next: A = RetroPad B, B = RetroPad Y, Z = L2, C buttons = right stick.
        PadStyle.N64 -> listOf(
            PadControl("stick", "Analog stick", Placement(0f, 1f)) { Stick(sink, GLRetroView.MOTION_SOURCE_ANALOG_LEFT) },
            PadControl("face", "A / B", Placement(0.8f, 1f)) { N64AB(sink) },
            PadControl("cbuttons", "C buttons", Placement(1f, 0.6f)) { CButtons(sink) },
            shoulder("l", "L / Z", 0f, listOf(l1, Face("Z", KeyEvent.KEYCODE_BUTTON_L2))),
            shoulder("r", "R button", 1f, listOf(r1)),
            PadControl("startselect", "Start", Placement(0.5f, 1f)) { StartSelect(sink, showSelect = false) },
            speed,
            audio,
        )
    }
}

/** Full on-screen controller for a system, drawn over the game (or below it in portrait). */
@Composable
fun TouchPad(
    style: PadStyle,
    sink: PadSink,
    modifier: Modifier = Modifier,
    layout: PadLayout = emptyMap(),
    editor: PadEditor? = null,
) {
    val look = LocalPadLook.current
    val controls = remember(style, sink) { padControls(style, sink) }
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .graphicsLayer { alpha = if (editor != null) 1f else look.opacity }
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        val areaW = constraints.maxWidth
        val areaH = constraints.maxHeight
        controls.forEach { control ->
            val placement = layout[control.id] ?: control.default
            if (!placement.hidden || editor != null) {
                key(control.id) { PlacedControl(control, placement, areaW, areaH, editor) }
            }
        }
    }
}

@Composable
private fun BoxScope.PlacedControl(
    control: PadControl,
    placement: Placement,
    areaW: Int,
    areaH: Int,
    editor: PadEditor?,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    val current by rememberUpdatedState(placement)
    val currentEditor by rememberUpdatedState(editor)
    val d = LocalDensity.current
    Box(
        Modifier
            .align(BiasAlignment(placement.x * 2 - 1, placement.y * 2 - 1))
            .onSizeChanged { size = it },
    ) {
        Box(Modifier.graphicsLayer { alpha = if (placement.hidden) 0.3f else 1f }) {
            CompositionLocalProvider(LocalDensity provides Density(d.density * placement.scale, d.fontScale)) {
                control.content()
            }
        }
        if (editor != null) {
            val selected = editor.selected == control.id
            val shape = RoundedCornerShape(10.dp)
            Box(
                Modifier
                    .matchParentSize()
                    .background(if (selected) Bd.Flame.copy(alpha = 0.2f) else Color.Transparent, shape)
                    .border(if (selected) 3.dp else 1.5.dp, if (selected) Bd.Flame else Color.White.copy(alpha = 0.7f), shape)
                    .pointerInput(control.id) {
                        detectTapGestures { currentEditor?.onSelect(control.id) }
                    }
                    .pointerInput(control.id, areaW, areaH) {
                        detectDragGestures(onDragStart = { currentEditor?.onSelect(control.id) }) { change, drag ->
                            change.consume()
                            val p = current
                            val freeW = (areaW - size.width).coerceAtLeast(1)
                            val freeH = (areaH - size.height).coerceAtLeast(1)
                            currentEditor?.onChange(
                                control.id,
                                p.copy(
                                    x = (p.x + drag.x / freeW).coerceIn(0f, 1f),
                                    y = (p.y + drag.y / freeH).coerceIn(0f, 1f),
                                ),
                            )
                        }
                    },
            )
            Text(
                if (placement.hidden) "${control.label} · hidden" else control.label,
                color = Color.White,
                fontSize = 10.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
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
    val feel = LocalPadLook.current.feel
    val skin = LocalPadSkin.current
    val currentOnChange by rememberUpdatedState(onChange)
    Box(
        Modifier
            .size(width = width, height = size)
            .clip(shape)
            .background(if (pressed) skin.pressed else skin.fillFor(label))
            .border(1.5.dp, skin.edge, shape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    if (vibrate) LocalFeel.press(feel, haptics)
                    currentOnChange(true)
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                    pressed = false
                    currentOnChange(false)
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = skin.textFor(label), fontSize = fontSize.sp, fontWeight = FontWeight.Bold)
    }
}

/** Turns game sound off and on. */
@Composable
private fun AudioButton(sink: PadSink) {
    val skin = LocalPadSkin.current
    val shape = RoundedCornerShape(50)
    Box(
        Modifier
            .size(width = 52.dp, height = 34.dp)
            .clip(shape)
            .background(if (sink.muted) skin.pressed else skin.fill)
            .border(1.5.dp, skin.edge, shape)
            .pointerInput(Unit) { detectTapGestures { sink.toggleAudio() } },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (sink.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
            contentDescription = if (sink.muted) "Sound off" else "Sound on",
            tint = skin.text,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Cycles the game speed 1× → 2× → 3×. */
@Composable
private fun SpeedButton(sink: PadSink) {
    val skin = LocalPadSkin.current
    val shape = RoundedCornerShape(50)
    val fast = sink.speed > 1
    Box(
        Modifier
            .size(width = 64.dp, height = 34.dp)
            .clip(shape)
            .background(if (fast) skin.pressed else skin.fill)
            .border(1.5.dp, skin.edge, shape)
            .pointerInput(Unit) { detectTapGestures { sink.cycleSpeed() } },
        contentAlignment = Alignment.Center,
    ) {
        Text("▶▶ ${sink.speed}×", color = skin.text, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun KeyButton(face: Face, sink: PadSink, size: Dp = 60.dp, shape: Shape = CircleShape, width: Dp = size, fontSize: Int = 18) {
    PadButton(face.label, size, shape, width, fontSize) { sink.key(face.key, it) }
}

@Composable
private fun TwoButtons(b: Face, a: Face, sink: PadSink) {
    Box(Modifier.size(width = 170.dp, height = 130.dp)) {
        Box(Modifier.align(Alignment.BottomStart)) { KeyButton(b, sink, 68.dp) }
        Box(Modifier.align(Alignment.TopEnd)) { KeyButton(a, sink, 68.dp) }
    }
}

@Composable
private fun Diamond(top: Face, right: Face, bottom: Face, left: Face, sink: PadSink) {
    Box(Modifier.size(168.dp)) {
        Box(Modifier.align(Alignment.TopCenter)) { KeyButton(top, sink, 56.dp) }
        Box(Modifier.align(Alignment.CenterEnd)) { KeyButton(right, sink, 56.dp) }
        Box(Modifier.align(Alignment.BottomCenter)) { KeyButton(bottom, sink, 56.dp) }
        Box(Modifier.align(Alignment.CenterStart)) { KeyButton(left, sink, 56.dp) }
    }
}

@Composable
private fun ShoulderRow(faces: List<Face>, sink: PadSink) {
    val shape = RoundedCornerShape(14.dp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        faces.forEach { KeyButton(it, sink, size = 42.dp, shape = shape, width = 84.dp, fontSize = 15) }
    }
}

@Composable
private fun StartSelect(sink: PadSink, showSelect: Boolean = true) {
    val shape = RoundedCornerShape(50)
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        if (showSelect) KeyButton(Face("SELECT", KeyEvent.KEYCODE_BUTTON_SELECT), sink, size = 30.dp, shape = shape, width = 74.dp, fontSize = 10)
        KeyButton(Face("START", KeyEvent.KEYCODE_BUTTON_START), sink, size = 30.dp, shape = shape, width = 74.dp, fontSize = 10)
    }
}

/** 8-way d-pad: one finger, slide to change direction. */
@Composable
private fun DPad(sink: PadSink, size: Dp = 160.dp) {
    var dir by remember { mutableStateOf(IntOffset(0, 0)) }
    val haptics = LocalHapticFeedback.current
    val vibrate = LocalPadLook.current.haptics
    val feel = LocalPadLook.current.feel
    val skin = LocalPadSkin.current
    val Fill = skin.fill
    val FillPressed = skin.pressed
    val Edge = skin.edge
    Box(
        Modifier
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
                        if (vibrate && next != IntOffset(0, 0)) LocalFeel.press(feel, haptics)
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
private fun Stick(sink: PadSink, source: Int, size: Dp = 160.dp) {
    var knob by remember { mutableStateOf(Offset.Zero) }
    val skin = LocalPadSkin.current
    val Fill = skin.fill
    val FillPressed = skin.pressed
    val Edge = skin.edge
    Box(
        Modifier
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

@Composable
private fun N64AB(sink: PadSink) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        KeyButton(Face("B", KeyEvent.KEYCODE_BUTTON_Y), sink, 58.dp)
        Spacer(Modifier.height(10.dp))
        Row {
            Spacer(Modifier.width(30.dp))
            KeyButton(Face("A", KeyEvent.KEYCODE_BUTTON_B), sink, 66.dp)
        }
    }
}

/** The four N64 C buttons, sent as the right stick. */
@Composable
private fun CButtons(sink: PadSink) {
    var c by remember { mutableStateOf(IntOffset(0, 0)) }
    fun setC(x: Int, y: Int, pressed: Boolean) {
        c = if (pressed) IntOffset(if (x != 0) x else c.x, if (y != 0) y else c.y)
        else IntOffset(if (x != 0 && c.x == x) 0 else c.x, if (y != 0 && c.y == y) 0 else c.y)
        sink.motion(GLRetroView.MOTION_SOURCE_ANALOG_RIGHT, c.x.toFloat(), c.y.toFloat())
    }
    Box(Modifier.size(130.dp)) {
        Box(Modifier.align(Alignment.TopCenter)) { PadButton("C▲", 42.dp, fontSize = 12) { setC(0, -1, it) } }
        Box(Modifier.align(Alignment.BottomCenter)) { PadButton("C▼", 42.dp, fontSize = 12) { setC(0, 1, it) } }
        Box(Modifier.align(Alignment.CenterStart)) { PadButton("C◀", 42.dp, fontSize = 12) { setC(-1, 0, it) } }
        Box(Modifier.align(Alignment.CenterEnd)) { PadButton("C▶", 42.dp, fontSize = 12) { setC(1, 0, it) } }
    }
}

/** The press feel: the console's own when we have one, otherwise the system's standard tick. */
private object LocalFeel {
    fun press(feel: GameHaptics?, fallback: androidx.compose.ui.hapticfeedback.HapticFeedback) {
        if (feel != null) feel.press() else fallback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
}
