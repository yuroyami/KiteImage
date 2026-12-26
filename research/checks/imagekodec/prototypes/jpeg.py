#!/usr/bin/env python3
"""Applies the JPEG prototype for baseline Huffman files: the bit buffer in locals with a refill of two bytes, a shortcut
for blocks with a DC only, one range test per pixel instead of six. Same pixels. Usage: jpeg.py <path to JpegDecoder.kt>"""
import sys
p = sys.argv[1]
s = open(p).read()

def swap(old, new, count=1):
    global s
    assert s.count(old) == count, (s.count(old), old[:80])
    s = s.replace(old, new)

a = s.index("    private fun decodeBlock(j: State, data: ShortArray, hdc: Huffman")
b = s.index("    private fun decodeBlockProgDc(", a)
b = s.rindex("\n\n", a, b) + 2
s = s[:a] + '''    private fun decodeBlock(j: State, data: ShortArray, hdc: Huffman, hac: Huffman, fac: ShortArray, b: Int, dequant: IntArray): Boolean {
        val t = huffDecode(j, hdc)
        if (t > 15) err("bad DC huffman table")

        data.fill(0)

        val dc = nextDc(j, j.comp[b], if (t != 0) extendReceive(j, t) else 0)
        data[0] = toCoefficient(toCoefficient(dc) * dequant[0]).toShort()

        val input = j.input
        val limit = input.size - 1
        val fast = hac.fast
        val size = hac.size
        val values = hac.values
        val zigzag = DEZIGZAG
        val ff = 0xFF.toByte()
        var buf = j.codeBuffer
        var bits = j.codeBits
        var k = 1
        var dcOnly = false
        do {
            if (bits < 16) {
                val p = j.pos
                if (p < limit && input[p] != ff && input[p + 1] != ff && !j.nomore) {
                    buf = buf or ((((input[p].toInt() and 0xFF) shl 8) or (input[p + 1].toInt() and 0xFF)) shl (16 - bits))
                    bits += 16
                    j.pos = p + 2
                } else {
                    j.codeBuffer = buf; j.codeBits = bits
                    fill(j, 16)
                    buf = j.codeBuffer; bits = j.codeBits
                }
            }
            val c = buf ushr (32 - FAST_BITS)
            val r = fac[c].toInt()   // sign-extends
            if (r != 0) {   // fast-AC path
                k += (r shr 4) and 15
                val s = r and 15
                buf = buf shl s
                bits -= s
                val zig = zigzag[k++]
                data[zig] = ((r shr 8) * dequant[zig]).toShort()
            } else {
                val k0 = fast[c].toInt() and 0xFF
                val rs: Int
                if (k0 < 255) {
                    val s = size[k0].toInt()
                    buf = buf shl s
                    bits -= s
                    rs = values[k0].toInt() and 0xFF
                } else {
                    j.codeBuffer = buf; j.codeBits = bits
                    rs = huffDecode(j, hac)
                    buf = j.codeBuffer; bits = j.codeBits
                }
                val s = rs and 15
                if (s == 0) {
                    if (rs != 0xF0) { dcOnly = k == 1; break }   // end of block
                    k += 16
                } else {
                    k += rs shr 4
                    val zig = zigzag[k++]
                    if (bits < s) {
                        j.codeBuffer = buf; j.codeBits = bits
                        fill(j, s)
                        buf = j.codeBuffer; bits = j.codeBits
                    }
                    val v = buf ushr (32 - s)
                    buf = buf shl s
                    bits -= s
                    data[zig] = ((if (v < (1 shl (s - 1))) v - (1 shl s) + 1 else v) * dequant[zig]).toShort()
                }
            }
        } while (k < 64)
        j.codeBuffer = buf
        j.codeBits = bits
        return dcOnly
    }

''' + s[b:]
swap('''                        decodeBlock(j, data, j.huffDc[comp.hd], j.huffAc[comp.ha], j.fastAc[comp.ha], n, comp.quantization!!)
                        idctInto(j, comp, i, jj, data, tmp)''', '''                        val dcOnly = decodeBlock(j, data, j.huffDc[comp.hd], j.huffAc[comp.ha], j.fastAc[comp.ha], n, comp.quantization!!)
                        if (!dcOnly || !flatInto(j, comp, i, jj, data[0].toInt())) idctInto(j, comp, i, jj, data, tmp)''')
swap('''                                    decodeBlock(j, data, j.huffDc[comp.hd], j.huffAc[comp.ha], j.fastAc[comp.ha], n, comp.quantization!!)
                                    idctInto(j, comp, i * comp.h + x, jj * comp.v + y, data, tmp)''', '''                                    val dcOnly = decodeBlock(j, data, j.huffDc[comp.hd], j.huffAc[comp.ha], j.fastAc[comp.ha], n, comp.quantization!!)
                                    if (!dcOnly || !flatInto(j, comp, i * comp.h + x, jj * comp.v + y, data[0].toInt())) idctInto(j, comp, i * comp.h + x, jj * comp.v + y, data, tmp)''')
swap('''    /** The IDCT of block ([bx], [by]) of [comp] into its plane: the full one, or the reduced one of a scaled decode. */''', '''    /** The full-size IDCT of a block with nothing but [dc]: one value 64 times. False when another transform is due. */
    private fun flatInto(j: State, comp: Component, bx: Int, by: Int, dc: Int): Boolean {
        if (comp.scaleH != 0 || comp.scaleV != 0 || j.precision > 8 || j.differential) return false
        val v = clamp((dc * 4 * 4096 + 65536 + (128 shl 17)) shr 17).toByte()
        val out = comp.data
        var at = comp.ws * by * 8 + bx * 8
        for (y in 0 until 8) {
            out[at] = v; out[at + 1] = v; out[at + 2] = v; out[at + 3] = v
            out[at + 4] = v; out[at + 5] = v; out[at + 6] = v; out[at + 7] = v
            at += comp.ws
        }
        return true
    }

    /** The IDCT of block ([bx], [by]) of [comp] into its plane: the full one, or the reduced one of a scaled decode. */''')
swap('''            r = clamp(r); g = clamp(g); b = clamp(b)
            out[outOfs + i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
''', '''            if ((r or g or b) and 0xFF.inv() != 0) { r = clamp(r); g = clamp(g); b = clamp(b) }
            out[outOfs + i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
''')
open(p, 'w').write(s)
