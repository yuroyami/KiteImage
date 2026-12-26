package bench

import io.github.yuroyami.imagekodec.ColorTarget
import io.github.yuroyami.imagekodec.ImageInfo
import io.github.yuroyami.imagekodec.ImageKodec
import io.github.yuroyami.imagekodec.KiteAnimationTiming
import io.github.yuroyami.imagekodec.KiteBitmap
import io.github.yuroyami.imagekodec.heic.ImageKodecHeic
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.time.TimeSource

/** The same operations as harness/jvm/Bench.java, for linuxX64, js and wasmJs. */
expect fun readFile(path: String): ByteArray

expect fun emit(line: String)

var sink: Any? = null

fun operation(op: String, data: ByteArray, srcW: Int, srcH: Int): () -> Any? {
    ImageKodecHeic.install()
    return when (op) {
        "full" -> ({ ImageKodec.decode(data) })
        "srgb" -> ({ ImageKodec.decode(data, applyOrientation = true, colorTarget = ColorTarget.Srgb()) })
        "probe" -> ({ ImageKodec.probe(data) })
        "animstream" -> ({ ImageKodec.decodeAnimationFrames(data) { sink = it } })
        else -> {
            val w = op.filter { it.isDigit() }.toInt()
            val h = max(1, (srcH.toFloat() * w / srcW).roundToInt())
            ({ ImageKodec.decodeDownscaledTo(data, w, h) })
        }
    }
}

fun describe(o: Any?): String = when (o) {
    is KiteBitmap -> "${o.width}x${o.height}"
    is ImageInfo -> "${o.width}x${o.height}"
    is KiteAnimationTiming -> "${o.width}x${o.height}*${o.frameCount}"
    else -> o.toString()
}

private fun Double.f4(): String {
    val v = (this * 10000).roundToInt()
    return "${v / 10000}.${(v % 10000).toString().padStart(4, '0')}"
}

fun steady(platform: String, name: String, op: String, data: ByteArray, srcW: Int, srcH: Int, warm: Int, measure: Int, minRuns: Int): String {
    val run = operation(op, data, srcW, srcH)
    val w = TimeSource.Monotonic.markNow()
    var warmRuns = 0
    while (w.elapsedNow().inWholeMilliseconds < warm || warmRuns < 3) { sink = run(); warmRuns++ }
    val times = ArrayList<Double>()
    val m = TimeSource.Monotonic.markNow()
    val batch = if (op == "probe") 200 else 1
    while (m.elapsedNow().inWholeMilliseconds < measure || times.size < minRuns) {
        val s = TimeSource.Monotonic.markNow()
        repeat(batch) { sink = run() }
        times.add(s.elapsedNow().inWholeNanoseconds / 1e6 / batch)
    }
    times.sort()
    val n = times.size
    return "steady\t$platform\t$op\t$name\t${describe(sink)}\tn=$n\tmed=${times[n / 2].f4()}\tp10=${times[n / 10].f4()}" +
        "\tp90=${times[minOf(n - 1, n * 9 / 10)].f4()}\tmin=${times[0].f4()}\tmax=${times[n - 1].f4()}"
}

/** The time of every decode from the first one of the process. */
fun curve(platform: String, name: String, op: String, data: ByteArray, srcW: Int, srcH: Int, runs: Int): String {
    val times = ArrayList<Double>()
    var run: (() -> Any?)? = null
    repeat(runs) {
        val s = TimeSource.Monotonic.markNow()
        val r = run ?: operation(op, data, srcW, srcH).also { run = it }
        sink = r()
        times.add(s.elapsedNow().inWholeNanoseconds / 1e6)
    }
    return "curve\t$platform\t$op\t$name\t" + times.joinToString(",") { it.f4() }
}

/** args: steady|curve <op> <file> <width> <height> [warm] [measure] [minRuns] | [runs] */
fun benchMain(platform: String, args: List<String>) {
    if (args.size < 5) { emit("usage: steady|curve <op> <file> <w> <h> [warmMs measureMs minRuns | runs]"); return }
    val (mode, op, path) = args
    val w = args[3].toInt()
    val h = args[4].toInt()
    val data = readFile(path)
    val name = path.substringAfterLast('/')
    if (mode == "curve") emit(curve(platform, name, op, data, w, h, args.getOrNull(5)?.toInt() ?: 10))
    else emit(steady(platform, name, op, data, w, h, args.getOrNull(5)?.toInt() ?: 3000, args.getOrNull(6)?.toInt() ?: 3000, args.getOrNull(7)?.toInt() ?: 5))
}
