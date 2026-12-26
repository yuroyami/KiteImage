package io.github.yuroyami.kiteimage

import io.github.yuroyami.kitecanvas.pixels.PixelBuffer

/** Runs before the lookup, on the calling thread. Cannot suspend, by type. */
public fun interface RequestRewriter { public fun rewrite(request: ImageRequest, size: NeededSize?): ImageRequest }

/** Runs around the bytes, only when they are not stored. For tokens, decryption, own servers. */
public fun interface FetchInterceptor {
    public suspend fun intercept(request: HttpRequest, proceed: suspend (HttpRequest) -> HttpResponse): HttpResponse
}

/** Looks on. Cannot change a result, not even by throwing. */
public interface LoadObserver {
    public fun onEvent(request: ImageRequest, event: ImageEvent) {}
    public fun onEvicted(key: String, byteSize: Long) {}
}

/** Makes new pixels. Runs once for each rendition, and the result is cached. */
public abstract class ImageTransform {
    /** Must change when the result changes. */
    public abstract val key: String
    /** Whether a result at another size may serve as a preview. */
    public open val sizeIndependent: Boolean get() = false
    public abstract fun PixelScope.transform()
}

public interface PixelScope {
    public val width: Int
    public val height: Int
    /** What came in. */
    public val source: PixelBuffer
    /** What goes out. Starts as a copy of [source]. */
    public val pixels: PixelBuffer
    /** Stops the work when nobody waits any more. Call it in long loops. */
    public fun checkActive()
}

/** Finds something out about a picture. Runs once, and the answer is stored with it. */
public interface ImageAnalyzer<T : Any> {
    public val key: String
    public suspend fun analyze(image: PixelBuffer): T
}

public class Palette internal constructor(public val dominant: Int, public val accent: Int, public val onDominant: Int) {
    public companion object : ImageAnalyzer<Palette> {
        override val key: String get() = "palette"
        override suspend fun analyze(image: PixelBuffer): Palette = TODO()
    }
}

public object ThumbHash : ImageAnalyzer<ByteArray> {
    override val key: String get() = "thumbhash"
    override suspend fun analyze(image: PixelBuffer): ByteArray = TODO()
}

public class Blur(public val radius: Int) : ImageTransform() {
    override val key: String get() = "blur/$radius"
    override val sizeIndependent: Boolean get() = true
    override fun PixelScope.transform(): Unit = TODO()
}
