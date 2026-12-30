package com.burningdisk.app.data

import android.content.Context
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Where one touch control sits. [x] and [y] run 0..1 across the free space of
 * the control area (0,0 = top-left corner, 1,1 = bottom-right).
 */
@Serializable
data class Placement(
    val x: Float,
    val y: Float,
    val scale: Float = 1f,
    val hidden: Boolean = false,
)

typealias PadLayout = Map<String, Placement>

/**
 * Custom touch-control layouts. Each is saved for one orientation, either for
 * a single game or as the default for every game on a console. A game's own
 * layout wins over its console's. Casting to a TV has its own separate set
 * ([cast] = true), since the phone is then only a controller.
 */
class ControlLayouts private constructor(context: Context) {
    private val file = File(context.filesDir, "controls.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val serializer = MapSerializer(String.serializer(), MapSerializer(String.serializer(), Placement.serializer()))
    private var all: Map<String, PadLayout> = load() ?: emptyMap()

    /** Null if the file can't be read. */
    private fun load(): Map<String, PadLayout>? = runCatching {
        if (file.exists()) json.decodeFromString(serializer, file.readText()) else emptyMap()
    }.getOrNull()

    /**
     * Called before every change: a DS game runs in its own process and may have saved
     * layouts since we last looked, and [persist] writes the whole file.
     */
    private fun refresh() { load()?.let { all = it } }

    private fun persist() = file.writeText(json.encodeToString(serializer, all))

    private fun orient(portrait: Boolean, cast: Boolean) =
        (if (cast) "cast-" else "") + (if (portrait) "portrait" else "landscape")
    private fun gameKey(id: String, portrait: Boolean, cast: Boolean) = "game:$id:${orient(portrait, cast)}"
    private fun systemKey(system: GameSystem, portrait: Boolean, cast: Boolean) = "system:${system.name}:${orient(portrait, cast)}"

    /** The layout to use: this game's, else this console's, else empty (built-in defaults). */
    fun resolve(game: Game, portrait: Boolean, cast: Boolean = false): PadLayout =
        all[gameKey(game.id, portrait, cast)] ?: all[systemKey(game.system, portrait, cast)] ?: emptyMap()

    fun hasGameLayout(game: Game, portrait: Boolean, cast: Boolean = false) = all.containsKey(gameKey(game.id, portrait, cast))

    @Synchronized
    fun saveForGame(game: Game, portrait: Boolean, layout: PadLayout, cast: Boolean = false) {
        refresh()
        all = all + (gameKey(game.id, portrait, cast) to layout)
        persist()
    }

    /** Saves as the console default, and drops this game's own copy so the new default shows. */
    @Synchronized
    fun saveForSystem(game: Game, portrait: Boolean, layout: PadLayout, cast: Boolean = false) {
        refresh()
        all = all - gameKey(game.id, portrait, cast) + (systemKey(game.system, portrait, cast) to layout)
        persist()
    }

    @Synchronized
    fun forgetGame(gameId: String) {
        refresh()
        all = all.filterKeys { !it.startsWith("game:$gameId:") }
        persist()
    }

    companion object {
        @Volatile private var instance: ControlLayouts? = null

        fun get(context: Context): ControlLayouts =
            instance ?: synchronized(this) {
                instance ?: ControlLayouts(context.applicationContext).also { instance = it }
            }
    }
}
