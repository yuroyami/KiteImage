package bench

private fun fs(): dynamic = js("process.getBuiltinModule('node:fs')")

actual fun readFile(path: String): ByteArray {
    val buffer = fs().readFileSync(path)
    val view: dynamic = js("(function (b) { return new Int8Array(b.buffer, b.byteOffset, b.length).slice(); })")
    return view(buffer).unsafeCast<ByteArray>()
}

actual fun emit(line: String) = println(line)
