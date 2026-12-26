package com.burningdisk.app.net

import android.content.Context
import org.webrtc.PeerConnectionFactory

/** WebRTC's one-time setup, shared by TV casting and friends' controllers. */
object WebRtc {
    @Volatile private var ready = false

    @Synchronized
    fun init(context: Context) {
        if (ready) return
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(context.applicationContext)
                // Tell the TV's browser to show each frame as soon as it's decoded
                // (the same "playout delay 0" hint cloud gaming uses) instead of buffering.
                .setFieldTrials("WebRTC-ForcePlayoutDelay/min_ms:0,max_ms:0/")
                .createInitializationOptions(),
        )
        ready = true
    }
}
