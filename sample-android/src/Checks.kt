package io.github.yuroyami.kiteimage.sample

import android.graphics.Bitmap
import android.util.Log
import io.github.yuroyami.kiteimage.AnimatedImage
import io.github.yuroyami.kiteimage.BitmapImage
import io.github.yuroyami.kiteimage.ImageError
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.ImageRequest
import io.github.yuroyami.kiteimage.ImageResult
import io.github.yuroyami.kiteimage.RasterImage
import io.github.yuroyami.kiteimage.Trace
import io.github.yuroyami.kiteimage.codecs.ImageKodecEngine
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val assetNames = listOf(
    "o6.jpg", "o6.webp", "upright.png", "p3.png", "cmyk.jpg", "anim.gif", "anim.webp", "anim.png", "still.avif", "photo.heic", "fmt.tiff", "fmt.jp2", "fmt.bmp", "large.jpg",
)

/** Tests that need a real device. Each line also goes to the log with the tag `KiteCheck`. */
suspend fun runChecks(show: (String) -> Unit) {
    var failures = 0
    suspend fun check(name: String, work: suspend () -> String) {
        val line = try { "ok    $name: ${withContext(Dispatchers.Default) { work() }}" } catch (e: Throwable) { failures++; "FAIL  $name: $e" }
        Log.i("KiteCheck", line)
        show(line)
    }
    fun asset(name: String) = "file:///android_asset/$name"
    fun fresh() = ImageLoader { store { off() } }
    fun ImageResult.orThrow() = also { it.error?.let { e -> throw e } }

    for (name in assetNames) check(name) {
        val result = fresh().execute(ImageRequest(asset(name)) { size(300, 300) }).orThrow()
        val image = result.image!!
        val frames = (image as? AnimatedImage)?.frameCount ?: 1
        if (name.startsWith("anim")) require(frames == 5) { "$frames frames" }
        "${result.trace.decoder}, ${image.width}x${image.height}, $frames frames, %.1f ms".format(result.trace.totalMillis)
    }
    for (name in listOf("o6.jpg", "o6.webp")) check("$name is upright") {
        suspend fun pixels(file: String) = (fresh().execute(ImageRequest(asset(file))).orThrow().image as RasterImage).toPixels()
        val expected = pixels("upright.png")
        val actual = pixels(name)
        require(actual.width == expected.width && actual.height == expected.height) { "${actual.width}x${actual.height}" }
        var sum = 0L
        for (y in 0 until actual.height) for (x in 0 until actual.width) sum += abs((expected.argbAt(x, y) and 0xFF) - (actual.argbAt(x, y) and 0xFF))
        val difference = sum.toDouble() / (actual.width * actual.height)
        require(difference < 12) { "mean difference $difference" }
        "mean difference %.2f".format(difference)
    }
    check("a drawable") { fresh().execute(ImageRequest(R.drawable.photo)).orThrow().image!!.let { "${it.width}x${it.height}" } }
    check("a bitmap") { fresh().execute(ImageRequest(Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888))).orThrow().image!!.let { require(it is BitmapImage && it.width == 20); "20x10" } }
    check("network, disk and memory") {
        val url = "https://picsum.photos/id/11/600/400"
        val origins = mutableListOf<Trace.Origin>()
        val loader = ImageLoader.default
        loader.memory.clear(); loader.store?.clear()
        repeat(3) { round ->
            if (round == 2) loader.memory.clear()
            origins += loader.execute(ImageRequest(url) { size(300, 200) }).orThrow().trace.origin
        }
        require(origins == listOf(Trace.Origin.Network, Trace.Origin.Memory, Trace.Origin.Disk)) { "$origins" }
        "$origins"
    }
    check("a missing page") { "status ${(fresh().execute(ImageRequest("https://picsum.photos/id/99999/400")).error as ImageError.Http).status}" }
    check("a missing server") { "${fresh().execute(ImageRequest("https://nowhere.invalid/a.png")).error as ImageError.Connection}".take(90) }
    for ((name, engine) in listOf("Android" to null, "ImageKodec" to ImageKodecEngine)) check("12 megapixels to 300 with $name") {
        val times = List(7) { fresh().execute(ImageRequest(asset("large.jpg")) { size(300, 300); engine?.let { e -> engine(e) } }).orThrow().trace.totalMillis }.sorted()
        "median %.1f ms, from %.1f to %.1f".format(times[3], times.first(), times.last())
    }
    val end = "finished with $failures failures"
    Log.i("KiteCheck", end)
    show(end)
}
