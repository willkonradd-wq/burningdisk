package com.burningdisk.app.patch

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PatcherTest {

    private fun crc(b: ByteArray) = CRC32().apply { update(b) }.value

    private fun ByteArrayOutputStream.le32(v: Long) {
        for (i in 0 until 4) write(((v shr (8 * i)) and 0xFF).toInt())
    }

    private fun ByteArrayOutputStream.varint(value: Long) {
        var v = value
        while (true) {
            val x = (v and 0x7F).toInt()
            v = v shr 7
            if (v == 0L) {
                write(0x80 or x); return
            }
            write(x)
            v--
        }
    }

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    // ------------------------------------------------------------------ IPS

    @Test
    fun ipsAppliesRecordsRleAndGrowth() {
        val source = ByteArray(16)
        val patch = ByteArrayOutputStream().apply {
            write("PATCH".toByteArray())
            write(bytes(0, 0, 2, 0, 3, 1, 2, 3))          // offset 2, 3 bytes
            write(bytes(0, 0, 10, 0, 0, 0, 4, 7))         // RLE: offset 10, 4 x 0x07
            write(bytes(0, 0, 16, 0, 2, 9, 9))            // grows file to 18
            write("EOF".toByteArray())
        }.toByteArray()

        val expected = ByteArray(18).also {
            it[2] = 1; it[3] = 2; it[4] = 3
            for (i in 10..13) it[i] = 7
            it[16] = 9; it[17] = 9
        }
        assertEquals(PatchFormat.IPS, Patcher.detect(patch))
        assertArrayEquals(expected, Patcher.apply(source, patch))
    }

    @Test
    fun ipsHonoursTruncation() {
        val source = ByteArray(32) { 5 }
        val patch = ByteArrayOutputStream().apply {
            write("PATCH".toByteArray())
            write(bytes(0, 0, 0, 0, 1, 1))
            write("EOF".toByteArray())
            write(bytes(0, 0, 8))
        }.toByteArray()
        val out = Patcher.apply(source, patch)
        assertEquals(8, out.size)
        assertEquals(1.toByte(), out[0])
    }

    // ------------------------------------------------------------------ BPS

    private fun bpsPatch(source: ByteArray, target: ByteArray): ByteArray {
        val body = ByteArrayOutputStream().apply {
            write("BPS1".toByteArray())
            varint(source.size.toLong())
            varint(target.size.toLong())
            varint(0)
            varint(((4 - 1).toLong() shl 2) or 0)                 // SourceRead 4
            varint(((2 - 1).toLong() shl 2) or 1); write(bytes(0xAA, 0xBB)) // TargetRead 2
            varint(((3 - 1).toLong() shl 2) or 2); varint(8L shl 1)          // SourceCopy 3 @ +8
            varint(((4 - 1).toLong() shl 2) or 3); varint(4L shl 1)          // TargetCopy 4 @ +4
            le32(crc(source))
            le32(crc(target))
        }.toByteArray()
        return ByteArrayOutputStream().apply { write(body); le32(crc(body)) }.toByteArray()
    }

    private val bpsSource = ByteArray(16) { it.toByte() }
    private val bpsTarget = bytes(0, 1, 2, 3, 0xAA, 0xBB, 8, 9, 10, 0xAA, 0xBB, 8, 9)

    @Test
    fun bpsAppliesAllFourActions() {
        val patch = bpsPatch(bpsSource, bpsTarget)
        val info = Patcher.inspect(patch)
        assertEquals(PatchFormat.BPS, info.format)
        assertEquals("%08X".format(crc(bpsSource)), info.requiredSourceCrc)
        assertArrayEquals(bpsTarget, Patcher.apply(bpsSource, patch))
    }

    @Test
    fun bpsStripsSnesCopierHeader() {
        // A source whose size is n*1024 + 512, so header detection kicks in.
        val clean = ByteArray(1024) { (it * 7).toByte() }
        val withHeader = ByteArray(512) + clean
        val target = clean.copyOf(13).also { it[4] = 0xAA.toByte(); it[5] = 0xBB.toByte() }
        // Simple patch: SourceRead 4, TargetRead 2, SourceRead 7 (positions 6..12).
        val body = ByteArrayOutputStream().apply {
            write("BPS1".toByteArray())
            varint(clean.size.toLong()); varint(target.size.toLong()); varint(0)
            varint(((4 - 1).toLong() shl 2) or 0)
            varint(((2 - 1).toLong() shl 2) or 1); write(bytes(0xAA, 0xBB))
            varint(((7 - 1).toLong() shl 2) or 0)
            le32(crc(clean)); le32(crc(target))
        }.toByteArray()
        val patch = ByteArrayOutputStream().apply { write(body); le32(crc(body)) }.toByteArray()
        assertArrayEquals(target, Patcher.apply(withHeader, patch))
    }

    @Test
    fun bpsRejectsWrongBase() {
        val patch = bpsPatch(bpsSource, bpsTarget)
        assertThrows(PatchException::class.java) {
            Patcher.apply(ByteArray(16) { 1 }, patch)
        }
    }

    @Test
    fun bpsRejectsCorruptPatch() {
        val patch = bpsPatch(bpsSource, bpsTarget)
        patch[6] = (patch[6] + 1).toByte()
        assertThrows(PatchException::class.java) { Patcher.apply(bpsSource, patch) }
    }

    // ------------------------------------------------------------------ UPS

    @Test
    fun upsXorsHunks() {
        val source = ByteArray(8) { 0x10 }
        val target = bytes(0x10, 0x10, 0x11, 0x13, 0x10, 0x10, 0x10, 0x10)
        val body = ByteArrayOutputStream().apply {
            write("UPS1".toByteArray())
            varint(8); varint(8)
            varint(2); write(bytes(0x01, 0x03, 0x00))
            le32(crc(source)); le32(crc(target))
        }.toByteArray()
        val patch = ByteArrayOutputStream().apply { write(body); le32(crc(body)) }.toByteArray()
        assertEquals(PatchFormat.UPS, Patcher.inspect(patch).format)
        assertArrayEquals(target, Patcher.apply(source, patch))
    }

    @Test
    fun xdeltaIsReportedNotCrashed() {
        val patch = bytes(0xD6, 0xC3, 0xC4, 0, 0, 0)
        assertEquals(PatchFormat.XDELTA, Patcher.detect(patch))
        assertThrows(PatchException::class.java) { Patcher.apply(ByteArray(4), patch) }
    }

    @Test
    fun unknownFileIsRejected() {
        assertThrows(PatchException::class.java) { Patcher.inspect(bytes(1, 2, 3, 4)) }
    }

    // ------------------------------------------------- streaming (big ROMs)

    private fun streamed(source: ByteArray, patch: ByteArray): ByteArray {
        val dir = kotlin.io.path.createTempDirectory("stream").toFile()
        val src = java.io.File(dir, "base.bin").apply { writeBytes(source) }
        val out = java.io.File(dir, "out.bin")
        Patcher.applyToFile(src, patch, out, streamAbove = 0)
        return out.readBytes()
    }

    @Test
    fun streamingIpsMatchesInMemory() {
        val source = ByteArray(16)
        val patch = ByteArrayOutputStream().apply {
            write("PATCH".toByteArray())
            write(bytes(0, 0, 2, 0, 3, 1, 2, 3))
            write(bytes(0, 0, 10, 0, 0, 0, 4, 7))
            write(bytes(0, 0, 16, 0, 2, 9, 9))
            write("EOF".toByteArray())
        }.toByteArray()
        assertArrayEquals(Patcher.apply(source, patch), streamed(source, patch))
        val trunc = ByteArrayOutputStream().apply {
            write("PATCH".toByteArray()); write(bytes(0, 0, 0, 0, 1, 1)); write("EOF".toByteArray()); write(bytes(0, 0, 8))
        }.toByteArray()
        val big = ByteArray(32) { 5 }
        assertArrayEquals(Patcher.apply(big, trunc), streamed(big, trunc))
    }

    @Test
    fun streamingBpsMatchesInMemory() {
        val patch = bpsPatch(bpsSource, bpsTarget)
        assertArrayEquals(bpsTarget, streamed(bpsSource, patch))
        assertThrows(PatchException::class.java) { streamed(ByteArray(16) { 1 }, patch) }
    }

    @Test
    fun streamingUpsMatchesInMemory() {
        val source = ByteArray(8) { 0x10 }
        // Grows the file too: target is 10 bytes.
        val target = bytes(0x10, 0x10, 0x11, 0x13, 0x10, 0x10, 0x10, 0x10, 0x00, 0x05)
        val body = ByteArrayOutputStream().apply {
            write("UPS1".toByteArray())
            varint(8); varint(10)
            varint(2); write(bytes(0x01, 0x03, 0x00))
            varint(4); write(bytes(0x05, 0x00))
            le32(crc(source)); le32(crc(target))
        }.toByteArray()
        val patch = ByteArrayOutputStream().apply { write(body); le32(crc(body)) }.toByteArray()
        assertArrayEquals(target, Patcher.apply(source, patch))
        assertArrayEquals(target, streamed(source, patch))
    }
}
