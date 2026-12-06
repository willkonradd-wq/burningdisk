package com.burningdisk.app.patch

import com.burningdisk.app.data.Checksums

class PatchException(message: String) : Exception(message)

enum class PatchFormat(val label: String) {
    IPS("IPS"), UPS("UPS"), BPS("BPS"), XDELTA("xdelta");
}

data class PatchInfo(
    val format: PatchFormat,
    /** CRC32 the base ROM must have, when the format records it (BPS, UPS). */
    val requiredSourceCrc: String?,
    val sourceSize: Long?,
    val targetSize: Long?,
)

/**
 * Applies ROM hack patches. Supports IPS, UPS and BPS, which cover almost
 * every GB/GBA/SNES/N64 hack, plus xdelta (VCDIFF), which most DS hacks use.
 */
object Patcher {

    fun detect(patch: ByteArray): PatchFormat? = when {
        patch.startsWith("PATCH") -> PatchFormat.IPS
        patch.startsWith("UPS1") -> PatchFormat.UPS
        patch.startsWith("BPS1") -> PatchFormat.BPS
        patch.size >= 3 && patch[0] == 0xD6.toByte() && patch[1] == 0xC3.toByte() &&
            patch[2] == 0xC4.toByte() -> PatchFormat.XDELTA
        else -> null
    }

    fun inspect(patch: ByteArray): PatchInfo {
        return when (detect(patch)) {
            PatchFormat.IPS -> PatchInfo(PatchFormat.IPS, null, null, null)
            PatchFormat.XDELTA -> PatchInfo(PatchFormat.XDELTA, null, null, null)
            PatchFormat.UPS, PatchFormat.BPS -> {
                val r = Reader(patch, 4)
                val src = r.varint()
                val dst = r.varint()
                val srcCrc = readLe32(patch, patch.size - 12)
                PatchInfo(detect(patch)!!, Checksums.crc32Hex(srcCrc), src, dst)
            }
            null -> throw PatchException("This file isn't a patch BurningDisk recognises (IPS, UPS, BPS or xdelta).")
        }
    }

    /**
     * Applies [patch] to [source] and returns the patched ROM. For BPS, a
     * SNES ROM with a 512-byte copier header is retried without the header.
     */
    fun apply(source: ByteArray, patch: ByteArray): ByteArray = when (detect(patch)) {
        PatchFormat.IPS -> applyIps(source, patch)
        PatchFormat.UPS -> applyUps(source, patch)
        PatchFormat.BPS -> {
            val required = readLe32(patch, patch.size - 12)
            if (Checksums.crc32(source) != required && source.size % 1024 == 512) {
                val stripped = source.copyOfRange(512, source.size)
                if (Checksums.crc32(stripped) == required) applyBps(stripped, patch)
                else applyBps(source, patch)
            } else {
                applyBps(source, patch)
            }
        }
        PatchFormat.XDELTA -> ArrayTarget().also { Xdelta.apply(ArraySource(source), patch, it) }.bytes()
        null -> throw PatchException("This file isn't a patch BurningDisk recognises (IPS, UPS, BPS or xdelta).")
    }

    /**
     * Patches straight from file to file. Large ROMs and xdelta patches stream
     * through memory-mapped files so big DS games don't run the phone out of memory.
     */
    fun applyToFile(
        sourceFile: java.io.File,
        patch: ByteArray,
        outFile: java.io.File,
        streamAbove: Long = 32L shl 20,
    ) {
        try {
            when {
                detect(patch) == PatchFormat.XDELTA ->
                    FileSource(sourceFile).use { src -> FileTarget(outFile).use { dst -> Xdelta.apply(src, patch, dst) } }
                // Big ROMs (DS games are up to 512 MB) are patched straight on disk.
                sourceFile.length() > streamAbove -> StreamingPatcher.apply(sourceFile, patch, outFile)
                else -> outFile.writeBytes(apply(sourceFile.readBytes(), patch))
            }
        } catch (e: Throwable) {
            outFile.delete()
            if (e is OutOfMemoryError) throw PatchException("Not enough memory to patch a ROM this size.")
            throw e
        }
    }

    // ---------------------------------------------------------------- IPS

    fun applyIps(source: ByteArray, patch: ByteArray): ByteArray {
        var out = source.copyOf()
        var size = out.size
        var p = 5
        fun need(n: Int) {
            if (p + n > patch.size) throw PatchException("The IPS patch is cut short or damaged.")
        }
        fun ensure(len: Int) {
            if (len > out.size) out = out.copyOf(maxOf(len, out.size * 2))
            if (len > size) size = len
        }
        while (true) {
            need(3)
            if (patch[p] == 'E'.code.toByte() && patch[p + 1] == 'O'.code.toByte() &&
                patch[p + 2] == 'F'.code.toByte()
            ) {
                p += 3
                break
            }
            val offset = u8(patch, p) shl 16 or (u8(patch, p + 1) shl 8) or u8(patch, p + 2)
            p += 3
            need(2)
            val len = u8(patch, p) shl 8 or u8(patch, p + 1)
            p += 2
            if (len > 0) {
                need(len)
                ensure(offset + len)
                System.arraycopy(patch, p, out, offset, len)
                p += len
            } else {
                need(3)
                val count = u8(patch, p) shl 8 or u8(patch, p + 1)
                val value = patch[p + 2]
                p += 3
                ensure(offset + count)
                java.util.Arrays.fill(out, offset, offset + count, value)
            }
        }
        // Optional truncation extension.
        if (p + 3 <= patch.size) {
            size = u8(patch, p) shl 16 or (u8(patch, p + 1) shl 8) or u8(patch, p + 2)
        }
        return out.copyOf(size)
    }

    // ---------------------------------------------------------------- UPS

    fun applyUps(source: ByteArray, patch: ByteArray): ByteArray {
        if (patch.size < 18) throw PatchException("The UPS patch is cut short or damaged.")
        checkPatchCrc(patch)
        val r = Reader(patch, 4)
        val inSize = r.varint().toInt()
        val outSize = r.varint().toInt()
        val inCrc = readLe32(patch, patch.size - 12)
        val outCrc = readLe32(patch, patch.size - 8)
        if (source.size != inSize || Checksums.crc32(source) != inCrc) {
            throw wrongBase(inCrc)
        }
        val out = source.copyOf(outSize)
        var pos = 0
        val end = patch.size - 12
        while (r.pos < end) {
            pos += r.varint().toInt()
            while (true) {
                if (r.pos >= end) throw PatchException("The UPS patch is cut short or damaged.")
                val x = patch[r.pos++]
                if (pos < outSize) {
                    val s = if (pos < source.size) source[pos].toInt() else 0
                    out[pos] = (s xor x.toInt()).toByte()
                }
                pos++
                if (x.toInt() == 0) break
            }
        }
        if (Checksums.crc32(out) != outCrc) {
            throw PatchException("Patching finished but the result doesn't match what the hack expects.")
        }
        return out
    }

    // ---------------------------------------------------------------- BPS

    fun applyBps(source: ByteArray, patch: ByteArray): ByteArray {
        if (patch.size < 19) throw PatchException("The BPS patch is cut short or damaged.")
        checkPatchCrc(patch)
        val r = Reader(patch, 4)
        val srcSize = r.varint().toInt()
        val dstSize = r.varint().toInt()
        val metaSize = r.varint().toInt()
        r.pos += metaSize
        val srcCrc = readLe32(patch, patch.size - 12)
        val dstCrc = readLe32(patch, patch.size - 8)
        if (source.size != srcSize || Checksums.crc32(source) != srcCrc) {
            throw wrongBase(srcCrc)
        }
        val out = ByteArray(dstSize)
        var outPos = 0
        var srcRel = 0
        var dstRel = 0
        val end = patch.size - 12
        try {
            while (r.pos < end) {
                val data = r.varint()
                val command = (data and 3L).toInt()
                val length = ((data shr 2) + 1).toInt()
                when (command) {
                    0 -> { // SourceRead
                        System.arraycopy(source, outPos, out, outPos, length)
                        outPos += length
                    }
                    1 -> { // TargetRead
                        System.arraycopy(patch, r.pos, out, outPos, length)
                        r.pos += length
                        outPos += length
                    }
                    2 -> { // SourceCopy
                        val d = r.varint()
                        srcRel += ((if ((d and 1L) == 1L) -1 else 1) * (d shr 1)).toInt()
                        System.arraycopy(source, srcRel, out, outPos, length)
                        srcRel += length
                        outPos += length
                    }
                    else -> { // TargetCopy, may overlap so copy byte by byte
                        val d = r.varint()
                        dstRel += ((if ((d and 1L) == 1L) -1 else 1) * (d shr 1)).toInt()
                        repeat(length) { out[outPos++] = out[dstRel++] }
                    }
                }
            }
        } catch (e: IndexOutOfBoundsException) {
            throw PatchException("The BPS patch is damaged or doesn't fit this ROM.")
        }
        if (Checksums.crc32(out) != dstCrc) {
            throw PatchException("Patching finished but the result doesn't match what the hack expects.")
        }
        return out
    }

    // ------------------------------------------------------------ helpers

    internal fun wrongBase(expectedCrc: Long) = PatchException(
        "This patch needs a different base ROM (CRC32 ${Checksums.crc32Hex(expectedCrc)}). " +
            "Check the hack's instructions for the exact version.",
    )

    internal fun checkPatchCrc(patch: ByteArray) {
        val stored = readLe32(patch, patch.size - 4)
        val actual = java.util.zip.CRC32().apply { update(patch, 0, patch.size - 4) }.value
        if (stored != actual) throw PatchException("The patch file is damaged (checksum mismatch). Try downloading it again.")
    }

    private fun ByteArray.startsWith(magic: String): Boolean =
        size >= magic.length && magic.indices.all { this[it] == magic[it].code.toByte() }

    internal fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF

    internal fun readLe32(b: ByteArray, i: Int): Long =
        (u8(b, i).toLong()) or (u8(b, i + 1).toLong() shl 8) or
            (u8(b, i + 2).toLong() shl 16) or (u8(b, i + 3).toLong() shl 24)

    /** Byuu-style variable-length number used by both UPS and BPS. */
    internal class Reader(val b: ByteArray, var pos: Int) {
        fun varint(): Long {
            var value = 0L
            var shift = 1L
            while (true) {
                if (pos >= b.size) throw PatchException("The patch is cut short or damaged.")
                val x = b[pos++].toInt() and 0xFF
                value += (x and 0x7F) * shift
                if ((x and 0x80) != 0) break
                shift = shift shl 7
                value += shift
            }
            return value
        }
    }
}
