package io.github.yuroyami.kiteimage

import io.github.yuroyami.kiteimage.internal.buildLoader
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.reflect.KClass
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow

/**
 * Loads, keeps and hands out pictures. Safe to use from every thread. An app normally has one.
 *
 * `model` is anything that has a source: an address, a file, bytes, an [ImageSource], an [ImageRequest], or a type that
 * was taught with [ImageLoaderBuilder.source].
 */
public interface ImageLoader : AutoCloseable {
    /** Pictures in memory. */
    public val memory: MemoryStore

    /** Files on disk. `null` when there is no store, as on the web. */
    public val store: DiskStore?
    public val stats: LoaderStats

    /** What is there right now. Never waits and does no I/O, so it can be called while drawing. */
    public fun peek(model: Any?, size: PixelSize? = null): MemoryAnswer

    /** Every step: progress, previews, the picture, and later the fresh picture if the request asks for it. */
    public fun load(model: Any?): Flow<ImageEvent>

    /** The final picture or the error, with the trace. Throws only when the calling coroutine is cancelled. */
    public suspend fun execute(model: Any?): ImageResult

    /** Only the picture. Throws an [ImageError] when there is none. */
    public suspend fun image(model: Any?): LoadedImage

    /**
     * The steps of [load] for a view or a target of your own. A picture in memory is delivered before this call returns.
     * All later steps come in [context].
     */
    public fun enqueue(model: Any?, context: CoroutineContext = EmptyCoroutineContext, target: ImageTarget): LoadHandle

    /** Gets a picture ready without showing it. [CacheLevel.Disk] downloads without decoding. */
    public fun prefetch(model: Any?, to: CacheLevel = CacheLevel.Memory): LoadHandle

    /** The original bytes, from the store or from the network. */
    public suspend fun download(model: Any?): ImageFile

    /** What would happen for this request, without doing it. */
    public suspend fun explain(model: Any?, size: PixelSize? = null): Plan

    /** Removes everything that belongs to one account, from memory and disk. */
    public suspend fun clear(account: String)

    /**
     * A loader with other settings that shares caches and running work with this one. The settings of memory, store and
     * dispatchers stay as they are.
     */
    public fun copy(block: ImageLoaderBuilder.() -> Unit): ImageLoader

    /** Waits until nothing is running. For screenshot tests. */
    public suspend fun awaitIdle()

    public companion object {
        private val lock = SynchronizedObject()
        private var settings: ImageLoaderBuilder.() -> Unit = {}
        private var made: ImageLoader? = null

        /** The loader of the app. Made on first use, with the settings of [configure]. */
        public var default: ImageLoader
            get() = synchronized(lock) { made ?: ImageLoader(settings).also { made = it } }
            set(value) = synchronized(lock) { made = value }

        /** Sets up the default loader. Costs nothing until the first picture. */
        public fun configure(block: ImageLoaderBuilder.() -> Unit): Unit = synchronized(lock) {
            settings = block
            made = null
        }
    }
}

/** Makes a loader. Does no I/O. */
public fun ImageLoader(block: ImageLoaderBuilder.() -> Unit = {}): ImageLoader = buildLoader(block)

public enum class CacheLevel { Memory, Disk }

public fun interface ImageTarget { public fun onEvent(event: ImageEvent) }

/** Running work. */
public interface LoadHandle {
    public val job: Job
    public val isActive: Boolean get() = job.isActive

    /** Can change while the work waits, for example when a view scrolls onto the screen. */
    public var priority: Priority
    public fun cancel() { job.cancel() }
}

/** Counters for your own dashboard. */
public interface LoaderStats {
    public val memoryHits: Long
    public val diskHits: Long
    public val downloads: Long
    public val downloadedBytes: Long
    public val decodes: Long

    /** Failed loads for each kind of [ImageError]. */
    public val errors: Map<String, Long>
}

/** The settings of a loader. */
@KiteImageDsl
public class ImageLoaderBuilder internal constructor() {
    internal val sources = mutableListOf<Pair<KClass<*>, (Any) -> Any?>>()
    internal val defaults = mutableMapOf<ImageOption<*>, Any?>()
    internal val memory = MemoryOptions()
    internal val store = StoreOptions()
    internal val network = NetworkOptions()
    internal val decoders = DecoderOptions()
    internal val dispatchers = DispatcherOptions()
    internal var rule: CacheRule = CacheRule.Http
    internal val hostRules = mutableMapOf<String, CacheRule>()
    internal val responsive = mutableMapOf<String, (String, NeededSize) -> String>()
    internal val ignored = mutableSetOf<String>()
    internal var memorySafe: (ImageSource) -> Boolean = { false }
    internal val rewriters = mutableListOf<RequestRewriter>()
    internal val interceptors = mutableListOf<FetchInterceptor>()
    internal val observers = mutableListOf<LoadObserver>()

    /** Whether modules on the class path register themselves. */
    public var discover: Boolean = true

    /** Turns finished pixels into the kind that a UI toolkit draws fastest. It runs in the background, after the transforms. */
    @InternalKiteImageApi
    public var finish: (suspend (RasterImage) -> RasterImage)? = null

    /** Teaches the loader a type. The answer can be any other model, or `null` when there is no picture. */
    @Suppress("UNCHECKED_CAST")
    public fun <T : Any> source(type: KClass<T>, toModel: (T) -> Any?) { sources.add(0, type to (toModel as (Any) -> Any?)) }

    /** Settings that every request starts with. */
    public fun defaults(block: ImageRequestBuilder.() -> Unit) { ImageRequestBuilder(defaults).block() }

    public fun memory(block: MemoryOptions.() -> Unit) { memory.block() }
    public fun store(block: StoreOptions.() -> Unit) { store.block() }
    public fun network(block: NetworkOptions.() -> Unit) { network.block() }
    public fun decoders(block: DecoderOptions.() -> Unit) { decoders.block() }
    public fun dispatchers(block: DispatcherOptions.() -> Unit) { dispatchers.block() }

    /** How long a stored picture counts as fresh, for all hosts. */
    public fun cacheRule(rule: CacheRule) { this.rule = rule }
    public fun cacheRule(host: String, rule: CacheRule) { hostRules[host.lowercase()] = rule }

    /** Asks a server for the size that is needed. All sizes stay one picture for the caches. */
    public fun responsive(host: String, url: (url: String, size: NeededSize) -> String) { responsive[host.lowercase()] = url }

    /** Parts of an address that do not identify the picture, such as signatures. See [SignedUrls]. */
    public fun ignoreQuery(vararg names: String) { names.mapTo(ignored) { it.lowercase() } }

    /** Sources that are decoded without native code. This needs the artifact `kiteimage-codecs`. */
    public fun memorySafe(which: (ImageSource) -> Boolean = { true }) { memorySafe = which }

    public fun add(rewriter: RequestRewriter) { rewriters += rewriter }

    /** The first one that is added is the outermost one. */
    public fun add(interceptor: FetchInterceptor) { interceptors += interceptor }
    public fun add(observer: LoadObserver) { observers += observer }
}

/** Teaches the loader the type [T]: `source<Song> { it.coverUrl }`. */
public inline fun <reified T : Any> ImageLoaderBuilder.source(noinline toModel: (T) -> Any?): Unit = source(T::class, toModel)

/** Names of signature parameters, for [ImageLoaderBuilder.ignoreQuery]: `ignoreQuery(*SignedUrls.S3)`. */
public object SignedUrls {
    public val S3: Array<String>
        get() = arrayOf("X-Amz-Algorithm", "X-Amz-Credential", "X-Amz-Date", "X-Amz-Expires", "X-Amz-SignedHeaders", "X-Amz-Signature", "X-Amz-Security-Token", "AWSAccessKeyId", "Signature", "Expires")
    public val GoogleCloudStorage: Array<String>
        get() = arrayOf("X-Goog-Algorithm", "X-Goog-Credential", "X-Goog-Date", "X-Goog-Expires", "X-Goog-SignedHeaders", "X-Goog-Signature", "GoogleAccessId", "Signature", "Expires")
    public val Azure: Array<String>
        get() = arrayOf("sv", "ss", "srt", "sp", "st", "se", "spr", "sig", "sr", "sip", "skoid", "sktid", "skt", "ske", "sks", "skv")
    public val CloudFront: Array<String> get() = arrayOf("Expires", "Signature", "Key-Pair-Id", "Policy")
}

@KiteImageDsl
public class MemoryOptions internal constructor() {
    /** The limit, counted in windows full of pixels. */
    public var windows: Float = 6f

    /** The limit in bytes. It wins over [windows]. */
    public var maxBytes: Long? = null

    /** Gives back most of the pictures that nobody sees while the app is hidden. */
    public var releaseWhenHidden: Boolean = true

    /** Memory for the frames of one animation. Larger animations are shown with fewer pixels. */
    public var maxAnimationBytes: Long = 64.MB
}

@KiteImageDsl
public class StoreOptions internal constructor() {
    internal var isOff = false
    internal var cipher: StoreCipher? = null

    /** `null` takes a folder inside the cache directory of the app. */
    public var directory: String? = null

    /** The name of the cache folder on desktop systems, where an app has no directory of its own. */
    public var appName: String? = null

    /** `null` takes 5 percent of the free space, between 64 MB and 512 MB. */
    public var maxBytes: Long? = null

    /** Everything goes through your cipher. */
    public fun wrap(cipher: StoreCipher) { this.cipher = cipher }
    public fun off() { isOff = true }
}

@KiteImageDsl
public class NetworkOptions internal constructor() {
    /** `null` takes the HTTP client of the system. */
    public var transport: HttpTransport? = null
    public var userAgent: String? = null
    public var maxDownloadBytes: Long = 64.MB

    /** New tries after a lost connection or a busy server. */
    public var retries: Int = 2

    /** For servers: refuses private and local addresses, also after redirects. */
    public var publicHostsOnly: Boolean = false
    public var maxPerHost: Int = 8
    public var maxParallel: Int = 32
}

@KiteImageDsl
public class DecoderOptions internal constructor() {
    internal val added = mutableListOf<ImageEngine>()
    internal val preferred = mutableListOf<Pair<ImageEngine, Set<ImageFormat>>>()
    internal var only: ImageEngine? = null

    /** The largest original that is decoded, in pixels. */
    public var maxPixels: Long = 100_000_000

    /** This engine first, for some formats or for all. */
    public fun prefer(engine: ImageEngine, vararg formats: ImageFormat) { preferred += engine to formats.toSet() }

    /** Nothing but this engine. */
    public fun only(engine: ImageEngine) { only = engine }

    /** Your own engine. It is asked before the others. */
    public fun add(engine: ImageEngine) { added += engine }
}

@KiteImageDsl
public class DispatcherOptions internal constructor() {
    /** For files and network. `null` takes the one of the platform. */
    public var io: CoroutineContext? = null

    /** For decoding and transforms. */
    public var cpu: CoroutineContext = Dispatchers.Default
}

/** `64.MB` and `512.KB`, in bytes. */
public val Int.MB: Long get() = this * 1024L * 1024L
public val Int.KB: Long get() = this * 1024L
