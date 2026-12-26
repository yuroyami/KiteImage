package io.github.yuroyami.kiteimage

import io.github.yuroyami.kitecanvas.pixels.PixelBuffer

/** Changes a request before the memory lookup, on the calling thread. It cannot suspend, so it cannot cost a frame. */
public fun interface RequestRewriter {
    public fun rewrite(request: ImageRequest): ImageRequest
}

/** Runs around each request to a server. For tokens, decryption and servers of your own. */
public fun interface FetchInterceptor {
    /** Call [proceed] for the answer of the server. You can call it again, for example with a new token. */
    public suspend fun intercept(request: HttpRequest, proceed: suspend (HttpRequest) -> FetchedBytes): FetchedBytes
}

/** The whole answer of a server. */
public class FetchedBytes(public val status: Int, public val headers: HttpHeaders, public val body: ByteArray) {
    public fun copy(status: Int = this.status, headers: HttpHeaders = this.headers, body: ByteArray = this.body): FetchedBytes =
        FetchedBytes(status, headers, body)
}

/** Looks on. It cannot change a result, not even by throwing. Calls come from any thread. */
public interface LoadObserver {
    public fun onEvent(request: ImageRequest, event: ImageEvent) {}
    public fun onEvicted(key: String, byteSize: Long) {}
}

/**
 * Makes new pixels after the decode. It runs once for each size, and the result is kept in memory.
 * In an animation it runs for each frame.
 */
public abstract class ImageTransform {
    /** Must change when the result changes. */
    public abstract val key: String

    /** Whether a result at another size may be shown while the right one loads. */
    public open val sizeIndependent: Boolean get() = false

    public abstract fun PixelScope.transform()

    override fun equals(other: Any?): Boolean = other is ImageTransform && other::class == this::class && other.key == key
    override fun hashCode(): Int = key.hashCode()
    override fun toString(): String = key
}

/** The pixels of an [ImageTransform]: one `0xAARRGGBB` value for each pixel, row by row, without gaps. */
public class PixelScope internal constructor(
    public val width: Int,
    public val height: Int,
    /** What came in, with straight alpha. */
    public val source: IntArray,
    private val needed: () -> Boolean,
) {
    /** What goes out, with straight alpha. Starts as a copy of [source]. */
    public val pixels: IntArray = source.copyOf()

    /** Stops the work when nobody waits any more. Call it in long loops. */
    public fun checkActive() { if (!needed()) throw NotNeededException() }
}

internal class NotNeededException : Exception("Nobody waits for this picture any more.")

/** Finds something out about a picture. It runs once, and the answer is kept with the picture. */
public interface ImageAnalyzer<T : Any> {
    public val key: String
    public suspend fun analyze(image: PixelBuffer): T
}
