package com.burningdisk.app.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/** How far the phone is tilted from where you're holding it, in degrees. */
data class Tilt(val yaw: Float = 0f, val pitch: Float = 0f)

/**
 * Follows the phone's motion sensors (gyroscope + accelerometer, fused by Android as the
 * "game rotation vector"; no permission needed) so the cartridge can turn with the phone.
 *
 * Tilt is measured from a resting angle that slowly follows how you hold the phone, so
 * the cartridge faces you straight whether you're sitting up or lying down, and only
 * the movement shows. Listening stops whenever the home screen isn't on show.
 */
@Composable
fun rememberDeviceTilt(enabled: Boolean): State<Tilt> {
    val state = remember { mutableStateOf(Tilt()) }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(enabled, lifecycle) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (!enabled || sm == null || sensor == null) {
            state.value = Tilt()
            return@DisposableEffect onDispose {}
        }
        val matrix = FloatArray(9)
        val angles = FloatArray(3)
        var restPitch = Float.NaN
        var restRoll = 0f
        var yaw = 0f
        var pitch = 0f
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(matrix, e.values)
                SensorManager.getOrientation(matrix, angles)
                val p = Math.toDegrees(angles[1].toDouble()).toFloat()   // forward/back tilt
                val r = Math.toDegrees(angles[2].toDouble()).toFloat()   // side to side
                if (restPitch.isNaN()) { restPitch = p; restRoll = r }
                // The resting angle drifts toward how you're holding the phone (~3 s).
                restPitch += (p - restPitch) * 0.012f
                restRoll += (wrap(r - restRoll)) * 0.012f
                val ty = (wrap(r - restRoll) * 1.4f).coerceIn(-40f, 40f)
                val tp = ((p - restPitch) * 1.4f).coerceIn(-30f, 30f)
                // Smooth out sensor jitter.
                yaw += (ty - yaw) * 0.25f
                pitch += (tp - pitch) * 0.25f
                state.value = Tilt(yaw, -pitch)
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        fun start() = sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        fun stop() { sm.unregisterListener(listener); state.value = Tilt() }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> { restPitch = Float.NaN; start() }
                Lifecycle.Event.ON_PAUSE -> stop()
                else -> {}
            }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) start()
        onDispose { lifecycle.removeObserver(observer); stop() }
    }
    return state
}

private fun wrap(d: Float): Float = ((d + 540f) % 360f) - 180f
