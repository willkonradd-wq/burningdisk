package com.burningdisk.app.net

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log

/**
 * Stops the phone's Wi-Fi from dozing between packets while it streams to a TV or
 * hosts friends' controllers. Android normally naps the radio for a few to tens of
 * milliseconds at a time to save battery; for a game that shows up as lag and stutter.
 * Android 10+ has a dedicated low-latency mode (only active while our screen is on and
 * the app is in front, which is exactly when a game is running); older phones get the
 * high-performance mode instead.
 */
class LowLatencyWifi(context: Context) {
    private val lock: WifiManager.WifiLock? = runCatching {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY else WifiManager.WIFI_MODE_FULL_HIGH_PERF
        wifi.createWifiLock(mode, "BurningDisk:game").apply { setReferenceCounted(false) }
    }.onFailure { Log.w("LowLatencyWifi", "no Wi-Fi lock", it) }.getOrNull()

    fun hold(on: Boolean) {
        val l = lock ?: return
        runCatching { if (on && !l.isHeld) l.acquire() else if (!on && l.isHeld) l.release() }
            .onFailure { Log.w("LowLatencyWifi", "lock", it) }
    }
}
