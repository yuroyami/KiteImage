@file:OptIn(ExperimentalWasmJsInterop::class, ExperimentalJsExport::class, DelicateCoroutinesApi::class, kotlin.wasm.unsafe.UnsafeWasmMemoryApi::class, org.jetbrains.skiko.ExperimentalSkikoApi::class)

import kotlin.js.Promise
import kotlin.wasm.unsafe.WebAssembly
import kotlin.wasm.unsafe.wasmMemory
import kotlin.wasm.unsafe.withScopedMemoryAllocator
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorInfo
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.webext.installPixelsFromArrayBuffer
import org.khronos.webgl.ArrayBuffer

private fun now(): Double = js("performance.now()")
private fun copyOut(memory: WebAssembly.Memory, address: Int, length: Int): ArrayBuffer = js("memory.buffer.slice(address, address + length)")
private fun median(l: MutableList<Double>): String { l.sort(); return ((l[l.size / 2] * 100).toInt() / 100.0).toString() }

fun main() {}

private suspend fun ready(): Unit = kotlin.coroutines.suspendCoroutine { c -> org.jetbrains.skiko.wasm.onWasmReady { c.resumeWith(Result.success(Unit)) } }

/** As the JS module, but the ints of a GC array first go through this module's linear memory. */
@JsExport
fun handOff(w: Int, h: Int, runs: Int): Promise<JsAny?> = GlobalScope.promise {
    ready()
    val argb = IntArray(w * h) { (0xFF shl 24) or (it * 2654435 and 0xFFFFFF) }
    val premul = ImageInfo(ColorInfo(ColorType.BGRA_8888, ColorAlphaType.PREMUL, ColorSpace.sRGB), w, h)
    val straight = ImageInfo(ColorInfo(ColorType.BGRA_8888, ColorAlphaType.UNPREMUL, ColorSpace.sRGB), w, h)
    val convert = ArrayList<Double>(); val bytesPath = ArrayList<Double>(); val toLinear = ArrayList<Double>(); val bufferPath = ArrayList<Double>()
    repeat(runs) {
        val a = now()
        val bytes = ByteArray(argb.size * 4)
        var o = 0
        for (p in argb) { bytes[o] = p.toByte(); bytes[o + 1] = (p shr 8).toByte(); bytes[o + 2] = (p shr 16).toByte(); bytes[o + 3] = (p ushr 24).toByte(); o += 4 }
        val b = now()
        Bitmap().run { check(installPixels(premul, bytes, w * 4)); close() }
        val c = now()
        val buffer = withScopedMemoryAllocator { m ->
            val start = m.allocate(argb.size * 4)
            var at = start
            for (p in argb) { at.storeInt(p); at += 4 }
            copyOut(wasmMemory, start.address.toInt(), argb.size * 4)
        }
        val d = now()
        val bitmap = Bitmap()
        check(bitmap.installPixelsFromArrayBuffer(straight, buffer, w * 4))
        val e = now()
        check(bitmap.getColor(5, 7) == argb[7 * w + 5]) { "wrong pixel" }
        bitmap.close()
        convert += b - a; bytesPath += c - b; toLinear += d - c; bufferPath += e - d
    }
    ("handoff\twasmJs\t${w}x$h\ttoBytes=${median(convert)}\tinstallPixels(ByteArray)=${median(bytesPath)}" +
        "\ttoLinearMemory=${median(toLinear)}\tinstallPixelsFromArrayBuffer=${median(bufferPath)}").toJsString()
}
