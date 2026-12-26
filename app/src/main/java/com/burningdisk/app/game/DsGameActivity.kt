package com.burningdisk.app.game

import android.os.Handler
import android.os.Looper
import android.os.Process

/**
 * DS games run in their own short-lived process. The current DS core only starts
 * cleanly once per process (a second DS game in the same session plays sound over a
 * black screen), so each DS game gets a fresh process that ends when you leave it.
 * Everything else about the game screen is the same as [GameActivity].
 */
class DsGameActivity : GameActivity() {
    override fun onDestroy() {
        val leaving = isFinishing
        super.onDestroy()
        if (leaving) {
            // Give the last save writes (in-game save, play time, resume point) a moment.
            Handler(Looper.getMainLooper()).postDelayed({ Process.killProcess(Process.myPid()) }, 600)
        }
    }
}
