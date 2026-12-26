@file:OptIn(ExperimentalWasmJsInterop::class, UnsafeWasmMemoryApi::class)

package bench

import kotlin.wasm.unsafe.UnsafeWasmMemoryApi
import kotlin.wasm.unsafe.WebAssembly
import kotlin.wasm.unsafe.wasmMemory
import kotlin.wasm.unsafe.withScopedMemoryAllocator

private fun nodeFile(path: String): JsAny = js("process.getBuiltinModule('node:fs').readFileSync(path)")
private fun lengthOf(data: JsAny): Int = js("data.length")
private fun copyIn(data: JsAny, memory: WebAssembly.Memory, address: Int): Unit =
    js("new Uint8Array(memory.buffer, address, data.length).set(data)")

/** The bytes of a JavaScript typed array, through the linear memory, four bytes at a time. */
fun bytesOf(data: JsAny): ByteArray {
    val n = lengthOf(data)
    val out = ByteArray(n)
    withScopedMemoryAllocator { a ->
        val start = a.allocate(n + 4)
        copyIn(data, wasmMemory, start.address.toInt())
        var i = 0
        while (i + 4 <= n) {
            val v = (start + i).loadInt()
            out[i] = v.toByte(); out[i + 1] = (v shr 8).toByte(); out[i + 2] = (v shr 16).toByte(); out[i + 3] = (v shr 24).toByte()
            i += 4
        }
        while (i < n) { out[i] = (start + i).loadByte(); i++ }
    }
    return out
}

private fun rgbaView(memory: WebAssembly.Memory, address: Int, length: Int): JsAny =
    js("new Uint8ClampedArray(memory.buffer, address, length).slice()")

/** ARGB ints as a JavaScript array of RGBA bytes. */
fun rgbaOf(argb: IntArray): JsAny = withScopedMemoryAllocator { a ->
    val start = a.allocate(argb.size * 4)
    var at = start
    for (p in argb) {
        at.storeInt((p and 0xFF00FF00.toInt()) or ((p ushr 16) and 0xFF) or ((p and 0xFF) shl 16))
        at += 4
    }
    rgbaView(wasmMemory, start.address.toInt(), argb.size * 4)
}

actual fun readFile(path: String): ByteArray = bytesOf(nodeFile(path))

actual fun emit(line: String) = println(line)
