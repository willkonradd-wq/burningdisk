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
 * layout wins over its console's.
 */
class ControlLayouts private constructor(context: Context) {
    private val file = File(context.filesDir, "controls.json")
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val serializer = MapSerializer(String.serializer(), MapSerializer(String.serializer(), Placement.serializer()))
    private var all: Map<String, PadLayout> = load()

    private fun load(): Map<String, PadLayout> = runCatching {
        if (file.exists()) json.decodeFromString(serializer, file.readText()) else emptyMap()
    }.getOrDefault(emptyMap())

    private fun persist() = file.writeText(json.encodeToString(serializer, all))

    private fun orient(portrait: Boolean) = if (portrait) "portrait" else "landscape"
    private fun gameKey(id: String, portrait: Boolean) = "game:$id:${orient(portrait)}"
    private fun systemKey(system: GameSystem, portrait: Boolean) = "system:${system.name}:${orient(portrait)}"

    /** The layout to use: this game's, else this console's, else empty (built-in defaults). */
    fun resolve(game: Game, portrait: Boolean): PadLayout =
        all[gameKey(game.id, portrait)] ?: all[systemKey(game.system, portrait)] ?: emptyMap()

    fun hasGameLayout(game: Game, portrait: Boolean) = all.containsKey(gameKey(game.id, portrait))

    @Synchronized
    fun saveForGame(game: Game, portrait: Boolean, layout: PadLayout) {
        all = all + (gameKey(game.id, portrait) to layout)
        persist()
    }

    /** Saves as the console default, and drops this game's own copy so the new default shows. */
    @Synchronized
    fun saveForSystem(game: Game, portrait: Boolean, layout: PadLayout) {
        all = all - gameKey(game.id, portrait) + (systemKey(game.system, portrait) to layout)
        persist()
    }

    @Synchronized
    fun forgetGame(gameId: String) {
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
