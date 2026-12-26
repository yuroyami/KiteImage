#!/usr/bin/env python3
"""Applies the VP8L prototype to a working copy: table-driven prefix codes, a bulk bit reader, tile-wise loops
without per-pixel arrays. The pixels stay the same. Usage: vp8l.py <path to Vp8lDecoder.kt>"""
import sys
p = sys.argv[1]
s = open(p).read()

def swap(old, new, count=1):
    global s
    assert s.count(old) == count, (s.count(old), old[:80])
    s = s.replace(old, new)

# 1. The bit reader: 32 bits at a time, a peek and a skip for the tables.
a = s.index("    private class BitReader(private val data: ByteArray, offset: Int, length: Int) {")
s = s[:a] + '''    private class BitReader(private val data: ByteArray, offset: Int, length: Int) {
        private val end: Int
        init {
            if (offset < 0 || length < 0 || offset > data.size || length > data.size - offset) {
                err("chunk range outside input: offset $offset, length $length")
            }
            end = offset + length
        }
        private var pos = offset
        var buf = 0L
        var bits = 0

        fun remainingBits(): Long = (end - pos).toLong() * 8 + bits

        /** At least 32 bits in [buf], or all that are left. */
        fun fill() {
            if (bits >= 32) return
            if (pos + 4 <= end) {
                val w = (data[pos].toInt() and 0xFF) or ((data[pos + 1].toInt() and 0xFF) shl 8) or
                    ((data[pos + 2].toInt() and 0xFF) shl 16) or (data[pos + 3].toInt() shl 24)
                buf = buf or ((w.toLong() and 0xFFFFFFFFL) shl bits)
                bits += 32
                pos += 4
            } else {
                while (pos < end && bits <= 56) { buf = buf or ((data[pos++].toLong() and 0xFF) shl bits); bits += 8 }
            }
        }

        fun skip(n: Int) {
            if (n > bits) err("bitstream ends early at byte $pos")
            buf = buf ushr n
            bits -= n
        }

        fun read(n: Int): Int {
            if (n == 0) return 0
            fill()
            val v = (buf and ((1L shl n) - 1)).toInt()
            skip(n)
            return v
        }
    }
}
'''

# 2. Prefix codes: a first table of 8 bits, whose longer entries point at a second one.
a = s.index("        fun decode(br: BitReader): Int {\n            if (single >= 0) return single")
b = s.index("        companion object {", a)
s = s[:a] + '''        /** symbol shl 4 or length for codes of up to [TABLE_BITS] bits, else -1. */
        private var table = EMPTY

        private fun buildTable() {
            if (single >= 0) return
            val t = IntArray(1 shl TABLE_BITS)
            t.fill(-1)
            var code = 0
            var at = 0
            for (len in 1..TABLE_BITS) {
                repeat(counts[len]) {
                    val symbol = symbols[at++]
                    var reversed = 0
                    for (k in 0 until len) if ((code shr k) and 1 != 0) reversed = reversed or (1 shl (len - 1 - k))
                    var i = reversed
                    while (i < t.size) { t[i] = (symbol shl 4) or len; i += 1 shl len }
                    code++
                }
                code = code shl 1
            }
            table = t
        }

        /** The next symbol. The caller has filled [br] with the code's bits, or with all that the data still has. */
        fun decode(br: BitReader): Int {
            if (single >= 0) return single
            br.fill()
            val e = table[br.buf.toInt() and ((1 shl TABLE_BITS) - 1)]
            if (e >= 0) {
                br.skip(e and 15)
                return e shr 4
            }
            var code = 0
            var first = 0
            var index = 0
            val peek = br.buf.toInt()
            for (len in 1..MAX_ALLOWED_CODE_LENGTH) {
                code = code or ((peek ushr (len - 1)) and 1)
                val count = counts[len]
                if (code - first < count) { br.skip(len); return symbols[index + code - first] }
                index += count
                first = (first + count) shl 1
                code = code shl 1
            }
            err("invalid prefix code")
        }

''' + s[b:]
swap("    private const val MAX_ALLOWED_CODE_LENGTH = 15\n", "    private const val MAX_ALLOWED_CODE_LENGTH = 15\n    private const val TABLE_BITS = 8\n    private val EMPTY = IntArray(0)\n")
swap("                if (lengths[s] != 0) symbols[offsets[lengths[s]]++] = s\n            }\n", "                if (lengths[s] != 0) symbols[offsets[lengths[s]]++] = s\n            }\n            buildTable()\n")

# 3. The pixel loop: look the group up at tile borders only, and copy runs without a branch on the cache.
swap('''        var group = groupAt(0, 0)
        while (at < out.size) {
            // A back reference can land anywhere, so the tile lookup is redone per
            // pixel rather than only on tile boundaries.
            if (metaImage != null) group = groupAt(x, y)
''', '''        var group = groupAt(0, 0)
        val tileMask = if (metaImage != null) (1 shl metaBits) - 1 else -1
        while (at < out.size) {
            if (x and tileMask == 0 && metaImage != null) group = groupAt(x, y)
''')
swap('''                    x = at % width
                    y = at / width
''', '''                    x += length
                    while (x >= width) { x -= width; y++ }
                    if (metaImage != null && at < out.size) group = groupAt(x, y)
''')
swap('''                    repeat(length) {
                        val p = out[src++]
                        out[at++] = p
                        if (cache != null) cache[cacheHash(p, cacheBits)] = p
                    }
''', '''                    if (cache == null) {
                        if (distance >= length) { out.copyInto(out, at, src, src + length); at += length }
                        else repeat(length) { out[at++] = out[src++] }
                    } else {
                        repeat(length) {
                            val p = out[src++]
                            out[at++] = p
                            cache[cacheHash(p, cacheBits)] = p
                        }
                    }
''')

# 4. Pixel arithmetic on two channels at a time.
a = s.index("    private fun addPixels(a: Int, b: Int): Int {")
b = s.index("    private fun addGreenToBlueAndRed(", a)
s = s[:a] + '''    private fun addPixels(a: Int, b: Int): Int =
        (((a and 0xFF00FF00.toInt()) + (b and 0xFF00FF00.toInt())) and 0xFF00FF00.toInt()) or
            (((a and 0x00FF00FF) + (b and 0x00FF00FF)) and 0x00FF00FF)

''' + s[b:]
a = s.index("    private fun inversePredictor(")
b = s.index("    private fun average2(", a)
s = s[:a] + '''    private fun inversePredictor(pixels: IntArray, width: Int, height: Int, t: Transform) {
        val bits = t.bits
        val tilesPerRow = t.width
        pixels[0] = addPixels(pixels[0], ARGB_BLACK)
        for (x in 1 until width) pixels[x] = addPixels(pixels[x], pixels[x - 1])
        for (y in 1 until height) {
            val row = y * width
            pixels[row] = addPixels(pixels[row], pixels[row - width])
            var x = 1
            var tile = (y shr bits) * tilesPerRow
            while (x < width) {
                val end = minOf(width, ((x shr bits) + 1) shl bits)
                predictRun((t.data[tile + (x shr bits)] ushr 8) and 0x0F, pixels, row + x, row + end, width)
                x = end
            }
        }
    }

    /** Undoes predictor [mode] for the pixels from [from] to [to] of one row, none of them in the first row or column. */
    private fun predictRun(mode: Int, p: IntArray, from: Int, to: Int, width: Int) {
        var left = p[from - 1]
        when (mode) {
            1 -> for (i in from until to) { left = addPixels(p[i], left); p[i] = left }
            2 -> for (i in from until to) p[i] = addPixels(p[i], p[i - width])
            3 -> for (i in from until to) p[i] = addPixels(p[i], p[i - width + 1])
            4 -> for (i in from until to) p[i] = addPixels(p[i], p[i - width - 1])
            5 -> for (i in from until to) { left = addPixels(p[i], average2(average2(left, p[i - width + 1]), p[i - width])); p[i] = left }
            6 -> for (i in from until to) { left = addPixels(p[i], average2(left, p[i - width - 1])); p[i] = left }
            7 -> for (i in from until to) { left = addPixels(p[i], average2(left, p[i - width])); p[i] = left }
            8 -> for (i in from until to) p[i] = addPixels(p[i], average2(p[i - width - 1], p[i - width]))
            9 -> for (i in from until to) p[i] = addPixels(p[i], average2(p[i - width], p[i - width + 1]))
            10 -> for (i in from until to) {
                left = addPixels(p[i], average2(average2(left, p[i - width - 1]), average2(p[i - width], p[i - width + 1])))
                p[i] = left
            }
            11 -> for (i in from until to) { left = addPixels(p[i], select(p[i - width], left, p[i - width - 1])); p[i] = left }
            12 -> for (i in from until to) { left = addPixels(p[i], clampedAddSubtractFull(left, p[i - width], p[i - width - 1])); p[i] = left }
            13 -> for (i in from until to) { left = addPixels(p[i], clampedAddSubtractHalf(left, p[i - width], p[i - width - 1])); p[i] = left }
            else -> for (i in from until to) p[i] = addPixels(p[i], ARGB_BLACK)
        }
    }

''' + s[b:]
a = s.index("    /** Predictor 11: pick whichever of left/top the gradient favours. */")
b = s.index("    private fun inverseCrossColor(", a)
s = s[:a] + '''    private fun sub3(a: Int, b: Int, c: Int): Int = kotlin.math.abs(b - c) - kotlin.math.abs(a - c)

    /** Predictor 11: pick whichever of left/top the gradient favours. */
    private fun select(top: Int, left: Int, topLeft: Int): Int {
        val d = sub3(top ushr 24, left ushr 24, topLeft ushr 24) +
            sub3((top ushr 16) and 0xFF, (left ushr 16) and 0xFF, (topLeft ushr 16) and 0xFF) +
            sub3((top ushr 8) and 0xFF, (left ushr 8) and 0xFF, (topLeft ushr 8) and 0xFF) +
            sub3(top and 0xFF, left and 0xFF, topLeft and 0xFF)
        return if (d <= 0) top else left
    }

    private fun clamp255(v: Int): Int = if (v and 255.inv() == 0) v else (v.inv() ushr 24) and 0xFF

    private fun full(a: Int, b: Int, c: Int): Int = clamp255(a + b - c)
    private fun half(a: Int, b: Int): Int = clamp255(a + (a - b) / 2)

    private fun clampedAddSubtractFull(a: Int, b: Int, c: Int): Int =
        (full(a ushr 24, b ushr 24, c ushr 24) shl 24) or
            (full((a ushr 16) and 0xFF, (b ushr 16) and 0xFF, (c ushr 16) and 0xFF) shl 16) or
            (full((a ushr 8) and 0xFF, (b ushr 8) and 0xFF, (c ushr 8) and 0xFF) shl 8) or
            full(a and 0xFF, b and 0xFF, c and 0xFF)

    private fun clampedAddSubtractHalf(a: Int, b: Int, c: Int): Int {
        val v = average2(a, b)
        return (half(v ushr 24, c ushr 24) shl 24) or (half((v ushr 16) and 0xFF, (c ushr 16) and 0xFF) shl 16) or
            (half((v ushr 8) and 0xFF, (c ushr 8) and 0xFF) shl 8) or half(v and 0xFF, c and 0xFF)
    }

''' + s[b:]
a = s.index("        val bits = t.bits\n        val tilesPerRow = t.width\n        for (y in 0 until height) {\n            for (x in 0 until width) {\n                val i = y * width + x\n                val m = t.data")
b = s.index("    private fun colorTransformDelta(", a)
s = s[:a] + '''        val bits = t.bits
        val tilesPerRow = t.width
        for (y in 0 until height) {
            var i = y * width
            for (tile in 0 until tilesPerRow) {
                val m = t.data[(y shr bits) * tilesPerRow + tile]
                val greenToRed = m.toByte().toInt()
                val greenToBlue = (m ushr 8).toByte().toInt()
                val redToBlue = (m ushr 16).toByte().toInt()
                val end = minOf(y * width + width, y * width + ((tile + 1) shl bits))
                while (i < end) {
                    val p = pixels[i]
                    val green = (p shr 8).toByte().toInt()
                    val red = ((p ushr 16) + ((greenToRed * green) shr 5)) and 0xFF
                    val blue = (p + ((greenToBlue * green) shr 5) + ((redToBlue * red.toByte()) shr 5)) and 0xFF
                    pixels[i++] = (p and 0xFF00FF00.toInt()) or (red shl 16) or blue
                }
            }
        }
    }

''' + s[b:]
open(p, 'w').write(s)
