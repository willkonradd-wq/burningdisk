package com.burningdisk.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.burningdisk.app.patch.PatchException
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
        // Never silently wipe the library: keep the unreadable file so it can be recovered.
        runCatching { dbFile.copyTo(File(root, "library.unreadable-${System.currentTimeMillis()}.json")) }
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

    /** Re-reads the library file (another process, such as a DS game, may have changed it). */
    fun reload() { if (!mutex.isLocked) _data.value = load() }

    fun game(id: String): Game? = _data.value.games.firstOrNull { it.id == id }

    // ------------------------------------------------------------ importing

    /** [patch] is set when the user picked a hack patch: the home screen sends it to the patcher. */
    data class ImportResult(val added: List<Game>, val skipped: List<String>, val patch: Uri? = null)

    private val stagingRoot = File(context.cacheDir, "staging")

    /**
     * Copies (or, for .zip/.7z, extracts) picked files into a private staging
     * folder. Same filesystem as the library, so moving them later is instant.
     */
    private fun stage(uris: List<Uri>, accept: (String) -> Boolean): Pair<File, List<File>> {
        val dir = File(stagingRoot, UUID.randomUUID().toString()).apply { mkdirs() }
        val files = mutableListOf<File>()
        for (uri in uris) {
            // Only the file name: a hostile provider can't make us write outside the folder.
            val name = File(displayName(uri)).name.ifEmpty { "file" }
            if (Archives.kind(name) != null) {
                var temp: File? = null
                try {
                    files += Archives.extract(
                        name,
                        open = { context.contentResolver.openInputStream(uri)!! },
                        archiveFile = { File(dir, ".archive_$name").also { copyUri(uri, it); temp = it } },
                        dir = dir,
                        accept = accept,
                    )
                } finally {
                    temp?.delete()
                }
            } else {
                val f = File(dir, name)
                copyUri(uri, f)
                files += f
            }
        }
        return dir to files
    }

    /** The console for a ROM file: its extension first, then its header. */
    fun systemOf(file: File): GameSystem? =
        GameSystem.forExtension(file.name.ext()) ?: runCatching { RomSniffer.detect(file) }.getOrNull()

    /**
     * Adds picked games to the library. .zip/.7z archives are unpacked. Files
     * that belong together (a .cue and its .bin tracks) share one folder.
     */
    suspend fun importGames(uris: List<Uri>): ImportResult = withContext(Dispatchers.IO) {
        val (staging, files) = stage(uris) {
            GameSystem.forExtension(it.ext()) != null || GameSystem.isCompanion(it.ext()) || it.ext() in Archives.patchExtensions
        }
        try {
            // A hack patch picked here belongs in the patcher, not the library.
            val patchFiles = files.filter { it.name.ext() in Archives.patchExtensions || (GameSystem.forExtension(it.name.ext()) == null && Archives.looksLikePatch(it)) }
            val primaries = files.filter { GameSystem.forExtension(it.name.ext()) != null }
            if (primaries.isEmpty() && patchFiles.isNotEmpty()) {
                val patchUri = uris.firstOrNull { u ->
                    val n = displayName(u)
                    Archives.kind(n) != null || n.ext() in Archives.patchExtensions || GameSystem.forExtension(n.ext()) == null
                } ?: uris.first()
                return@withContext ImportResult(emptyList(), emptyList(), patch = patchUri)
            }
            val skipped = uris.map { displayName(it) }.filter { n ->
                Archives.kind(n) == null && GameSystem.forExtension(n.ext()) == null && !GameSystem.isCompanion(n.ext()) &&
                    n.ext() !in Archives.patchExtensions
            }
            val added = mutableListOf<Game>()
            fun newGame(file: File) = Game(
                id = UUID.randomUUID().toString(),
                title = prettyTitle(file.name),
                system = systemOf(file)!!,
                path = file.absolutePath,
            )

            val playlists = primaries.filter { it.name.ext() in listOf("m3u", "cue") }
            if (playlists.isNotEmpty()) {
                // A disc set: keep every file together and add only the playlist.
                val folder = File(romsDir, UUID.randomUUID().toString()).apply { mkdirs() }
                files.forEach { move(it, File(folder, it.name)) }
                val entry = playlists.firstOrNull { it.name.ext() == "m3u" } ?: playlists.first()
                added += newGame(File(folder, entry.name))
            } else {
                // Separate games: one folder each, so deleting one never touches another.
                primaries.forEach { f ->
                    val folder = File(romsDir, UUID.randomUUID().toString()).apply { mkdirs() }
                    val dest = File(folder, f.name)
                    move(f, dest)
                    added += newGame(dest)
                }
            }
            update { it.copy(games = it.games + added) }
            ImportResult(added, skipped)
        } finally {
            staging.deleteRecursively()
        }
    }

    /** Adds a clean base ROM (or every ROM in a .zip/.7z) to the vault. Returns what was added. */
    suspend fun addBaseRoms(uri: Uri): List<BaseRom> = withContext(Dispatchers.IO) {
        val (staging, files) = stage(listOf(uri)) { GameSystem.forExtension(it.ext()) != null }
        try {
            if (files.isEmpty()) throw IllegalArgumentException("No ROM found in ${displayName(uri)}.")
            files.map { f ->
                val sums = Checksums.of(f)
                _data.value.baseRoms.firstOrNull { it.sha1 == sums.sha1 } ?: run {
                    val dest = File(basesDir, "${UUID.randomUUID()}_${f.name}")
                    move(f, dest)
                    val rom = BaseRom(
                        id = UUID.randomUUID().toString(),
                        fileName = f.name,
                        path = dest.absolutePath,
                        system = systemOf(dest),
                        crc32 = sums.crc32,
                        sha1 = sums.sha1,
                        size = sums.size,
                        knownAs = KnownBases.nameFor(sums.crc32),
                    )
                    update { it.copy(baseRoms = it.baseRoms + rom) }
                    rom
                }
            }
        } finally {
            staging.deleteRecursively()
        }
    }

    suspend fun addBaseRom(uri: Uri): BaseRom = addBaseRoms(uri).first()

    /** A patch file ready to apply, possibly pulled out of an archive. */
    data class PatchFile(val name: String, val file: File)

    private val patchDir = File(context.cacheDir, "patches")

    /** Loads a picked patch; for a .zip/.7z, every patch inside it (the user picks one). */
    suspend fun loadPatches(uri: Uri): List<PatchFile> = withContext(Dispatchers.IO) {
        patchDir.deleteRecursively()
        val name = File(displayName(uri)).name.ifEmpty { "patch" }
        val dir = File(patchDir, UUID.randomUUID().toString()).apply { mkdirs() }
        if (Archives.kind(name) == null) {
            val f = File(dir, name)
            copyUri(uri, f)
            return@withContext listOf(PatchFile(name, f))
        }
        var temp: File? = null
        try {
            val found = Archives.extract(
                name,
                open = { context.contentResolver.openInputStream(uri)!! },
                archiveFile = { File(dir, ".archive").also { copyUri(uri, it); temp = it } },
                dir = dir,
                accept = { it.ext() !in setOf("txt", "md", "pdf", "png", "jpg", "jpeg", "gif", "html", "htm", "url", "nfo", "exe", "dll", "nds", "gba") },
            )
            val patches = found.filter { it.name.ext() in Archives.patchExtensions || Archives.looksLikePatch(it) }
            if (patches.isEmpty()) throw IllegalArgumentException("No .xdelta, .bps, .ips or .ups patch inside $name.")
            patches.map { PatchFile(it.name, it) }
        } finally {
            temp?.delete()
        }
    }

    private fun move(from: File, to: File) {
        if (!from.renameTo(to)) {
            from.copyTo(to, overwrite = true)
            from.delete()
        }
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
        val folder = File(romsDir, UUID.randomUUID().toString()).apply { mkdirs() }
        val safeName = title.replace(Regex("[^A-Za-z0-9 ._-]"), "").trim().ifEmpty { "hack" }
        val work = File(folder, "$safeName.tmp")
        val system: GameSystem
        val file: File
        try {
            Patcher.applyToFile(File(base.path), patch, work)
            // Trust the patched ROM's own header over the base file's name.
            system = runCatching { RomSniffer.detect(work) }.getOrNull() ?: base.system
                ?: throw PatchException("Patched fine, but BurningDisk can't tell which console this game is for.")
            val ext = base.fileName.ext().takeIf { GameSystem.forExtension(it) == system } ?: system.extensions.first()
            file = File(folder, "$safeName.$ext")
            if (!work.renameTo(file)) throw PatchException("Couldn't save the patched game.")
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
        if (game.system == GameSystem.NDS) {
            // DeSmuME keeps DS saves next to the ROM name instead of the game id.
            val base = File(game.path).name.substringBeforeLast('.')
            File(savesDir, "$base.dsv").delete()
            File(savesDir, "$base.sav").delete()
        }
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
