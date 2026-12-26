package io.github.yuroyami.kiteimage

import kotlin.coroutines.CoroutineContext
import kotlin.reflect.KClass
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow

/**
 * Loads, keeps and hands out images. Safe to use from every thread. An app normally has one.
 *
 * `model` is anything that has a source: an address, a file, bytes, an [ImageSource], an [ImageRequest], or a type
 * that was taught with [ImageLoaderBuilder.source].
 */
public interface ImageLoader : AutoCloseable {
    /** Pictures in memory. */
    public val memory: MemoryStore
    /** Files on disk. `null` when there is no store, as on the web. */
    public val store: DiskStore?
    /** Counters for your own dashboard. */
    public val stats: LoaderStats

    /** What is in memory right now. Never waits and does no I/O, so it can be called while drawing. */
    public fun peek(model: Any?, size: PixelSize? = null): MemoryAnswer

    /** Every step: progress, previews, the picture, and later the fresh picture. */
    public fun load(model: Any?): Flow<ImageEvent>

    /** The final picture or the error, with the trace. Throws only when the calling coroutine is cancelled. */
    public suspend fun execute(model: Any?): ImageResult

    /** Only the picture. Throws an [ImageError] when there is none. */
    public suspend fun image(model: Any?): LoadedImage

    /** The steps of [load] for a view or a target of your own. */
    public fun enqueue(model: Any?, target: ImageTarget): LoadHandle

    /** Gets a picture ready without showing it. [CacheLevel.Disk] downloads without decoding. */
    public fun prefetch(model: Any?, to: CacheLevel = CacheLevel.Memory): LoadHandle

    /** The original bytes, from the store or from the network. */
    public suspend fun download(model: Any?): ImageFile

    /** What would happen for this request, without doing it. */
    public suspend fun explain(model: Any?, size: PixelSize? = null): Plan

    /** Removes everything that belongs to one account, from memory and disk. */
    public suspend fun clear(account: String)

    /** A loader with other defaults that shares caches and running work with this one. */
    public fun copy(block: ImageLoaderBuilder.() -> Unit): ImageLoader

    /** Waits until nothing is running. For screenshot tests. */
    public suspend fun awaitIdle()

    public companion object {
        /** The loader of the app. Made on first use, with the settings of [configure]. */
        public var default: ImageLoader
            get() = TODO()
            set(value) = TODO()

        /** Sets up the default loader. Costs nothing until the first image. On Android there is one with a context. */
        public fun configure(block: ImageLoaderBuilder.() -> Unit): Unit = TODO()
    }
}

/** Makes a loader. Does no I/O. */
public fun ImageLoader(block: ImageLoaderBuilder.() -> Unit = {}): ImageLoader = TODO()

/** For Java and for scripts. */
public fun ImageLoader.executeBlocking(model: Any?): ImageResult = TODO()

public enum class CacheLevel { Memory, Disk }

public fun interface ImageTarget { public fun onEvent(event: ImageEvent) }

/** Running work. Stays valid when a view is detached and attached again. */
public interface LoadHandle {
    public val job: Job
    public val isActive: Boolean
    public fun cancel()
}

@DslMarker public annotation class KiteImageDsl

@KiteImageDsl
public interface ImageLoaderBuilder {
    /** Teaches the loader a type. The answer can be any other model, or `null` when there is no picture. */
    public fun <T : Any> source(type: KClass<T>, toModel: (T) -> Any?)

    /** Settings that every request starts with. */
    public fun defaults(block: ImageRequestBuilder.() -> Unit)

    public fun memory(block: MemoryOptions.() -> Unit)
    public fun store(block: StoreOptions.() -> Unit)
    public fun network(block: NetworkOptions.() -> Unit)
    public fun decoders(block: DecoderOptions.() -> Unit)
    public fun dispatchers(block: DispatcherOptions.() -> Unit)

    /** How long a stored picture counts as fresh, for all hosts or for one. */
    public fun cacheRule(rule: CacheRule)
    public fun cacheRule(host: String, rule: CacheRule)

    /** Asks a server for the size that is needed. All sizes stay one picture for the caches. */
    public fun responsive(host: String, url: (url: String, size: NeededSize) -> String)

    /** Parts of an address that do not identify the picture, such as signatures. See [SignedUrls]. */
    public fun ignoreQuery(vararg names: String)

    /** Sources that are decoded without native code. */
    public fun memorySafe(which: (ImageSource) -> Boolean = { true })

    public fun add(rewriter: RequestRewriter)
    public fun add(interceptor: FetchInterceptor)
    public fun add(observer: LoadObserver)

    /** Whether modules on the class path register themselves. */
    public var discover: Boolean
}

public inline fun <reified T : Any> ImageLoaderBuilder.source(noinline toModel: (T) -> Any?): Unit = source(T::class, toModel)

/** Names of signature parameters, for [ImageLoaderBuilder.ignoreQuery]. */
public object SignedUrls {
    public val S3: Array<String> get() = TODO()
    public val GoogleCloudStorage: Array<String> get() = TODO()
    public val Azure: Array<String> get() = TODO()
    public val CloudFront: Array<String> get() = TODO()
}

@KiteImageDsl
public interface MemoryOptions {
    /** Limit in windows of pixels. */
    public var windows: Float
    public var maxBytes: Long?
    /** Gives back pictures that nobody sees while the app is hidden. */
    public var releaseWhenHidden: Boolean
    public var own: MemoryStore?
}

@KiteImageDsl
public interface StoreOptions {
    public var directory: String?
    public var appName: String?
    public var maxBytes: Long?
    /** Small finished copies: when they are worth it, never, or always. */
    public var derived: DerivedCopies
    /** Everything goes through your cipher. The files are then not readable by path. */
    public fun wrap(cipher: StoreCipher)
    public fun off()
}

public enum class DerivedCopies { Never, Auto, Always }

public interface StoreCipher {
    public fun encrypt(plain: ByteArray): ByteArray
    public fun decrypt(secret: ByteArray): ByteArray
}

@KiteImageDsl
public interface NetworkOptions {
    public var transport: HttpTransport?
    public var userAgent: String?
    public var onMetered: Metered
    public var maxDownloadBytes: Long
    public var retries: Int
    /** For servers: refuses private and local addresses, also after redirects. */
    public var publicHostsOnly: Boolean
}

public enum class Metered { LikeAlways, PreviewOnly, StoredOnly }

@KiteImageDsl
public interface DecoderOptions {
    /** This engine first, for some formats or for all. */
    public fun prefer(engine: ImageEngine, vararg formats: ImageFormat)
    /** Nothing but this engine. */
    public fun only(engine: ImageEngine)
    /** Your own engine. It is asked first for the formats that it names. */
    public fun add(engine: ImageEngine)
}

@KiteImageDsl
public interface DispatcherOptions {
    public var io: CoroutineContext
    public var cpu: CoroutineContext
}

public interface LoaderStats {
    public val memoryHits: Long
    public val diskHits: Long
    public val downloads: Long
    public val downloadedBytes: Long
    public val decodes: Long
    public val errors: Map<String, Long>
}

/** `64.MB` and `512.KB`, in bytes. */
public val Int.MB: Long get() = this * 1024L * 1024L
public val Int.KB: Long get() = this * 1024L
