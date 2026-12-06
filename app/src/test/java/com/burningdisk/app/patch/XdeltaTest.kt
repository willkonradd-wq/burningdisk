package com.burningdisk.app.patch

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Adler32
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.tukaani.xz.FilterOptions
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZ
import org.tukaani.xz.XZOutputStream

class XdeltaTest {

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    /** VCDIFF big-endian base-128 number. */
    private fun vint(v: Long): ByteArray {
        val groups = mutableListOf((v and 0x7F).toInt())
        var x = v shr 7
        while (x > 0) {
            groups.add(0, ((x and 0x7F) or 0x80).toInt())
            x = x shr 7
        }
        return ByteArray(groups.size) { groups[it].toByte() }
    }

    private fun adler(b: ByteArray) = Adler32().apply { update(b) }.value

    private val source = ByteArray(16) { it.toByte() }
    private val target = bytes(0, 1, 2, 3, 0xAA, 0xBB, 8, 9, 10, 0xAA, 0xBB, 8, 9, 0x77, 0x77, 0x77)

    // COPY 4 @0 (SELF) | ADD 2 | COPY 3 @8 (SELF, size in inst) | COPY 4 HERE-5 (from target) | RUN 3
    private val data = bytes(0xAA, 0xBB, 0x77)
    private val inst = bytes(20, 3, 19, 3, 36, 0, 3)
    private val addr = bytes(0, 8, 5)

    private fun window(
        out: ByteArrayOutputStream,
        tgt: ByteArray,
        d: ByteArray,
        i: ByteArray,
        a: ByteArray,
        deltaInd: Int = 0,
        checksum: Boolean = true,
    ) {
        out.write(if (checksum) 0x05 else 0x01) // VCD_SOURCE (+ VCD_ADLER32)
        out.write(vint(source.size.toLong())); out.write(vint(0))
        val body = ByteArrayOutputStream().apply {
            write(vint(tgt.size.toLong()))
            write(deltaInd)
            write(vint(d.size.toLong())); write(vint(i.size.toLong())); write(vint(a.size.toLong()))
            if (checksum) {
                val c = adler(tgt)
                write(bytes((c shr 24).toInt() and 0xFF, (c shr 16).toInt() and 0xFF, (c shr 8).toInt() and 0xFF, c.toInt() and 0xFF))
            }
            write(d); write(i); write(a)
        }.toByteArray()
        out.write(vint(body.size.toLong()))
        out.write(body)
    }

    private fun header(out: ByteArrayOutputStream, secondary: Int? = null) {
        out.write(bytes(0xD6, 0xC3, 0xC4, 0))
        if (secondary == null) {
            out.write(0x04)                       // VCD_APPHEADER only
        } else {
            out.write(0x05); out.write(secondary) // VCD_SECONDARY + VCD_APPHEADER
        }
        val app = "src.nds//tgt.nds/".toByteArray()
        out.write(vint(app.size.toLong())); out.write(app)
    }

    @Test
    fun decodesAllInstructionTypesAndAddressModes() {
        val patch = ByteArrayOutputStream().apply {
            header(this)
            window(this, target, data, inst, addr)
        }.toByteArray()
        assertEquals(PatchFormat.XDELTA, Patcher.detect(patch))
        assertArrayEquals(target, Patcher.apply(source, patch))
    }

    @Test
    fun multipleWindowsAppend() {
        val patch = ByteArrayOutputStream().apply {
            header(this)
            window(this, target, data, inst, addr)
            window(this, target, data, inst, addr, checksum = false)
        }.toByteArray()
        assertArrayEquals(target + target, Patcher.apply(source, patch))
    }

    @Test
    fun wrongBaseIsCaughtByChecksum() {
        val patch = ByteArrayOutputStream().apply { header(this); window(this, target, data, inst, addr) }.toByteArray()
        val other = ByteArray(16) { (it + 1).toByte() }
        val e = assertThrows(PatchException::class.java) { Patcher.apply(other, patch) }
        assertTrue(e.message!!.contains("base ROM"))
    }

    @Test
    fun lzmaSecondaryAcrossWindows() {
        // One continuous .xz stream per section type, sync-flushed after each window, like xdelta3 -S lzma.
        class Section {
            val sink = ByteArrayOutputStream()
            val xz = XZOutputStream(sink, arrayOf<FilterOptions>(LZMA2Options()), XZ.CHECK_NONE)
            var taken = 0
            fun encode(plain: ByteArray): ByteArray {
                xz.write(plain); xz.flush()
                val all = sink.toByteArray()
                val chunk = all.copyOfRange(taken, all.size)
                taken = all.size
                return vint(plain.size.toLong()) + chunk
            }
        }
        val sd = Section(); val si = Section(); val sa = Section()
        val patch = ByteArrayOutputStream().apply {
            header(this, secondary = 2)
            repeat(3) { window(this, target, sd.encode(data), si.encode(inst), sa.encode(addr), deltaInd = 0x07) }
        }.toByteArray()
        assertArrayEquals(target + target + target, Patcher.apply(source, patch))
    }

    @Test
    fun fgkIsReportedClearly() {
        val patch = ByteArrayOutputStream().apply { header(this, secondary = 16); window(this, target, data, inst, addr) }.toByteArray()
        val e = assertThrows(PatchException::class.java) { Patcher.apply(source, patch) }
        assertTrue(e.message!!.contains("FGK"))
    }

    @Test
    fun streamsFileToFile() {
        val dir = createTempDirectory()
        val src = File(dir, "base.nds").apply { writeBytes(source) }
        val out = File(dir, "hack.nds")
        val patch = ByteArrayOutputStream().apply { header(this); window(this, target, data, inst, addr) }.toByteArray()
        Patcher.applyToFile(src, patch, out)
        assertArrayEquals(target, out.readBytes())
    }

    /**
     * Patches made by the real xdelta3 tool. CI generates them (see build.yml);
     * locally the test is skipped if they're missing.
     */
    @Test
    fun realXdelta3Patches() {
        val dir = javaClass.getResource("/xdelta/src.bin")?.let { File(it.toURI()).parentFile }
        assumeTrue("xdelta3 vectors not generated", dir != null)
        val src = File(dir, "src.bin").readBytes()
        val tgt = File(dir, "tgt.bin").readBytes()
        val patches = dir!!.listFiles { f -> f.name.endsWith(".xdelta") }!!.sortedBy { it.name }
        assertTrue("expected generated patches", patches.isNotEmpty())
        var decoded = 0
        for (p in patches) {
            val bytes = p.readBytes()
            try {
                val out = Patcher.apply(src, bytes)
                assertArrayEquals("patch ${p.name}", tgt, out)
                decoded++
                println("XDELTA-VECTOR ok ${p.name} (${bytes.size} bytes, secondary=${secondaryOf(bytes)})")
            } catch (e: PatchException) {
                if (e.message!!.contains("FGK")) {
                    println("XDELTA-VECTOR skipped ${p.name}: ${e.message}")
                } else {
                    throw AssertionError("patch ${p.name} failed: ${e.message}", e)
                }
            }
        }
        assertTrue("decoded at least the uncompressed patch", decoded > 0)
        if (File(dir, "djw.xdelta").exists()) {
            assertArrayEquals("DJW patch", tgt, Patcher.apply(src, File(dir, "djw.xdelta").readBytes()))
        }
        // And a wrong base must be rejected, not silently produce garbage.
        val none = File(dir, "none.xdelta").readBytes()
        // Byte 1000 is copied unchanged into the target, so damaging it must be noticed.
        val wrong = src.copyOf().also { it[1000] = (it[1000] + 1).toByte() }
        assertThrows(PatchException::class.java) { Patcher.apply(wrong, none) }
    }

    private fun secondaryOf(p: ByteArray) = if ((p[4].toInt() and 1) != 0) p[5].toInt() else 0

    private fun createTempDirectory(): File =
        kotlin.io.path.createTempDirectory("xd").toFile()
}
