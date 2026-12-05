package com.burningdisk.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.burningdisk.app.patch.Patcher
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Everything the user has added: playable games (including patched hacks)
 * and the clean base ROMs used for patching. Stored as JSON plus copies of
 * the files inside the app's private storage.
 */
class Library private constructor(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val root = context.filesDir
    private val dbFile = File(root, "library.json")
    private val romsDir = File(root, "roms").apply { mkdirs() }
    private val basesDir = File(root, "bases").apply { mkdirs() }
    val savesDir = File(root, "saves").apply { mkdirs() }
    val statesDir = File(root, "states").apply { mkdirs() }
    val systemDir = File(root, "system").apply { mkdirs() }
    private val coversDir = File(root, "covers").apply { mkdirs() }

    private val mutex = Mutex()
    private val _data = MutableStateFlow(load())
    val data: StateFlow<LibraryData> = _data.asStateFlow()

    private fun load(): LibraryData = try {
        if (dbFile.exists()) json.decodeFromString(LibraryData.serializer(), dbFile.readText())
        else LibraryData()
    } catch (e: Exception) {
        LibraryData()
    }

    private fun save(data: LibraryData) {
        val tmp = File(root, "library.json.tmp")
        tmp.writeText(json.encodeToString(LibraryData.serializer(), data))
        tmp.renameTo(dbFile)
        _data.value = data
    }

    private suspend fun update(block: (LibraryData) -> LibraryData) = mutex.withLock {
        save(block(_data.value))
    }

    fun game(id: String): Game? = _data.value.games.firstOrNull { it.id == id }

    // ------------------------------------------------------------ importing

    data class ImportResult(val added: List<Game>, val skipped: List<String>)

    /**
     * Copies picked files into the library. Files that share a folder name
     * (like a .cue and its .bin tracks) are kept together.
     */
    suspend fun importGames(uris: List<Uri>): ImportResult = withContext(Dispatchers.IO) {
        val named = uris.map { it to displayName(it) }
        val primaries = named.filter { (_, name) -> GameSystem.forExtension(name.ext()) != null }
        val skipped = named.filter { (_, name) ->
            GameSystem.forExtension(name.ext()) == null && !GameSystem.isCompanion(name.ext())
        }.map { it.second }

        val added = mutableListOf<Game>()
        fun newGame(name: String, folder: File) = Game(
            id = UUID.randomUUID().toString(),
            title = prettyTitle(name),
            system = GameSystem.forExtension(name.ext())!!,
            path = File(folder, name).absolutePath,
        )

        val playlists = primaries.filter { it.second.ext() in listOf("m3u", "cue") }
        if (playlists.isNotEmpty()) {
            // A disc set (.cue + .bin tracks, or .m3u + discs): keep every file
            // in one folder and add only the playlist entry.
            val folder = File(romsDir, UUID.randomUUID().toString()).apply { mkdirs() }
            named.forEach { (uri, name) -> copyUri(uri, File(folder, name)) }
            val entry = playlists.firstOrNull { it.second.ext() == "m3u" } ?: playlists.first()
            added += newGame(entry.second, folder)
        } else {
            // Separate games: one folder each, so deleting one never touches another.
            primaries.forEach { (uri, name) ->
                val folder = File(romsDir, UUID.randomUUID().toString()).apply { mkdirs() }
                copyUri(uri, File(folder, name))
                added += newGame(name, folder)
            }
        }
        update { it.copy(games = it.games + added) }
        ImportResult(added, skipped)
    }

    suspend fun addBaseRom(uri: Uri): BaseRom = withContext(Dispatchers.IO) {
        val name = displayName(uri)
        val file = File(basesDir, "${UUID.randomUUID()}_$name")
        copyUri(uri, file)
        val sums = Checksums.of(file)
        val existing = _data.value.baseRoms.firstOrNull { it.sha1 == sums.sha1 }
        if (existing != null) {
            file.delete()
            return@withContext existing
        }
        val rom = BaseRom(
            id = UUID.randomUUID().toString(),
            fileName = name,
            path = file.absolutePath,
            system = GameSystem.forExtension(name.ext()),
            crc32 = sums.crc32,
            sha1 = sums.sha1,
            size = sums.size,
            knownAs = KnownBases.nameFor(sums.crc32),
        )
        update { it.copy(baseRoms = it.baseRoms + rom) }
        rom
    }

    suspend fun removeBaseRom(id: String) = withContext(Dispatchers.IO) {
        _data.value.baseRoms.firstOrNull { it.id == id }?.let { File(it.path).delete() }
        update { d -> d.copy(baseRoms = d.baseRoms.filterNot { it.id == id }) }
    }

    suspend fun readBytes(uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
    }

    /** Applies a patch to a stored base ROM and adds the result as a game. */
    suspend fun createHack(
        base: BaseRom,
        patch: ByteArray,
        title: String,
        tags: List<String>,
        description: String? = null,
    ): Game = withContext(Dispatchers.IO) {
        val system = base.system ?: GameSystem.GBA
        val ext = base.fileName.ext().ifEmpty { system.extensions.first() }
        val folder = File(romsDir, UUID.randomUUID().toString()).apply { mkdirs() }
        val safeName = title.replace(Regex("[^A-Za-z0-9 ._-]"), "").trim().ifEmpty { "hack" }
        val file = File(folder, "$safeName.$ext")
        try {
            Patcher.applyToFile(File(base.path), patch, file)
        } catch (e: Throwable) {
            folder.deleteRecursively()
            throw e
        }
        val game = Game(
            id = UUID.randomUUID().toString(),
            title = title,
            system = system,
            path = file.absolutePath,
            isHack = true,
            baseGame = base.knownAs ?: prettyTitle(base.fileName),
            tags = tags,
            description = description,
        )
        update { it.copy(games = it.games + game) }
        game
    }

    suspend fun recordSession(id: String, seconds: Long) = update { d ->
        d.copy(
            games = d.games.map {
                if (it.id == id) it.copy(
                    lastPlayedAt = System.currentTimeMillis(),
                    playSeconds = it.playSeconds + seconds,
                ) else it
            },
        )
    }

    suspend fun updateGame(game: Game) = update { d ->
        d.copy(games = d.games.map { if (it.id == game.id) game else it })
    }

    suspend fun deleteGame(id: String) = withContext(Dispatchers.IO) {
        val game = game(id) ?: return@withContext
        val folder = File(game.path).parentFile
        if (folder != null && folder.parentFile == romsDir) folder.deleteRecursively()
        File(savesDir, "$id.srm").delete()
        File(statesDir, "$id.state").delete()
        File(statesDir, "$id.resume.state").delete()
        game.coverPath?.let { File(it).delete() }
        ControlLayouts.get(context).forgetGame(id)
        update { d -> d.copy(games = d.games.filterNot { it.id == id }) }
    }

    /** Uses a picked picture as the game's box art (scaled down and stored privately). */
    suspend fun setCover(id: String, uri: Uri) = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1400) sample *= 2
        val bitmap = context.contentResolver.openInputStream(uri)!!.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IllegalArgumentException("That file isn't a picture BurningDisk can open.")
        // A new file name each time, so the home screen reloads it.
        game(id)?.coverPath?.let { File(it).delete() }
        val file = File(coversDir, "${id}_${System.currentTimeMillis()}.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        update { d -> d.copy(games = d.games.map { if (it.id == id) it.copy(coverPath = file.absolutePath) else it }) }
    }

    suspend fun removeCover(id: String) = withContext(Dispatchers.IO) {
        game(id)?.coverPath?.let { File(it).delete() }
        update { d -> d.copy(games = d.games.map { if (it.id == id) it.copy(coverPath = null) else it }) }
    }

    fun sramFile(id: String) = File(savesDir, "$id.srm")
    fun stateFile(id: String) = File(statesDir, "$id.state")

    // -------------------------------------------------------------- helpers

    private fun copyUri(uri: Uri, dest: File) {
        context.contentResolver.openInputStream(uri)!!.use { input ->
            dest.outputStream().use { input.copyTo(it, 1 shl 16) }
        }
    }

    fun displayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0)?.let { return it } }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    companion object {
        @Volatile private var instance: Library? = null

        fun get(context: Context): Library =
            instance ?: synchronized(this) {
                instance ?: Library(context.applicationContext).also { instance = it }
            }

        fun prettyTitle(fileName: String): String =
            fileName.substringBeforeLast('.')
                .replace(Regex("\\s*[\\[(][^\\])]*[\\])]"), "")
                .replace('_', ' ')
                .trim()
                .ifEmpty { fileName }
    }
}

fun String.ext(): String = substringAfterLast('.', "").lowercase()
