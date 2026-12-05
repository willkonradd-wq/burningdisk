package com.burningdisk.app.data

import com.burningdisk.app.patch.Patcher
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class ArchivesTest {

    private val dir = kotlin.io.path.createTempDirectory("arch").toFile()
    private val patch = byteArrayOf(0xD6.toByte(), 0xC3.toByte(), 0xC4.toByte(), 0, 0)

    @Test
    fun zipGivesOnlyPatchFiles() {
        val zip = File(dir, "Renegade Platinum.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("Renegade Platinum/Readme.txt")); z.write("hi".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("Renegade Platinum/Renegade Platinum.xdelta")); z.write(patch); z.closeEntry()
            z.putNextEntry(ZipEntry("../../evil.xdelta")); z.write(patch); z.closeEntry()
        }
        val out = Archives.extract(zip.name, { zip.inputStream() }, { zip }, File(dir, "out")) { it.ext() in Archives.patchExtensions }
        assertEquals(listOf("Renegade Platinum.xdelta", "evil.xdelta"), out.map { it.name })
        assertTrue("entries stay inside the target folder", out.all { it.parentFile == File(dir, "out") })
        assertArrayEquals(patch, out.first().readBytes())
    }

    @Test
    fun sevenZipExtracts() {
        val sz = File(dir, "hack.7z")
        val rom = ByteArray(300_000) { (it * 31).toByte() }
        SevenZOutputFile(sz).use { o ->
            fun add(name: String, data: ByteArray) {
                val f = File(dir, name).apply { writeBytes(data) }
                o.putArchiveEntry(o.createArchiveEntry(f, name))
                o.write(data)
                o.closeArchiveEntry()
            }
            add("game.nds", rom)
            add("notes.txt", "x".toByteArray())
        }
        val out = Archives.extract(sz.name, { sz.inputStream() }, { sz }, File(dir, "out7")) { GameSystem.forExtension(it.ext()) != null }
        assertEquals(listOf("game.nds"), out.map { it.name })
        assertArrayEquals(rom, out.first().readBytes())
    }

    @Test
    fun dsvFooterIsStrippedForExport() {
        val raw = ByteArray(512) { (it % 251).toByte() }
        val footer = "|<--Snip above here to create a raw sav by excluding this DeSmuME savedata footer:\u0000\u0001rest".toByteArray()
        assertArrayEquals(raw, SaveManager.stripDsvFooter(raw + footer))
        assertArrayEquals(raw, SaveManager.stripDsvFooter(raw))
    }

    @Test
    fun sniffsConsolesFromHeaders() {
        fun rom(size: Int, fill: (ByteArray) -> Unit) = File(dir, "x${System.nanoTime()}.bin").apply {
            writeBytes(ByteArray(size).also(fill))
        }
        val logo = byteArrayOf(0x24, 0xFF.toByte(), 0xAE.toByte(), 0x51)
        assertEquals(GameSystem.NDS, RomSniffer.detect(rom(0x400) { logo.copyInto(it, 0xC0) }))
        assertEquals(GameSystem.GBA, RomSniffer.detect(rom(0x400) { logo.copyInto(it, 0x04); it[0xB2] = 0x96.toByte() }))
        val gb = byteArrayOf(0xCE.toByte(), 0xED.toByte(), 0x66, 0x66)
        assertEquals(GameSystem.GB, RomSniffer.detect(rom(0x400) { gb.copyInto(it, 0x104) }))
        assertEquals(GameSystem.GBC, RomSniffer.detect(rom(0x400) { gb.copyInto(it, 0x104); it[0x143] = 0x80.toByte() }))
        assertEquals(GameSystem.N64, RomSniffer.detect(rom(0x400) { byteArrayOf(0x80.toByte(), 0x37, 0x12, 0x40).copyInto(it, 0) }))
        assertEquals(GameSystem.NES, RomSniffer.detect(rom(0x400) { "NES\u001A".toByteArray().copyInto(it, 0) }))
        assertEquals(null, RomSniffer.detect(rom(0x400) {}))
    }

    /**
     * A DS-sized patch made by the real xdelta3 (generated in CI), larger than
     * xdelta's 64 MB source window so the patch reads from several source windows.
     */
    @Test
    fun bigXdeltaStreamsFileToFile() {
        val bigDir = System.getenv("XDELTA_BIG_DIR")?.let(::File)
        assumeTrue("big xdelta vectors not generated", bigDir != null && File(bigDir, "src.nds").exists())
        val src = File(bigDir, "src.nds")
        val expected = File(bigDir, "tgt.nds")
        for (name in listOf("big-default.xdelta", "big-none.xdelta", "big-djw.xdelta")) {
            val p = File(bigDir!!, name)
            if (!p.exists()) continue
            val out = File(dir, "out-$name.nds")
            val start = System.nanoTime()
            Patcher.applyToFile(src, p.readBytes(), out)
            val ms = (System.nanoTime() - start) / 1_000_000
            assertEquals("size for $name", expected.length(), out.length())
            assertEquals("contents for $name", sha(expected), sha(out))
            println("XDELTA-VECTOR ok $name: ${src.length() / 1_000_000} MB ROM patched in $ms ms")
            out.delete()
        }
    }

    private fun sha(f: File): String {
        val md = MessageDigest.getInstance("SHA-1")
        f.inputStream().use { i ->
            val b = ByteArray(1 shl 16)
            while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
