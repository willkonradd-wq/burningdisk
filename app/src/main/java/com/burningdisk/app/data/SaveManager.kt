package com.burningdisk.app.data

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Finds, imports, exports and backs up game saves.
 *
 * Most cores hand their save memory to the app, which keeps it as
 * `saves/<game id>.srm`. The DS core (DeSmuME) writes its own
 * `saves/<rom name>.dsv` instead, and on first start picks up a raw
 * `<rom name>.sav` from other emulators if there's no .dsv yet.
 */
class SaveManager(private val context: Context, private val library: Library) {

    data class SaveInfo(
        val inGame: File?,
        val inGameBytes: Long,
        val inGameUpdated: Long,
        val hasState: Boolean,
        val hasResume: Boolean,
    )

    private fun romBase(game: Game) = File(game.path).name.substringBeforeLast('.')
    private fun dsv(game: Game) = File(library.savesDir, "${romBase(game)}.dsv")
    private fun dsSav(game: Game) = File(library.savesDir, "${romBase(game)}.sav")
    private fun resume(game: Game) = File(library.statesDir, "${game.id}.resume.state")

    /** The file holding the game's own (in-game) save, if there is one. */
    fun inGameFile(game: Game): File? = if (game.system == GameSystem.NDS) {
        dsv(game).takeIf { it.exists() } ?: dsSav(game).takeIf { it.exists() }
    } else {
        library.sramFile(game.id).takeIf { it.exists() && it.length() > 0 }
    }

    fun info(game: Game): SaveInfo {
        val f = inGameFile(game)
        return SaveInfo(
            inGame = f,
            inGameBytes = f?.length() ?: 0,
            inGameUpdated = f?.lastModified() ?: 0,
            hasState = library.stateFile(game.id).exists(),
            hasResume = resume(game).exists(),
        )
    }

    /**
     * Replaces the game's save with a file from another emulator or device.
     * The resume point is dropped so it can't load over the imported save.
     */
    suspend fun import(game: Game, uri: Uri) = withContext(Dispatchers.IO) {
        val name = library.displayName(uri)
        val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        if (bytes.isEmpty()) throw IllegalArgumentException("That save file is empty.")
        if (game.system == GameSystem.NDS) {
            // Keep the old save as a backup, then let DeSmuME convert the new one.
            dsv(game).takeIf { it.exists() }?.let { it.copyTo(File(it.path + ".bak"), overwrite = true); it.delete() }
            dsSav(game).delete()
            if (name.ext() == "dsv") dsv(game).writeBytes(bytes) else dsSav(game).writeBytes(bytes)
        } else {
            val target = library.sramFile(game.id)
            if (target.exists()) target.copyTo(File(target.path + ".bak"), overwrite = true)
            target.writeBytes(bytes)
        }
        resume(game).delete()
    }

    /** The save as a plain .sav that other emulators understand. */
    suspend fun export(game: Game, out: OutputStream) = withContext(Dispatchers.IO) {
        val f = inGameFile(game) ?: throw IllegalStateException("${game.title} has no save yet.")
        val bytes = f.readBytes()
        out.use { it.write(if (f.name.endsWith(".dsv")) stripDsvFooter(bytes) else bytes) }
    }

    suspend fun delete(game: Game) = withContext(Dispatchers.IO) {
        if (game.system == GameSystem.NDS) {
            dsv(game).delete(); dsSav(game).delete()
        } else {
            library.sramFile(game.id).delete()
        }
        library.stateFile(game.id).delete()
        resume(game).delete()
    }

    fun exportName(game: Game) = "${game.title.replace(Regex("[^A-Za-z0-9 ._-]"), "").trim().ifEmpty { "save" }}.sav"

    // ------------------------------------------------------------ backups

    /** Zips every save and save state, one folder per game. */
    suspend fun backupAll(out: OutputStream): Int = withContext(Dispatchers.IO) {
        var count = 0
        ZipOutputStream(out.buffered()).use { zip ->
            for (game in library.data.value.games) {
                val folder = "${game.title.replace(Regex("[^A-Za-z0-9 ._-]"), "").trim()} [${game.id}]"
                fun add(name: String, file: File) {
                    if (!file.exists()) return
                    zip.putNextEntry(ZipEntry("$folder/$name"))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                    count++
                }
                inGameFile(game)?.let { add(if (it.name.endsWith(".dsv")) "save.dsv" else if (game.system == GameSystem.NDS) "save.sav" else "save.srm", it) }
                add("state.state", library.stateFile(game.id))
                add("resume.state", resume(game))
            }
        }
        count
    }

    /** Puts saves from a backup made by [backupAll] back, matching games by their id. */
    suspend fun restore(uri: Uri): Int = withContext(Dispatchers.IO) {
        val games = library.data.value.games.associateBy { it.id }
        var count = 0
        ZipInputStream(context.contentResolver.openInputStream(uri)!!.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val id = Regex("""\[([0-9a-f-]{36})]/""").find(e.name)?.groupValues?.get(1) ?: continue
                val game = games[id] ?: continue
                val target = when (File(e.name).name) {
                    "save.srm" -> library.sramFile(id)
                    "save.dsv" -> dsv(game)
                    "save.sav" -> dsSav(game)
                    "state.state" -> library.stateFile(id)
                    "resume.state" -> resume(game)
                    else -> null
                } ?: continue
                target.outputStream().use { zip.copyTo(it) }
                count++
            }
        }
        if (count == 0) throw IllegalArgumentException("No saves for games in your library were found in that backup.")
        count
    }

    companion object {
        private val FOOTER = "|<--Snip above here to create a raw sav by excluding this DeSmuME savedata footer:".toByteArray()

        /** DeSmuME's .dsv is the raw save plus a text footer; other emulators want just the raw part. */
        fun stripDsvFooter(bytes: ByteArray): ByteArray {
            outer@ for (i in 0..bytes.size - FOOTER.size) {
                for (j in FOOTER.indices) if (bytes[i + j] != FOOTER[j]) continue@outer
                return bytes.copyOf(i)
            }
            return bytes
        }
    }
}
