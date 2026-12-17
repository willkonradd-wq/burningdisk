package com.burningdisk.app.cast

import android.content.Context
import com.burningdisk.app.data.SettingsStore
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider

/** Google's stock media player, used only as a placeholder until the user's own receiver ID is set. */
internal const val PLACEHOLDER_APP_ID = "CC1AD845"

/** A Cast receiver application ID is 8 letters or digits, e.g. "A1B2C3D4". */
fun isValidCastAppId(id: String) = Regex("[A-Z0-9]{8}").matches(id)

/** Always available in this edition: Google Cast needs a receiver ID, the browser screen doesn't. */
fun createTvCaster(context: Context, appId: String): TvCaster? = CastTvCaster(context.applicationContext, appId)

/** Tells the Cast library which TV app ("receiver") BurningDisk opens. */
class CastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions {
        val id = SettingsStore.get(context).state.value.castAppId.takeIf(::isValidCastAppId) ?: PLACEHOLDER_APP_ID
        return CastOptions.Builder()
            .setReceiverApplicationId(id)
            .setStopReceiverApplicationWhenEndingSession(true)
            .build()
    }

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}
