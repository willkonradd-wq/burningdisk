package com.burningdisk.app.patch

import java.io.File
import java.io.RandomAccessFile
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.util.zip.CRC32

/**
 * IPS, UPS and BPS applied on disk instead of in memory, for ROMs too big to
 * hold twice in RAM (DS games are up to 512 MB). The base is memory-mapped and
 * the output is written in place, so memory use stays small. Results match
 * [Patcher.apply] byte for byte (see the tests).
 */
internal object StreamingPatcher {

    fun apply(source: File, patch: ByteArray, out: File) {
        when (Patcher.detect(patch)) {
            PatchFormat.IPS -> ips(source, patch, out)
            PatchFormat.UPS -> ups(source, patch, out)
            PatchFormat.BPS -> bps(source, patch, out)
            else -> throw PatchException("This file isn't a patch BurningDisk recognises (IPS, UPS, BPS or xdelta).")
        }
    }

    private fun crcOf(file: File): Long {
        val crc = CRC32()
        val buf = ByteArray(1 shl 16)
        file.inputStream().use { input ->
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                crc.update(buf, 0, n)
            }
        }
        return crc.value
    }

    private fun crcOf(map: MappedByteBuffer): Long =
        CRC32().apply { update(map.duplicate().apply { position(0) }) }.value

    private fun mapReadWrite(raf: RandomAccessFile, size: Long): MappedByteBuffer {
        if (size > Int.MAX_VALUE) throw PatchException("This ROM is too big to patch.")
        raf.setLength(size)
        return raf.channel.map(FileChannel.MapMode.READ_WRITE, 0, size)
    }

    // ---------------------------------------------------------------- IPS

    private fun ips(source: File, patch: ByteArray, out: File) {
        source.copyTo(out, overwrite = true)
        RandomAccessFile(out, "rw").use { raf ->
            var p = 5
            fun need(n: Int) {
                if (p + n > patch.size) throw PatchException("The IPS patch is cut short or damaged.")
            }
            while (true) {
                need(3)
                if (patch[p] == 'E'.code.toByte() && patch[p + 1] == 'O'.code.toByte() && patch[p + 2] == 'F'.code.toByte()) {
                    p += 3
                    break
                }
                val offset = Patcher.u8(patch, p) shl 16 or (Patcher.u8(patch, p + 1) shl 8) or Patcher.u8(patch, p + 2)
                p += 3
                need(2)
                val len = Patcher.u8(patch, p) shl 8 or Patcher.u8(patch, p + 1)
                p += 2
                raf.seek(offset.toLong())
                if (len > 0) {
                    need(len)
                    raf.write(patch, p, len)
                    p += len
                } else {
                    need(3)
                    val count = Patcher.u8(patch, p) shl 8 or Patcher.u8(patch, p + 1)
                    raf.write(ByteArray(count) { patch[p + 2] })
                    p += 3
                }
            }
            if (p + 3 <= patch.size) {
                raf.setLength((Patcher.u8(patch, p) shl 16 or (Patcher.u8(patch, p + 1) shl 8) or Patcher.u8(patch, p + 2)).toLong())
            }
        }
    }

    // ---------------------------------------------------------------- UPS

    private fun ups(source: File, patch: ByteArray, out: File) {
        if (patch.size < 18) throw PatchException("The UPS patch is cut short or damaged.")
        Patcher.checkPatchCrc(patch)
        val r = Patcher.Reader(patch, 4)
        val inSize = r.varint()
        val outSize = r.varint()
        val inCrc = Patcher.readLe32(patch, patch.size - 12)
        val outCrc = Patcher.readLe32(patch, patch.size - 8)
        if (source.length() != inSize || crcOf(source) != inCrc) throw Patcher.wrongBase(inCrc)

        source.copyTo(out, overwrite = true)
        RandomAccessFile(out, "rw").use { raf ->
            val o = mapReadWrite(raf, outSize)  // grows (zero-filled) or shrinks to the target size
            var pos = 0L
            val end = patch.size - 12
            while (r.pos < end) {
                pos += r.varint()
                while (true) {
                    if (r.pos >= end) throw PatchException("The UPS patch is cut short or damaged.")
                    val x = patch[r.pos++]
                    if (pos < outSize) {
                        val s = if (pos < inSize) o.get(pos.toInt()).toInt() else 0
                        o.put(pos.toInt(), (s xor x.toInt()).toByte())
                    }
                    pos++
                    if (x.toInt() == 0) break
                }
            }
            if (crcOf(o) != outCrc) {
                throw PatchException("Patching finished but the result doesn't match what the hack expects.")
            }
            o.force()
        }
    }

    // ---------------------------------------------------------------- BPS

    private fun bps(source: File, patch: ByteArray, out: File) {
        if (patch.size < 19) throw PatchException("The BPS patch is cut short or damaged.")
        Patcher.checkPatchCrc(patch)
        val r = Patcher.Reader(patch, 4)
        val srcSize = r.varint()
        val dstSize = r.varint()
        val metaSize = r.varint().toInt() // read first: `r.pos += r.varint()` would use the old position
        r.pos += metaSize
        val srcCrc = Patcher.readLe32(patch, patch.size - 12)
        val dstCrc = Patcher.readLe32(patch, patch.size - 8)
        if (source.length() != srcSize || crcOf(source) != srcCrc) throw Patcher.wrongBase(srcCrc)

        FileSource(source).use { src ->
            RandomAccessFile(out, "rw").use { raf ->
                val o = mapReadWrite(raf, dstSize)
                var outPos = 0
                var srcRel = 0L
                var dstRel = 0
                val end = patch.size - 12
                try {
                    while (r.pos < end) {
                        val data = r.varint()
                        val command = (data and 3L).toInt()
                        val length = ((data shr 2) + 1).toInt()
                        when (command) {
                            0 -> repeat(length) { o.put(outPos, src.get(outPos.toLong())); outPos++ }
                            1 -> {
                                o.position(outPos)
                                o.put(patch, r.pos, length)
                                r.pos += length
                                outPos += length
                            }
                            2 -> {
                                val d = r.varint()
                                srcRel += (if ((d and 1L) == 1L) -1 else 1) * (d shr 1)
                                repeat(length) { o.put(outPos++, src.get(srcRel++)) }
                            }
                            else -> {
                                val d = r.varint()
                                dstRel += ((if ((d and 1L) == 1L) -1 else 1) * (d shr 1)).toInt()
                                repeat(length) { o.put(outPos++, o.get(dstRel++)) }
                            }
                        }
                    }
                } catch (e: IndexOutOfBoundsException) {
                    throw PatchException("The BPS patch is damaged or doesn't fit this ROM.")
                }
                if (crcOf(o) != dstCrc) {
                    throw PatchException("Patching finished but the result doesn't match what the hack expects.")
                }
                o.force()
            }
        }
    }
}
