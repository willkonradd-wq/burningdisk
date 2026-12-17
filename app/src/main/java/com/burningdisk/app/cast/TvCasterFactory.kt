package com.burningdisk.app.cast

import android.content.Context
import com.burningdisk.app.data.SettingsStore
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.media.CastMediaOptions


/** BurningDisk's own published Cast receiver (docs/cast on GitHub Pages). */
const val BUILT_IN_CAST_APP_ID = "07AAF72B"

/** The receiver to use: a custom one from Settings (friends edition), else the built-in one. */
fun effectiveCastAppId(custom: String) = custom.takeIf(::isValidCastAppId) ?: BUILT_IN_CAST_APP_ID

/** A Cast receiver application ID is 8 letters or digits, e.g. "A1B2C3D4". */
fun isValidCastAppId(id: String) = Regex("[A-Z0-9]{8}").matches(id)

fun createTvCaster(context: Context, appId: String): TvCaster? =
    CastTvCaster(context.applicationContext, effectiveCastAppId(appId))

/** Tells the Cast library which TV app ("receiver") BurningDisk opens. */
class CastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions {
        val id = effectiveCastAppId(SettingsStore.get(context).state.value.castAppId)
        return CastOptions.Builder()
            .setReceiverApplicationId(id)
            .setStopReceiverApplicationWhenEndingSession(true)
            // No media notification or media session: we never use Cast's media player.
            .setCastMediaOptions(CastMediaOptions.Builder().setNotificationOptions(null).setMediaSessionEnabled(false).build())
            .build()
    }

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}
