package com.burningdisk.app.data

import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream
import org.apache.commons.compress.archivers.sevenz.SevenZFile

/**
 * Pulls files out of .zip and .7z archives, which is how most ROMs and hack
 * patches are downloaded. Only the file name of each entry is kept, so an
 * archive can't write outside [dir].
 */
object Archives {

    val patchExtensions = setOf("ips", "ups", "bps", "xdelta", "xdelta3", "vcdiff", "delta", "xd")

    fun kind(name: String): String? = when (name.ext()) {
        "zip" -> "zip"
        "7z" -> "7z"
        "rar" -> "rar"
        else -> null
    }

    class UnsupportedArchive(message: String) : Exception(message)

    /** True if the file starts like an IPS, UPS, BPS or xdelta patch, whatever its name. */
    fun looksLikePatch(file: File): Boolean = runCatching {
        val head = ByteArray(5)
        val n = file.inputStream().use { it.read(head) }
        n >= 4 && com.burningdisk.app.patch.Patcher.detect(head.copyOf(n)) != null
    }.getOrDefault(false)

    /**
     * Extracts every entry whose name passes [accept] into [dir].
     * [open] gives a fresh stream of the archive; [archiveFile] is used for .7z,
     * which needs random access.
     */
    fun extract(
        name: String,
        open: () -> InputStream,
        archiveFile: () -> File,
        dir: File,
        accept: (String) -> Boolean,
    ): List<File> {
        dir.mkdirs()
        val out = mutableListOf<File>()
        when (kind(name)) {
            "zip" -> ZipInputStream(open().buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    val entryName = File(e.name).name
                    if (!e.isDirectory && entryName.isNotEmpty() && accept(entryName)) {
                        val f = unique(dir, entryName)
                        f.outputStream().use { zip.copyTo(it, 1 shl 16) }
                        out += f
                    }
                }
            }
            "7z" -> SevenZFile(archiveFile()).use { sz ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val e = sz.nextEntry ?: break
                    val entryName = File(e.name).name
                    if (!e.isDirectory && entryName.isNotEmpty() && accept(entryName)) {
                        val f = unique(dir, entryName)
                        f.outputStream().use { o ->
                            while (true) {
                                val n = sz.read(buf)
                                if (n < 0) break
                                o.write(buf, 0, n)
                            }
                        }
                        out += f
                    }
                }
            }
            "rar" -> try {
                com.github.junrar.Archive(archiveFile()).use { rar ->
                    for (h in rar.fileHeaders) {
                        val entryName = File(h.fileName.replace('\\', '/')).name
                        if (!h.isDirectory && entryName.isNotEmpty() && accept(entryName)) {
                            val f = unique(dir, entryName)
                            f.outputStream().use { rar.extractFile(h, it) }
                            out += f
                        }
                    }
                }
            } catch (e: com.github.junrar.exception.UnsupportedRarV5Exception) {
                throw UnsupportedArchive("This is a RAR5 archive, which BurningDisk can't open. Extract it with another app first, or use the .zip/.7z version.")
            }
            else -> throw UnsupportedArchive("$name isn't an archive.")
        }
        return out
    }

    private fun unique(dir: File, name: String): File {
        var f = File(dir, name)
        var i = 2
        while (f.exists()) f = File(dir, "${name.substringBeforeLast('.')} ($i).${name.ext()}").also { i++ }
        return f
    }
}

/**
 * Works out the console from a ROM's own header, for files whose extension
 * doesn't say (or lies). Returns null when it can't tell (SNES, PS1).
 */
object RomSniffer {
    private val nintendoLogo = byteArrayOf(0x24, 0xFF.toByte(), 0xAE.toByte(), 0x51)
    private val gbLogo = byteArrayOf(0xCE.toByte(), 0xED.toByte(), 0x66, 0x66)

    fun detect(file: File): GameSystem? {
        val head = ByteArray(0x200)
        val n = file.inputStream().use { it.read(head) }
        if (n < 16) return null
        fun at(off: Int, sig: ByteArray) = n >= off + sig.size && sig.indices.all { head[off + it] == sig[it] }
        return when {
            at(0, byteArrayOf(0x4E, 0x45, 0x53, 0x1A)) -> GameSystem.NES
            at(0xC0, nintendoLogo) -> GameSystem.NDS
            at(0x04, nintendoLogo) && n > 0xB2 && head[0xB2] == 0x96.toByte() -> GameSystem.GBA
            at(0x104, gbLogo) -> if (n > 0x143 && (head[0x143].toInt() and 0x80) != 0) GameSystem.GBC else GameSystem.GB
            at(0, byteArrayOf(0x80.toByte(), 0x37, 0x12, 0x40)) ||
                at(0, byteArrayOf(0x37, 0x80.toByte(), 0x40, 0x12)) ||
                at(0, byteArrayOf(0x40, 0x12, 0x37, 0x80.toByte())) -> GameSystem.N64
            else -> null
        }
    }
}

/** A patch picked on the home screen, waiting for the patch screen to open it. */
object PendingPatch {
    @Volatile private var uri: android.net.Uri? = null
    fun set(value: android.net.Uri) { uri = value }
    fun take(): android.net.Uri? = uri.also { uri = null }
}
