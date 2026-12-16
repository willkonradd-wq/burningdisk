package com.burningdisk.app.cast

import android.view.SurfaceView
import kotlinx.coroutines.flow.StateFlow

/** A TV (or other Cast screen) found on the Wi-Fi. */
data class TvDevice(val id: String, val name: String)

enum class CastPhase { IDLE, CONNECTING, STREAMING, ERROR }

/** What the casting UI shows. Numbers are null until the TV has reported them. */
data class CastStatus(
    val phase: CastPhase = CastPhase.IDLE,
    val deviceName: String? = null,
    val message: String? = null,
    /** Frames per second the TV is actually showing. */
    val tvFps: Int? = null,
    /** Estimated delay from the phone drawing a frame to the TV showing it. */
    val latencyMs: Int? = null,
    /** How the estimate breaks down, for the test readout. */
    val detail: String? = null,
    val resolution: String? = null,
    /** Lag meter: measured time from a frame leaving the emulator to it showing on the TV. */
    val measuring: Boolean = false,
    val measuredLagMs: Int? = null,
    val lagSamples: Int = 0,
)

/**
 * Sends just the game picture to a TV while the controls stay on the phone.
 * Only the friends ("full") edition has a real implementation; see
 * [createTvCaster].
 */
interface TvCaster {
    val status: StateFlow<CastStatus>
    val devices: StateFlow<List<TvDevice>>

    /** Start looking for TVs (while the picker is open). */
    fun startDiscovery()
    fun stopDiscovery()

    fun connect(device: TvDevice)
    fun disconnect()

    /** The view whose picture is sent. */
    fun attach(view: SurfaceView)

    /** Called after every emulator frame; grabs it if a TV is watching. */
    fun onFrame()

    /** Picture size limit, bitrate and preferred codec ("H264" or "VP8"); used from the next connection. */
    fun configure(maxWidth: Int, maxHeight: Int, bitrate: Int, codec: String)

    /** Rebuild the video link with the current [configure] settings, keeping the TV connected. */
    fun restartVideo()

    /** Time a few marked frames from the phone to the TV's screen (see [CastStatus.measuredLagMs]). */
    fun measureLag()

    /** Show the speed readout on the TV too. */
    fun setTvStats(show: Boolean)

    fun release()
}
