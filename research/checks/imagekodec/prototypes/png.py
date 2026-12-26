#!/usr/bin/env python3
"""Applies the PNG prototype: plain loops for 8-bit files that are not interlaced, instead of a boxed lambda call and
local functions per pixel, and filters without a border test per byte. Same pixels. Usage: png.py <path to PngDecoder.kt>"""
import sys
p = sys.argv[1]
s = open(p).read()

def swap(old, new):
    global s
    assert s.count(old) == 1, (s.count(old), old[:80])
    s = s.replace(old, new)

swap('''        val stride = 1 + rowBytes
        val bitDepth = png.bitDepth

        // Reads sample number `s`''', '''        if (png.bitDepth == 8 && png.interlace == 0) return expand8(png, d, base, width, height, rowBytes, argb)
        val stride = 1 + rowBytes
        val bitDepth = png.bitDepth

        // Reads sample number `s`''')
swap('''    /**
     * [expand] at 16 bits a sample into [out]''', '''    /** [expand] for 8 bits a sample and no interlace. */
    private fun expand8(png: Png, d: ByteArray, base: Int, width: Int, height: Int, rowBytes: Int, argb: IntArray) {
        val opaque = 0xFF shl 24
        for (y in 0 until height) {
            var i = base + y * (1 + rowBytes) + 1
            var o = y * width
            val end = o + width
            when (png.colorType) {
                0 -> while (o < end) {
                    val g = d[i++].toInt() and 0xFF
                    argb[o++] = (if (g == png.trnsGray) 0 else opaque) or g * 0x010101
                }
                2 -> if (png.trnsR < 0) {
                    while (o < end) {
                        argb[o++] = opaque or ((d[i].toInt() and 0xFF) shl 16) or ((d[i + 1].toInt() and 0xFF) shl 8) or (d[i + 2].toInt() and 0xFF)
                        i += 3
                    }
                } else {
                    val key = (png.trnsR shl 16) or (png.trnsG shl 8) or png.trnsB
                    val possible = png.trnsR < 256 && png.trnsG < 256 && png.trnsB < 256
                    while (o < end) {
                        val rgb = ((d[i].toInt() and 0xFF) shl 16) or ((d[i + 1].toInt() and 0xFF) shl 8) or (d[i + 2].toInt() and 0xFF)
                        argb[o++] = if (possible && rgb == key) rgb else opaque or rgb
                        i += 3
                    }
                }
                3 -> {
                    val pal = png.palette!!
                    val alpha = png.paletteAlpha
                    while (o < end) {
                        val idx = d[i++].toInt() and 0xFF
                        if (idx >= pal.size) throw ImageDecodeException("PNG: palette index $idx out of ${pal.size} entries")
                        argb[o++] = (pal[idx] and 0x00FFFFFF) or ((if (alpha != null) alpha[idx] else 255) shl 24)
                    }
                }
                4 -> while (o < end) {
                    argb[o++] = (d[i + 1].toInt() shl 24) or (d[i].toInt() and 0xFF) * 0x010101
                    i += 2
                }
                6 -> while (o < end) {
                    argb[o++] = (d[i + 3].toInt() shl 24) or ((d[i].toInt() and 0xFF) shl 16) or ((d[i + 1].toInt() and 0xFF) shl 8) or (d[i + 2].toInt() and 0xFF)
                    i += 4
                }
            }
        }
    }

    /**
     * [expand] at 16 bits a sample into [out]''')
a = s.index("                3 -> { // Average: + floor((left + up) / 2)")
b = s.index("                else -> throw ImageDecodeException(\"PNG: unknown filter type", a)
s = s[:a] + '''                3 -> { // Average: + floor((left + up) / 2)
                    if (y == 0) {
                        for (i in fUnit until rowBytes) d[rowStart + i] = (d[rowStart + i] + ((d[rowStart + i - fUnit].toInt() and 0xFF) ushr 1)).toByte()
                    } else {
                        for (i in 0 until fUnit) d[rowStart + i] = (d[rowStart + i] + ((d[prevStart + i].toInt() and 0xFF) ushr 1)).toByte()
                        for (i in fUnit until rowBytes) {
                            d[rowStart + i] = (d[rowStart + i] + (((d[rowStart + i - fUnit].toInt() and 0xFF) + (d[prevStart + i].toInt() and 0xFF)) ushr 1)).toByte()
                        }
                    }
                }
                4 -> { // Paeth
                    if (y == 0) {
                        for (i in fUnit until rowBytes) d[rowStart + i] = (d[rowStart + i] + d[rowStart + i - fUnit]).toByte()
                    } else {
                        for (i in 0 until fUnit) d[rowStart + i] = (d[rowStart + i] + d[prevStart + i]).toByte()
                        for (k in 0 until fUnit) {
                            var a = d[rowStart + k].toInt() and 0xFF
                            var c = d[prevStart + k].toInt() and 0xFF
                            var i = k + fUnit
                            while (i < rowBytes) {
                                val b = d[prevStart + i].toInt() and 0xFF
                                val bc = b - c
                                val ac = a - c
                                val pa = if (bc < 0) -bc else bc
                                val pb = if (ac < 0) -ac else ac
                                val sum = bc + ac
                                val pc = if (sum < 0) -sum else sum
                                a = ((if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c) + d[rowStart + i]) and 0xFF
                                d[rowStart + i] = a.toByte()
                                c = b
                                i += fUnit
                            }
                        }
                    }
                }
''' + s[b:]
open(p, 'w').write(s)
