package com.burningdisk.app.patch

/**
 * xdelta3's "DJW" secondary compression: static multi-table Huffman coding
 * with move-to-front and 1/2 run coding (in the style of bzip2). A direct port
 * of the decoder in xdelta3-djw.h (Apache-2.0, Joshua MacDonald).
 */
internal object Djw {
    private const val ALPHABET = 256
    private const val MAX_CODELEN = 20
    private const val TOTAL_CODES = MAX_CODELEN + 2
    private const val RUN_1 = 1
    private const val EXTRA_12OFFSET = 5 + 2
    private const val EXTRA_CODE_BITS = 4
    private const val GROUP_BITS = 3
    private const val SECTORSZ_MULT = 5
    private const val SECTORSZ_BITS = 5
    private const val MAX_CLCLEN = 15
    private const val CLCLEN_BITS = 4
    private const val MAX_GBCLEN = 7
    private const val GBCLEN_BITS = 3

    private val BASIC = intArrayOf(4, 5, 6, 7, 8)
    private val EXTRA = intArrayOf(9, 10, 3, 11, 2, 12, 13, 1, 14, 15, 16, 17, 18, 19, 20)

    private fun corrupt(): Nothing = throw PatchException("The xdelta patch's compressed data is damaged.")

    /** Bits are read least-significant first within each byte, like xdelta's bit_state. */
    private class Bits(private val buf: ByteArray, private var pos: Int) {
        private var curByte = 0
        private var curMask = 0x100

        fun bit(): Int {
            if (curMask == 0x100) {
                if (pos >= buf.size) corrupt()
                curByte = buf[pos++].toInt() and 0xFF
                curMask = 1
            }
            val v = if ((curByte and curMask) != 0) 1 else 0
            curMask = curMask shl 1
            return v
        }

        /** n bits, first bit read is the most significant. */
        fun bits(n: Int): Int {
            var value = 0
            repeat(n) { value = (value shl 1) or bit() }
            return value
        }
    }

    /** Canonical Huffman decoding tables. */
    private class Table(val inorder: IntArray, val base: LongArray, val limit: LongArray, val minLen: Int, val maxLen: Int)

    private fun buildDecoder(asize: Int, absMax: Int, clen: IntArray, offset: Int): Table {
        val nr = LongArray(TOTAL_CODES + 2)
        for (i in 0 until asize) {
            val c = clen[offset + i]
            if (c > absMax) corrupt()
            nr[c]++
        }
        var minLen = 1
        while (minLen <= absMax && nr[minLen] == 0L) minLen++
        var maxLen = absMax
        while (maxLen != 0 && nr[maxLen] == 0L) maxLen--

        val base = LongArray(TOTAL_CODES + 2)
        val limit = LongArray(TOTAL_CODES + 2)
        val tmpBase = LongArray(TOTAL_CODES + 2)
        val inorder = IntArray(asize)
        if (minLen <= absMax) {
            tmpBase[minLen] = 0
            base[minLen] = 0
            limit[minLen] = nr[minLen] - 1
            for (i in minLen + 1..maxLen) {
                val lastLimit = (limit[i - 1] + 1) shl 1
                tmpBase[i] = tmpBase[i - 1] + nr[i - 1]
                limit[i] = lastLimit + nr[i] - 1
                base[i] = lastLimit - tmpBase[i]
            }
            for (i in 0 until asize) {
                val l = clen[offset + i]
                if (l != 0) inorder[(tmpBase[l]++).toInt()] = i
            }
        }
        return Table(inorder, base, limit, minLen, maxLen)
    }

    private fun decodeSymbol(b: Bits, t: Table, maxSym: Int): Int {
        var code = 0L
        var bits = 0
        while (true) {
            if (bits == t.maxLen) corrupt()
            bits++
            code = (code shl 1) or b.bit().toLong()
            if (bits >= t.minLen && code <= t.limit[bits]) break
        }
        val base = t.base[bits]
        // In xdelta these are unsigned; a "negative" base would have wrapped and failed.
        if (base < 0 || base > code) corrupt()
        val off = code - base
        if (off > maxSym || off >= t.inorder.size) corrupt()
        return t.inorder[off.toInt()]
    }

    private fun updateMtf(mtf: IntArray, i: Int): Int {
        val sym = mtf[i]
        for (k in i downTo 1) mtf[k] = mtf[k - 1]
        mtf[0] = sym
        return sym
    }

    /** Move-to-front values with RUN_0/RUN_1 run-length coding. */
    private fun decode12(b: Bits, t: Table, mtfVals: IntArray, elts: Int, skipOffset: Int, values: IntArray) {
        var n = 0
        var rep = 0L
        var mtf = 0
        var s = 0
        while (n < elts) {
            if (skipOffset != 0 && n >= skipOffset && values[n - skipOffset] == 0) {
                values[n++] = 0
                continue
            }
            if (rep != 0L) {
                values[n++] = mtfVals[0]
                rep--
                continue
            }
            if (mtf != 0) {
                if (mtf >= mtfVals.size) corrupt()
                values[n++] = updateMtf(mtfVals, mtf)
                mtf = 0
                continue
            }
            mtf = decodeSymbol(b, t, TOTAL_CODES)
            if (mtf <= RUN_1) {
                if (s > 40) corrupt()
                rep = (mtf + 1).toLong() shl s
                mtf = 0
                s++
            } else {
                mtf -= 1
                s = 0
            }
        }
        if (rep != 0L) corrupt()
    }

    /** Decodes one DJW-compressed section into exactly [outSize] bytes. */
    fun decode(input: ByteArray, start: Int, outSize: Int): ByteArray {
        if (outSize <= 0) corrupt()
        val b = Bits(input, start)
        val groups = b.bits(GROUP_BITS) + 1
        val sectorSize = if (groups > 1) (b.bits(SECTORSZ_BITS) + 1) * SECTORSZ_MULT else outSize
        val sectors = 1 + (outSize - 1) / sectorSize

        // Code-length code.
        val numCodes = b.bits(EXTRA_CODE_BITS) + EXTRA_12OFFSET
        val clClen = IntArray(TOTAL_CODES)
        for (i in 0 until numCodes) clClen[i] = b.bits(CLCLEN_BITS)
        val clTable = buildDecoder(TOTAL_CODES, MAX_CLCLEN, clClen, 0)
        val clMtf = IntArray(TOTAL_CODES)
        clMtf[0] = 0
        BASIC.forEachIndexed { i, v -> clMtf[1 + i] = v }
        EXTRA.forEachIndexed { i, v -> clMtf[1 + BASIC.size + i] = v }

        // Each group's code lengths, then its decoding table.
        val clen = IntArray(ALPHABET * groups)
        decode12(b, clTable, clMtf, ALPHABET * groups, ALPHABET, clen)
        val tables = Array(groups) { gp -> buildDecoder(ALPHABET, MAX_CODELEN, clen, gp * ALPHABET) }

        // Which group codes each sector.
        val selectors = IntArray(sectors)
        if (groups > 1) {
            val selClen = IntArray(groups + 1)
            val selMtf = IntArray(groups + 2)
            for (gp in 0 until groups + 1) {
                selClen[gp] = b.bits(GBCLEN_BITS)
                selMtf[gp] = gp
            }
            val selTable = buildDecoder(groups + 1, MAX_GBCLEN, selClen, 0)
            decode12(b, selTable, selMtf, sectors, 0, selectors)
        }

        val out = ByteArray(outSize)
        var o = 0
        for (c in 0 until sectors) {
            val gp = selectors[c]
            if (gp >= groups) corrupt()
            val t = tables[gp]
            val n = minOf(sectorSize, outSize - o)
            repeat(n) { out[o++] = decodeSymbol(b, t, ALPHABET).toByte() }
        }
        return out
    }
}
