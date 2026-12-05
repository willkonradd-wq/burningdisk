package com.burningdisk.app.patch

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import java.util.zip.Adler32
import org.tukaani.xz.XZInputStream

/** Random access to the base ROM. */
interface PatchSource {
    val size: Long
    fun get(pos: Long): Byte
}

/** Where the patched ROM is written. Must allow reading back for VCD_TARGET windows. */
interface PatchTarget {
    val size: Long
    fun write(bytes: ByteArray, off: Int, len: Int)
    fun read(pos: Long, len: Int): ByteArray
}

class ArraySource(private val bytes: ByteArray) : PatchSource {
    override val size: Long get() = bytes.size.toLong()
    override fun get(pos: Long): Byte = bytes[pos.toInt()]
}

class ArrayTarget : PatchTarget {
    private val out = ByteArrayOutputStream()
    override val size: Long get() = out.size().toLong()
    override fun write(bytes: ByteArray, off: Int, len: Int) = out.write(bytes, off, len)
    override fun read(pos: Long, len: Int): ByteArray = out.toByteArray().copyOfRange(pos.toInt(), pos.toInt() + len)
    fun bytes(): ByteArray = out.toByteArray()
}

/** Memory-maps the base ROM so 128 MB+ DS games don't have to fit in the heap. */
class FileSource(file: File) : PatchSource, AutoCloseable {
    private val raf = RandomAccessFile(file, "r")
    private val map: MappedByteBuffer = raf.channel.map(FileChannel.MapMode.READ_ONLY, 0, raf.length())
    override val size: Long = raf.length()
    override fun get(pos: Long): Byte = map.get(pos.toInt())
    override fun close() = raf.close()
}

class FileTarget(file: File) : PatchTarget, AutoCloseable {
    private val raf = RandomAccessFile(file, "rw").apply { setLength(0) }
    override var size: Long = 0
        private set
    override fun write(bytes: ByteArray, off: Int, len: Int) {
        raf.seek(size)
        raf.write(bytes, off, len)
        size += len
    }
    override fun read(pos: Long, len: Int): ByteArray {
        val b = ByteArray(len)
        raf.seek(pos)
        raf.readFully(b)
        return b
    }
    override fun close() = raf.close()
}

/**
 * Decoder for xdelta3 patches (VCDIFF, RFC 3284, plus xdelta's extensions:
 * application header, per-window Adler-32 and LZMA secondary compression).
 * Many DS ROM hacks are distributed this way.
 */
object Xdelta {

    private const val NOOP = 0
    private const val ADD = 1
    private const val RUN = 2
    private const val COPY = 3

    private const val S_NEAR = 4
    private const val S_SAME = 3

    private class Inst(val type: Int, val size: Int, val mode: Int)

    /** Byte lookup in the window's copy source. A primitive interface, so no boxing per byte. */
    private fun interface Segment {
        fun get(i: Long): Byte
    }

    /** The RFC 3284 default code table: (inst1, inst2) for each opcode byte. */
    private val codeTable: Array<Pair<Inst, Inst>> = buildList {
        val none = Inst(NOOP, 0, 0)
        add(Inst(RUN, 0, 0) to none)
        for (s in 0..17) add(Inst(ADD, s, 0) to none)
        for (mode in 0..8) {
            add(Inst(COPY, 0, mode) to none)
            for (s in 4..18) add(Inst(COPY, s, mode) to none)
        }
        for (mode in 0..5) for (a in 1..4) for (c in 4..6) add(Inst(ADD, a, 0) to Inst(COPY, c, mode))
        for (mode in 6..8) for (a in 1..4) add(Inst(ADD, a, 0) to Inst(COPY, 4, mode))
        for (mode in 0..8) add(Inst(COPY, 4, mode) to Inst(ADD, 1, 0))
    }.toTypedArray().also { check(it.size == 256) }

    fun isXdelta(patch: ByteArray) = patch.size >= 4 &&
        patch[0] == 0xD6.toByte() && patch[1] == 0xC3.toByte() && patch[2] == 0xC4.toByte()

    fun apply(source: PatchSource, patch: ByteArray, target: PatchTarget) {
        if (!isXdelta(patch)) throw PatchException("This isn't an xdelta patch.")
        val r = Cursor(patch, 4)
        val hdr = r.byte()
        var secondary: Int? = null
        if ((hdr and 0x01) != 0) secondary = r.byte()
        if ((hdr and 0x02) != 0) throw PatchException("This xdelta patch uses a custom code table, which isn't supported.")
        if ((hdr and 0x04) != 0) r.skip(r.varint().toInt()) // application header (file names)

        val sections: Array<Secondary>? = when (secondary) {
            null -> null
            1 -> Array(3) { DjwSection }
            2 -> Array(3) { LzmaSection() }
            16 -> throw PatchException(
                "This xdelta patch uses xdelta's rare FGK compression, which BurningDisk can't read yet. " +
                    "Ask for (or make) a version made with xdelta3 -S lzma or -S none.",
            )
            else -> throw PatchException("This xdelta patch uses an unknown compression mode ($secondary).")
        }

        while (r.pos < patch.size) {
            val win = r.byte()
            if ((win and 0x03) == 0x03) throw PatchException("The xdelta patch is damaged (bad window).")
            var segLen = 0L
            var segPos = 0L
            if ((win and 0x03) != 0) {
                segLen = r.varint()
                segPos = r.varint()
            }
            r.varint() // length of the delta encoding
            val targetLen = r.varint().toInt()
            val deltaInd = r.byte()
            val dataLen = r.varint().toInt()
            val instLen = r.varint().toInt()
            val addrLen = r.varint().toInt()
            var adler: Long? = null
            if ((win and 0x04) != 0) adler = r.be32()

            var data = r.take(dataLen)
            var inst = r.take(instLen)
            var addr = r.take(addrLen)
            if (deltaInd != 0) {
                val s = sections ?: throw PatchException("The xdelta patch is damaged (unexpected compression flags).")
                if ((deltaInd and 0x01) != 0) data = s[0].decode(data)
                if ((deltaInd and 0x02) != 0) inst = s[1].decode(inst)
                if ((deltaInd and 0x04) != 0) addr = s[2].decode(addr)
            }

            // The window's copy source: part of the base ROM, or of output already written.
            val segment: Segment
            val start = segPos
            if ((win and 0x01) != 0) {
                if (start + segLen > source.size) throw wrongBase()
                segment = Segment { i -> source.get(start + i) }
            } else if ((win and 0x02) != 0) {
                val bytes = target.read(start, segLen.toInt())
                segment = Segment { i -> bytes[i.toInt()] }
            } else {
                segment = Segment { throw PatchException("The xdelta patch is damaged (copy without source).") }
            }

            val out = decodeWindow(segLen, segment, targetLen, Cursor(data, 0), Cursor(inst, 0), Cursor(addr, 0))
            if (adler != null) {
                val actual = Adler32().apply { update(out) }.value
                if (actual != adler) throw wrongBase()
            }
            target.write(out, 0, out.size)
        }
    }

    private fun decodeWindow(
        segLen: Long,
        segment: Segment,
        targetLen: Int,
        data: Cursor,
        inst: Cursor,
        addr: Cursor,
    ): ByteArray {
        val out = ByteArray(targetLen)
        var t = 0
        val near = LongArray(S_NEAR)
        var nextSlot = 0
        val same = LongArray(S_SAME * 256)

        fun decodeAddress(here: Long, mode: Int): Long {
            val a = when {
                mode == 0 -> addr.varint()
                mode == 1 -> here - addr.varint()
                mode - 2 < S_NEAR -> near[mode - 2] + addr.varint()
                else -> same[(mode - 2 - S_NEAR) * 256 + addr.byte()]
            }
            near[nextSlot] = a
            nextSlot = (nextSlot + 1) % S_NEAR
            same[(a % (S_SAME * 256)).toInt()] = a
            return a
        }

        fun run(i: Inst) {
            if (i.type == NOOP) return
            val size = if (i.size == 0) inst.varint().toInt() else i.size
            if (t + size > targetLen) throw PatchException("The xdelta patch is damaged (window overflow).")
            when (i.type) {
                ADD -> {
                    System.arraycopy(data.buf, data.pos, out, t, size)
                    data.pos += size
                    t += size
                }
                RUN -> {
                    val b = data.buf[data.pos++]
                    java.util.Arrays.fill(out, t, t + size, b)
                    t += size
                }
                else -> {
                    val a = decodeAddress(segLen + t, i.mode)
                    for (k in 0 until size) {
                        val p = a + k
                        out[t++] = if (p < segLen) segment.get(p) else out[(p - segLen).toInt()]
                    }
                }
            }
        }

        try {
            while (inst.pos < inst.buf.size) {
                val (i1, i2) = codeTable[inst.byte()]
                run(i1)
                run(i2)
            }
        } catch (e: IndexOutOfBoundsException) {
            throw PatchException("The xdelta patch is damaged or doesn't fit this ROM.")
        }
        if (t != targetLen) throw PatchException("The xdelta patch is damaged (short window).")
        return out
    }

    private fun wrongBase() = PatchException(
        "This patch doesn't match that base ROM. Check the hack's instructions for the exact game version and region.",
    )

    /** VCDIFF numbers are big-endian base-128. */
    private class Cursor(val buf: ByteArray, var pos: Int) {
        fun byte(): Int {
            if (pos >= buf.size) throw PatchException("The xdelta patch is cut short or damaged.")
            return buf[pos++].toInt() and 0xFF
        }
        fun varint(): Long {
            var v = 0L
            repeat(10) {
                val b = byte()
                v = (v shl 7) or (b and 0x7F).toLong()
                if ((b and 0x80) == 0) return v
            }
            throw PatchException("The xdelta patch is damaged (bad number).")
        }
        fun be32(): Long = (byte().toLong() shl 24) or (byte().toLong() shl 16) or (byte().toLong() shl 8) or byte().toLong()
        fun skip(n: Int) {
            if (pos + n > buf.size) throw PatchException("The xdelta patch is cut short or damaged.")
            pos += n
        }
        fun take(n: Int): ByteArray {
            if (n < 0 || pos + n > buf.size) throw PatchException("The xdelta patch is cut short or damaged.")
            return buf.copyOfRange(pos, pos + n).also { pos += n }
        }
    }

    /**
     * xdelta's LZMA secondary compression: each section type is one continuous
     * .xz stream, flushed at the end of every window. Each window's section is
     * "<decoded size><next piece of the stream>".
     */
    /** Decompresses one window's data, instruction or address section. */
    private interface Secondary {
        fun decode(section: ByteArray): ByteArray
    }

    /** DJW Huffman: each section stands alone. */
    private object DjwSection : Secondary {
        override fun decode(section: ByteArray): ByteArray {
            val c = Cursor(section, 0)
            val size = c.varint().toInt()
            return Djw.decode(section, c.pos, size)
        }
    }

    private class LzmaSection : Secondary {
        private val feed = FeedStream()
        private var xz: InputStream? = null

        override fun decode(section: ByteArray): ByteArray {
            val c = Cursor(section, 0)
            val size = c.varint().toInt()
            feed.add(section, c.pos, section.size - c.pos)
            val stream = xz ?: XZInputStream(feed, -1, false).also { xz = it }
            val out = ByteArray(size)
            var n = 0
            try {
                while (n < size) {
                    val got = stream.read(out, n, size - n)
                    if (got < 0) throw EOFException()
                    n += got
                }
            } catch (e: Exception) {
                throw PatchException("The xdelta patch's compressed data is damaged.")
            }
            return out
        }
    }

    /** An InputStream we keep topping up with each window's compressed bytes. */
    private class FeedStream : InputStream() {
        private val chunks = ArrayDeque<ByteArray>()
        private var head = 0

        fun add(b: ByteArray, off: Int, len: Int) {
            if (len > 0) chunks.addLast(b.copyOfRange(off, off + len))
        }

        override fun read(): Int {
            while (chunks.isNotEmpty()) {
                val c = chunks.first()
                if (head < c.size) return c[head++].toInt() and 0xFF
                chunks.removeFirst()
                head = 0
            }
            return -1
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            var n = 0
            while (n < len && chunks.isNotEmpty()) {
                val c = chunks.first()
                val take = minOf(len - n, c.size - head)
                System.arraycopy(c, head, b, off + n, take)
                head += take
                n += take
                if (head == c.size) {
                    chunks.removeFirst()
                    head = 0
                }
            }
            return if (n == 0) -1 else n
        }

        override fun available(): Int = chunks.sumOf { it.size } - head
    }
}
