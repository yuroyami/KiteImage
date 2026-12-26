@file:OptIn(ExperimentalJsExport::class)

import bench.benchMain
import bench.curve
import bench.operation
import bench.steady
import io.github.yuroyami.imagekodec.KiteBitmap

/** In Node: the command line of benchMain. In a browser main does nothing and the page calls the exports. */
fun main() {
    val argv: dynamic = js("typeof process !== 'undefined' && process.versions && process.versions.node ? process.argv.slice(2) : null")
    if (argv != null) benchMain("js", (argv.unsafeCast<Array<String>>()).toList())
}

@JsExport
fun webSteady(platform: String, name: String, op: String, data: dynamic, w: Int, h: Int, warm: Int, measure: Int, minRuns: Int): String =
    steady(platform, name, op, data.unsafeCast<ByteArray>(), w, h, warm, measure, minRuns)

@JsExport
fun webCurve(platform: String, name: String, op: String, data: dynamic, w: Int, h: Int, runs: Int): String =
    curve(platform, name, op, data.unsafeCast<ByteArray>(), w, h, runs)

/** Decodes and hands the pixels over as RGBA bytes: { width, height, rgba, inMs, decodeMs, outMs }. */
@JsExport
fun webDecode(op: String, data: dynamic, w: Int, h: Int): dynamic {
    val now: () -> Double = js("(function () { return performance.now(); })")
    val a = now()
    val run = operation(op, data.unsafeCast<ByteArray>(), w, h)
    val b = now()
    val bitmap = run() as KiteBitmap
    val c = now()
    val n = bitmap.argb.size
    val out = ByteArray(n * 4)
    val argb = bitmap.argb
    var o = 0
    for (i in 0 until n) {
        val p = argb[i]
        out[o] = (p shr 16).toByte(); out[o + 1] = (p shr 8).toByte(); out[o + 2] = p.toByte(); out[o + 3] = (p ushr 24).toByte()
        o += 4
    }
    val d = now()
    val result: dynamic = js("({})")
    result.width = bitmap.width; result.height = bitmap.height
    val view: dynamic = js("(function (b) { return new Uint8ClampedArray(b.buffer, b.byteOffset, b.length); })")
    result.rgba = view(out)
    result.inMs = b - a; result.decodeMs = c - b; result.outMs = d - c
    return result
}
