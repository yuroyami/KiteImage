#!/usr/bin/env python3
"""Second step of the PNG prototype, on a file that png.py has patched: Paeth with the neighbours in locals for 3 and 4 bytes a
pixel, one pass over the row instead of one per channel. Same pixels. Usage: png2.py <path to PngDecoder.kt>"""
import sys
p = sys.argv[1]
s = open(p).read()
a = s.index("                        for (i in 0 until fUnit) d[rowStart + i] = (d[rowStart + i] + d[prevStart + i]).toByte()\n                        for (k in 0 until fUnit) {")
b = s.index("                else -> throw ImageDecodeException(\"PNG: unknown filter type", a)
s = s[:a] + '''                        when (fUnit) {
                            3 -> paeth3(d, rowStart, prevStart, rowBytes)
                            4 -> paeth4(d, rowStart, prevStart, rowBytes)
                            else -> for (k in 0 until fUnit) {
                                var a = 0
                                var c = 0
                                var i = k
                                while (i < rowBytes) {
                                    val b = d[prevStart + i].toInt() and 0xFF
                                    a = (paeth(a, b, c) + d[rowStart + i]) and 0xFF
                                    d[rowStart + i] = a.toByte()
                                    c = b
                                    i += fUnit
                                }
                            }
                        }
                    }
                }
''' + s[b:]
def unrolled(n):
    r = range(n)
    out = [f"    private fun paeth{n}(d: ByteArray, row: Int, prev: Int, count: Int) {{"]
    for k in r: out.append(f"        var a{k} = 0; var c{k} = 0")
    out += ["        var i = row", "        var j = prev", "        val end = row + count", "        while (i < end) {"]
    for k in r:
        o = f" + {k}" if k else ""
        out.append(f"            val b{k} = d[j{o}].toInt() and 0xFF")
        out.append(f"            a{k} = (paeth(a{k}, b{k}, c{k}) + d[i{o}]) and 0xFF; d[i{o}] = a{k}.toByte(); c{k} = b{k}")
    out += [f"            i += {n}", f"            j += {n}", "        }", "    }", ""]
    return "\n".join(out)
mark = "    /** [expand] for 8 bits a sample and no interlace. */"
assert s.count(mark) == 1
s = s.replace(mark, '''    /** The Paeth predictor of the left, upper and upper left sample. */
    private fun paeth(a: Int, b: Int, c: Int): Int {
        var pa = b - c
        var pb = a - c
        var pc = pa + pb
        if (pa < 0) pa = -pa
        if (pb < 0) pb = -pb
        if (pc < 0) pc = -pc
        return if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
    }

''' + unrolled(3) + "\n" + unrolled(4) + "\n" + mark)
open(p, 'w').write(s)
