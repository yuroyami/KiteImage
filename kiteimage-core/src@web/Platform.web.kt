@file:OptIn(ExperimentalWasmJsInterop::class)

package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kitecanvas.pixels.AlphaKind
import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kiteimage.ByteSource
import io.github.yuroyami.kiteimage.DecodeSpec
import io.github.yuroyami.kiteimage.HttpHeaders
import io.github.yuroyami.kiteimage.HttpRequest
import io.github.yuroyami.kiteimage.HttpResponse
import io.github.yuroyami.kiteimage.HttpTransport
import io.github.yuroyami.kiteimage.ImageEngine
import io.github.yuroyami.kiteimage.ImageFormat
import io.github.yuroyami.kiteimage.ImageInfo
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.PixelImage
import io.github.yuroyami.kiteimage.RasterImage
import io.github.yuroyami.kiteimage.Support
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlin.js.js
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine

/** The web gives no answer about the life of an object soon enough, so nothing is kept weakly. */
internal actual class WeakRef<T : Any> actual constructor(value: T) {
    actual fun get(): T? = null
}

internal actual val ioContext: CoroutineContext = Dispatchers.Default
internal actual val isWeb: Boolean = true
internal actual fun platformTransport(): HttpTransport? = FetchTransport
internal actual fun platformEngines(): List<ImageEngine> = if (hasBitmapDecoder()) listOf(BrowserEngine) else emptyList()
internal actual fun platformModel(model: Any): Any? = null
internal actual suspend fun openPlatformAddress(address: String): ByteArray? = null
internal actual fun cacheDirectory(appName: String?): String? = null
internal actual fun freeBytes(path: String): Long? = null
internal actual fun fileStamp(path: String): String? = null
internal actual suspend fun addressesOf(host: String): List<String> = emptyList()
internal actual fun defaultMemoryBytes(windows: Float): Long = (4 * windowPixels() * windows).toLong().coerceIn(32L shl 20, 512L shl 20)
internal actual fun findModules() = Unit

/** A hidden tab keeps its pictures, because there would be no weak way back to the visible ones. */
internal actual fun watchApp(signals: AppSignals): AutoCloseable = AutoCloseable { }
internal actual suspend fun platformFinish(image: RasterImage): RasterImage = image

private fun windowPixels(): Double = js("(typeof innerWidth === 'number' && innerWidth > 0 ? innerWidth * innerHeight * (devicePixelRatio || 1) * (devicePixelRatio || 1) : 1920 * 1080)")
private fun hasBitmapDecoder(): Boolean = js("typeof createImageBitmap === 'function' && typeof OffscreenCanvas === 'function'")

// ---- Bytes. Four at a time, because each call between the two worlds costs something.

private fun newBytes(length: Int): JsAny = js("new Uint8Array(length + 3 & ~3)")
private fun words(bytes: JsAny): JsAny = js("new Int32Array(bytes.buffer, bytes.byteOffset, bytes.byteLength >> 2)")
private fun setWord(words: JsAny, index: Int, value: Int) { js("words[index] = value") }
private fun getWord(words: JsAny, index: Int): Int = js("words[index]")
private fun cut(bytes: JsAny, length: Int): JsAny = js("bytes.subarray(0, length)")
private fun lengthOf(bytes: JsAny): Int = js("bytes.length")

/** A copy that starts at a multiple of four, as [words] needs it. */
private fun aligned(bytes: JsAny): JsAny = js("(function () { var copy = new Uint8Array(bytes.length + 3 & ~3); copy.set(bytes); return copy; })()")

private fun ByteArray.toJs(): JsAny {
    val bytes = newBytes(size)
    val words = words(bytes)
    for (i in 0 until (size + 3) / 4) {
        fun byte(n: Int) = if (4 * i + n < size) this[4 * i + n].toInt() and 0xFF else 0
        setWord(words, i, byte(0) or (byte(1) shl 8) or (byte(2) shl 16) or (byte(3) shl 24))
    }
    return cut(bytes, size)
}

private fun JsAny.toByteArray(): ByteArray {
    val out = ByteArray(lengthOf(this))
    val words = words(aligned(this))
    for (i in out.indices step 4) {
        val word = getWord(words, i / 4)
        for (n in 0 until minOf(4, out.size - i)) out[i + n] = (word shr (8 * n)).toByte()
    }
    return out
}

// ---- Network

private fun newRequest(method: String, body: JsAny?): JsAny = js("({ method: method, body: body, headers: new Headers(), redirect: 'follow' })")
private fun addHeader(request: JsAny, name: String, value: String) { js("request.headers.append(name, value)") }
private fun newController(): JsAny = js("new AbortController()")
private fun abort(controller: JsAny) { js("controller.abort()") }

private fun startFetch(url: String, request: JsAny, controller: JsAny, done: (JsAny) -> Unit, failed: (String) -> Unit) {
    js("{ request.signal = controller.signal; fetch(url, request).then(function (r) { done(r); }, function (e) { failed(String(e && e.message || e)); }); }")
}

private fun statusOf(response: JsAny): Int = js("response.status")
private fun urlOf(response: JsAny): String = js("response.url")
private fun forEachHeader(response: JsAny, each: (String, String) -> Unit) { js("response.headers.forEach(function (value, name) { each(name, value); })") }
private fun readerOf(response: JsAny): JsAny? = js("response.body ? response.body.getReader() : null")

private fun startRead(reader: JsAny, done: (JsAny?) -> Unit, failed: (String) -> Unit) {
    js("{ reader.read().then(function (r) { done(r.done ? null : r.value); }, function (e) { failed(String(e && e.message || e)); }); }")
}

private suspend fun <T> awaitJs(start: (done: (T) -> Unit, failed: (String) -> Unit) -> Unit): T = suspendCancellableCoroutine { continuation ->
    start({ if (continuation.isActive) continuation.resume(it) }, { if (continuation.isActive) continuation.resumeWithException(IllegalStateException(it)) })
}

/** `fetch`. The browser follows redirects by itself, and it adds its own cache. */
internal object FetchTransport : HttpTransport {
    override suspend fun <T> execute(request: HttpRequest, use: suspend (HttpResponse) -> T): T {
        val wanted = newRequest(request.method, request.body?.toJs())
        // Browsers refuse a name of their own for the client.
        request.headers.toList().filterNot { it.first.equals("User-Agent", ignoreCase = true) }.forEach { (name, value) -> addHeader(wanted, name, value) }
        val controller = newController()
        try {
            val response = try {
                awaitJs<JsAny> { done, failed -> startFetch(request.url, wanted, controller, done, failed) }
            } catch (e: IllegalStateException) {
                throw IllegalStateException("${e.message}. The browser hides the reason. Often the server does not allow other sites to read its pictures (CORS).", e)
            }
            return use(Response(response))
        } finally {
            abort(controller)
        }
    }

    private class Response(response: JsAny) : HttpResponse {
        override val status: Int = statusOf(response)
        override val url: String = urlOf(response)
        override val headers: HttpHeaders = HttpHeaders.of(buildList<Pair<String, String>> { forEachHeader(response) { name, value -> add(name to value) } })
        private val reader = readerOf(response)
        private var chunk = ByteArray(0)
        private var position = 0

        override suspend fun read(into: ByteArray, offset: Int, length: Int): Int {
            val reader = reader ?: return -1
            while (position == chunk.size) {
                chunk = awaitJs<JsAny?> { done, failed -> startRead(reader, done, failed) }?.toByteArray() ?: return -1
                position = 0
            }
            val count = minOf(length, chunk.size - position)
            chunk.copyInto(into, offset, position, position + count)
            position += count
            return count
        }
    }
}

// ---- Decoding

private fun startDecode(bytes: JsAny, type: String, width: Int, height: Int, done: (JsAny) -> Unit, failed: (String) -> Unit) {
    js(
        """{
        createImageBitmap(new Blob([bytes], { type: type }), { resizeWidth: width, resizeHeight: height, resizeQuality: 'high', imageOrientation: 'from-image' }).then(function (bitmap) {
            var context = new OffscreenCanvas(width, height).getContext('2d', { willReadFrequently: true });
            context.drawImage(bitmap, 0, 0, width, height);
            bitmap.close();
            done(new Uint8Array(context.getImageData(0, 0, width, height).data.buffer));
        }).catch(function (e) { failed(String(e && e.message || e)); });
        }""",
    )
}

/** The decoders of the browser. They work beside the main thread, which draws the page. */
internal object BrowserEngine : ImageEngine {
    private val formats = setOf(ImageFormat.Jpeg, ImageFormat.Png, ImageFormat.WebP, ImageFormat.Gif, ImageFormat.Bmp)
    override val name: String get() = "Browser"

    // Only for JPEG do all browsers agree on how a photo is turned.
    override fun support(info: ImageInfo): Support =
        if (info.format in formats && (info.orientation == 1 || info.format == ImageFormat.Jpeg)) Support.Still else Support.No

    override suspend fun decode(source: ByteSource, info: ImageInfo, spec: DecodeSpec): LoadedImage {
        val bytes = source.readAll().toJs()
        spec.checkNeeded()
        val width = spec.target.width
        val height = spec.target.height
        val words = words(awaitJs<JsAny> { done, failed -> startDecode(bytes, info.format.mimeType, width, height, done, failed) })
        // The canvas gives red, green, blue and alpha. Read as one number, that is 0xAABBGGRR.
        val pixels = IntArray(width * height) { i -> getWord(words, i).let { (it and 0xFF00FF00.toInt()) or (it and 0xFF shl 16) or (it shr 16 and 0xFF) } }
        return PixelImage(info, PixelBuffer.ofInts(pixels, width, height, if (info.hasAlpha) AlphaKind.Straight else AlphaKind.Opaque))
    }
}
