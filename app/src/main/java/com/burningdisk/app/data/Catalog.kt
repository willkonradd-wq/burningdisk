package com.burningdisk.app.data

import android.content.Context
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

object Catalog {
    private var cache: List<CatalogHack>? = null

    fun load(context: Context): List<CatalogHack> = cache ?: run {
        val text = context.assets.open("catalog.json").bufferedReader().use { it.readText() }
        Json { ignoreUnknownKeys = true }
            .decodeFromString(ListSerializer(CatalogHack.serializer()), text)
            .also { cache = it }
    }
}
