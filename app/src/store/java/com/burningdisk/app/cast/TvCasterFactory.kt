package com.burningdisk.app.cast

import android.content.Context

/** The Play edition has no network access, so no casting. */
@Suppress("UNUSED_PARAMETER")
fun createTvCaster(context: Context, appId: String): TvCaster? = null
