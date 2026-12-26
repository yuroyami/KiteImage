@file:OptIn(ExperimentalWasmJsInterop::class, ExperimentalJsExport::class)

import bench.benchMain
import bench.bytesOf
import bench.curve
import bench.operation
import bench.rgbaOf
import bench.steady
import io.github.yuroyami.imagekodec.KiteBitmap

private fun argCount(): Int = js("typeof process !== 'undefined' && process.versions && process.versions.node ? process.argv.length - 2 : -1")
private fun arg(i: Int): String = js("process.argv[i + 2]")
private fun now(): Double = js("performance.now()")
private fun result(width: Int, height: Int, rgba: JsAny, inMs: Double, decodeMs: Double, outMs: Double): JsAny =
    js("({ width, height, rgba, inMs, decodeMs, outMs })")

fun main() {
    val n = argCount()
    if (n >= 0) benchMain("wasmJs", List(n) { arg(it) })
}

@JsExport
fun webSteady(platform: String, name: String, op: String, data: JsAny, w: Int, h: Int, warm: Int, measure: Int, minRuns: Int): String =
    steady(platform, name, op, bytesOf(data), w, h, warm, measure, minRuns)

@JsExport
fun webCurve(platform: String, name: String, op: String, data: JsAny, w: Int, h: Int, runs: Int): String =
    curve(platform, name, op, bytesOf(data), w, h, runs)

@JsExport
fun webDecode(op: String, data: JsAny, w: Int, h: Int): JsAny {
    val a = now()
    val bytes = bytesOf(data)
    val b = now()
    val bitmap = operation(op, bytes, w, h)() as KiteBitmap
    val c = now()
    val rgba = rgbaOf(bitmap.argb)
    val d = now()
    return result(bitmap.width, bitmap.height, rgba, b - a, c - b, d - c)
}
