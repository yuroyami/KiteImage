@file:OptIn(ExperimentalJsExport::class, DelicateCoroutinesApi::class, org.jetbrains.skiko.ExperimentalSkikoApi::class)

import kotlin.js.Promise
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorInfo
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.webext.installPixelsFromArrayBuffer

private fun now(): Double = js("performance.now()").unsafeCast<Double>()
private fun median(l: MutableList<Double>): String { l.sort(); return ((l[l.size / 2] * 100).toInt() / 100.0).toString() }

fun main() {}

private suspend fun ready(): Unit = kotlin.coroutines.suspendCoroutine { c -> org.jetbrains.skiko.wasm.onWasmReady { c.resumeWith(Result.success(Unit)) } }

/** Straight ARGB ints to a Skia bitmap in two ways: a premultiplied ByteArray through installPixels, and the ints' own buffer. */
@JsExport
fun handOff(w: Int, h: Int, runs: Int): Promise<String> = GlobalScope.promise {
    ready()
    val argb = IntArray(w * h) { (0xFF shl 24) or (it * 2654435 and 0xFFFFFF) }
    val premul = ImageInfo(ColorInfo(ColorType.BGRA_8888, ColorAlphaType.PREMUL, ColorSpace.sRGB), w, h)
    val straight = ImageInfo(ColorInfo(ColorType.BGRA_8888, ColorAlphaType.UNPREMUL, ColorSpace.sRGB), w, h)
    val convert = ArrayList<Double>(); val bytesPath = ArrayList<Double>(); val bufferPath = ArrayList<Double>()
    repeat(runs) {
        val a = now()
        val bytes = ByteArray(argb.size * 4)
        var o = 0
        for (p in argb) { bytes[o] = p.toByte(); bytes[o + 1] = (p shr 8).toByte(); bytes[o + 2] = (p shr 16).toByte(); bytes[o + 3] = (p ushr 24).toByte(); o += 4 }
        val b = now()
        Bitmap().run { check(installPixels(premul, bytes, w * 4)); close() }
        val c = now()
        val bitmap = Bitmap()
        check(bitmap.installPixelsFromArrayBuffer(straight, argb.asDynamic().buffer, w * 4))
        val d = now()
        check(bitmap.getColor(5, 7) == argb[7 * w + 5]) { "wrong pixel" }
        bitmap.close()
        convert += b - a; bytesPath += c - b; bufferPath += d - c
    }
    "handoff\tjs\t${w}x$h\ttoBytes=${median(convert)}\tinstallPixels(ByteArray)=${median(bytesPath)}\tinstallPixelsFromArrayBuffer=${median(bufferPath)}"
}

/** Image.makeFromEncoded and a draw at [w] by [h], as a Skiko loader on the page's thread does. */
@JsExport
fun skiaDecode(data: dynamic, w: Int, h: Int, runs: Int): Promise<String> = GlobalScope.promise {
    ready()
    val bytes = data.unsafeCast<ByteArray>()
    val t = ArrayList<Double>()
    repeat(runs) {
        val a = now()
        val image = Image.makeFromEncoded(bytes)
        val out = Bitmap(); out.allocN32Pixels(w, h)
        Canvas(out).drawImageRect(image, 0f, 0f, image.width.toFloat(), image.height.toFloat(), 0f, 0f, w.toFloat(), h.toFloat(), SamplingMode.DEFAULT, null, false)
        t += now() - a
        out.close(); image.close()
    }
    median(t)
}
