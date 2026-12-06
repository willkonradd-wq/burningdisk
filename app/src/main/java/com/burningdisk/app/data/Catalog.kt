package com.burningdisk.app.data

import android.content.Context
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

object Catalog {
    private var cache: List<CatalogHack>? = null

    private val json = Json { ignoreUnknownKeys = true }

    /** The hack catalog. Empty in the Play Store edition, which doesn't ship one. */
    fun load(context: Context): List<CatalogHack> = cache ?: run {
        runCatching {
            val text = context.assets.open("catalog.json").bufferedReader().use { it.readText() }
            json.decodeFromString(ListSerializer(CatalogHack.serializer()), text)
        }.getOrDefault(emptyList()).also { cache = it }
    }
}
