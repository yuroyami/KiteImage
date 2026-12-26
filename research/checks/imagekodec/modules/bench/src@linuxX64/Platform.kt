@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package bench

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.posix.SEEK_END
import platform.posix.SEEK_SET
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell

actual fun readFile(path: String): ByteArray {
    val f = fopen(path, "rb") ?: error("cannot open $path")
    fseek(f, 0, SEEK_END)
    val n = ftell(f).toInt()
    fseek(f, 0, SEEK_SET)
    val out = ByteArray(n)
    out.usePinned { fread(it.addressOf(0), 1.convert(), n.convert(), f) }
    fclose(f)
    return out
}

actual fun emit(line: String) = println(line)
