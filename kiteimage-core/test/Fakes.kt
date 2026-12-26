package io.github.yuroyami.kiteimage

import io.github.yuroyami.kitecanvas.pixels.AlphaKind
import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kiteimage.internal.buildLoader
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope

/** A file that starts and ends like a PNG. [seed] makes two files of one size different. */
internal fun png(width: Int, height: Int, seed: Int = 0, filler: Int = 100): ByteArray {
    fun int(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    fun chunk(name: String, data: ByteArray) = int(data.size) + name.encodeToByteArray() + data + int(0)
    return byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) +
        chunk("IHDR", int(width) + int(height) + byteArrayOf(8, 2, 0, 0, 0)) + chunk("IDAT", ByteArray(filler) { seed.toByte() }) + chunk("IEND", ByteArray(0))
}

/** Paints the seed of a [png] as a colour. */
internal open class FakeEngine(override val name: String = "Fake", private val support: Support = Support.Full) : ImageEngine {
    val targets = mutableListOf<PixelSize>()
    var millis = 0L
    override fun support(info: ImageInfo) = support
    override suspend fun decode(source: ByteSource, info: ImageInfo, spec: DecodeSpec): LoadedImage {
        targets += spec.target
        if (millis > 0) delay(millis)
        val seed = source.readAll()[41].toInt() and 0xFF
        return solid(info, spec.target, seed)
    }
}

internal fun solid(info: ImageInfo, size: PixelSize, seed: Int) =
    PixelImage(info, PixelBuffer.ofInts(IntArray(size.width * size.height) { 0xFF000000.toInt() or seed }, size.width, size.height, AlphaKind.Opaque))

internal suspend fun LoadedImage.seed(): Int = (this as RasterImage).toPixels().argbAt(0, 0) and 0xFF

internal class Answer(val status: Int = 200, val headers: HttpHeaders = HttpHeaders.Empty, val body: ByteArray = ByteArray(0), val cutAt: Int = Int.MAX_VALUE, val sendLength: Boolean = true)

internal class FakeTransport : HttpTransport {
    val requests = mutableListOf<HttpRequest>()
    var connectMillis = 0L
    var millisPerRead = 0L
    var chunk = 64
    var cancelled = 0
    private val routes = mutableMapOf<String, suspend (HttpRequest) -> Answer>()

    fun on(url: String, answer: suspend (HttpRequest) -> Answer) { routes[url] = answer }
    fun on(url: String, body: ByteArray, vararg headers: Pair<String, String>) = on(url) { Answer(200, HttpHeaders.of(*headers), body) }
    fun countOf(url: String) = requests.count { it.url == url }

    override suspend fun <T> execute(request: HttpRequest, use: suspend (HttpResponse) -> T): T {
        requests += request
        if (connectMillis > 0) delay(connectMillis)
        val answer = routes[request.url]?.invoke(request) ?: Answer(404)
        var position = 0
        try {
            return use(object : HttpResponse {
                override val status = answer.status
                override val headers = if (answer.sendLength && answer.headers["Content-Length"] == null) answer.headers.with("Content-Length", answer.body.size.toString()) else answer.headers
                override val url = request.url
                override suspend fun read(into: ByteArray, offset: Int, length: Int): Int {
                    if (millisPerRead > 0) delay(millisPerRead)
                    val end = minOf(answer.body.size, answer.cutAt)
                    if (position >= end) return if (answer.cutAt < answer.body.size && answer.sendLength.not()) throw IllegalStateException("reset") else -1
                    val n = minOf(length, chunk, end - position)
                    answer.body.copyInto(into, offset, position, position + n)
                    position += n
                    return n
                }
            })
        } catch (e: kotlinx.coroutines.CancellationException) {
            cancelled++
            throw e
        }
    }
}

internal class Bench(scope: TestScope, val web: FakeTransport = FakeTransport(), val engine: FakeEngine = FakeEngine(), store: String? = null, more: ImageLoaderBuilder.() -> Unit = {}) {
    var clock = 1_800_000_000_000L
    val loader = buildLoader({
        discover = false
        dispatchers { cpu = StandardTestDispatcher(scope.testScheduler); io = cpu }
        network { transport = web }
        decoders { add(engine) }
        memory { maxBytes = 4.MB }
        store { if (store == null) off() else { directory = store; maxBytes = 1.MB } }
        more()
    }, now = { clock })
}

internal const val URL = "https://example.com/a.png"
internal fun at(width: Int, height: Int = width, model: Any? = URL, block: ImageRequestBuilder.() -> Unit = {}) = ImageRequest(model) { size(width, height); block() }
