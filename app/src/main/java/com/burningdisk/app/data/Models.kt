package com.burningdisk.app.data

import kotlinx.serialization.Serializable

@Serializable
data class Game(
    val id: String,
    val title: String,
    val system: GameSystem,
    /** Absolute path of the playable file inside app storage. */
    val path: String,
    val isHack: Boolean = false,
    /** Name of the original game a hack was built from, if known. */
    val baseGame: String? = null,
    val tags: List<String> = emptyList(),
    val addedAt: Long = System.currentTimeMillis(),
    val lastPlayedAt: Long = 0L,
    val playSeconds: Long = 0L,
    /** Short blurb shown on the home screen. Filled from the catalog for known hacks. */
    val description: String? = null,
    /** A picture the user picked as box art. */
    val coverPath: String? = null,
)

/** The description to show, falling back to a sensible default. */
fun Game.blurb(): String = description?.takeIf { it.isNotBlank() } ?: if (isHack) {
    "A ${system.longLabel} ROM hack built on ${baseGame ?: "a classic game"}. Add your own description in Options."
} else {
    "A ${system.longLabel} game. Add a description and box art in Options."
}

/** An unmodified ROM the user owns, kept so patches can be applied to it. */
@Serializable
data class BaseRom(
    val id: String,
    val fileName: String,
    val path: String,
    val system: GameSystem?,
    val crc32: String,
    val sha1: String,
    val size: Long,
    /** Known game name when the checksum matches a common hack base. */
    val knownAs: String? = null,
)

@Serializable
data class LibraryData(
    val games: List<Game> = emptyList(),
    val baseRoms: List<BaseRom> = emptyList(),
)

/** One entry in the bundled HackDex-style catalog. */
@Serializable
data class CatalogHack(
    val id: String,
    val name: String,
    val franchise: String,
    val system: GameSystem,
    val baseGame: String,
    val author: String,
    val status: String,
    val summary: String,
    val tags: List<String>,
)
