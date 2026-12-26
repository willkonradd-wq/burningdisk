package com.burningdisk.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

/**
 * Lets the selected cartridge be turned over by hand. Left/right swipes still go
 * to the shelf (they change game); any swipe that starts up, down or diagonal grabs
 * the cartridge instead and spins it on both axes, with a flick carrying on and
 * the cartridge settling back face-forward.
 */
class CartSpin internal constructor(private val scope: CoroutineScope) {
    val yaw = Animatable(0f)
    val pitch = Animatable(0f)
    var active by mutableStateOf(false)
        internal set
    private var settle: Job? = null

    internal fun grab() {
        settle?.cancel()
        active = true
        scope.launch { yaw.stop() }
        scope.launch { pitch.stop() }
    }

    internal fun move(dx: Float, dy: Float) {
        scope.launch { yaw.snapTo(yaw.value + dx * DEGREES_PER_PX) }
        scope.launch { pitch.snapTo(pitch.value - dy * DEGREES_PER_PX) }
    }

    internal fun release(vx: Float, vy: Float) {
        settle = scope.launch {
            // Coast with the flick, then come to rest on the nearest full turn (face forward).
            listOf(
                launch { yaw.animateDecay(vx * DEGREES_PER_PX, exponentialDecay(frictionMultiplier = 1.6f)) },
                launch { pitch.animateDecay(-vy * DEGREES_PER_PX, exponentialDecay(frictionMultiplier = 1.6f)) },
            ).joinAll()
            val home = spring<Float>(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow)
            listOf(
                launch { yaw.animateTo(nearestTurn(yaw.value), home) },
                launch { pitch.animateTo(nearestTurn(pitch.value), home) },
            ).joinAll()
            yaw.snapTo(0f); pitch.snapTo(0f)
            active = false
        }
    }

    private fun nearestTurn(v: Float) = (v / 360f).roundToInt() * 360f

    private companion object { const val DEGREES_PER_PX = 0.4f }
}

@Composable
fun rememberCartSpin(): CartSpin {
    val scope = rememberCoroutineScope()
    return remember { CartSpin(scope) }
}

fun Modifier.cartSpin(spin: CartSpin): Modifier = pointerInput(spin) {
    val velocity = VelocityTracker()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        // Decide once the finger has moved a touch: only a clearly up/down swipe (steeper
        // than about 50 degrees) grabs the cartridge. Anything flatter, even a sloppy
        // diagonal, is left to the shelf so it changes game.
        val slop = viewConfiguration.touchSlop
        var total = Offset.Zero
        var start: PointerInputChange? = null
        while (start == null) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
            if (!change.pressed || change.isConsumed) return@awaitEachGesture
            total += change.positionChange()
            if (total.getDistance() > slop) {
                if (abs(total.y) > abs(total.x) * 1.2f) { change.consume(); start = change }
                else return@awaitEachGesture
            }
        }
        spin.grab()
        velocity.resetTracking()
        velocity.addPosition(start.uptimeMillis, start.position)
        drag(start.id) { change ->
            val d = change.positionChange()
            spin.move(d.x, d.y)
            velocity.addPosition(change.uptimeMillis, change.position)
            change.consume()
        }
        val v = velocity.calculateVelocity()
        spin.release(v.x, v.y)
    }
}
