package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.ImageEngine
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.ImageLoaderBuilder
import io.github.yuroyami.kiteimage.KiteImageModules
import io.github.yuroyami.kiteimage.LoadObserver
import io.github.yuroyami.kiteimage.MB
import io.github.yuroyami.kiteimage.StoreOptions
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

internal fun systemNow(): Long = Clock.System.now().toEpochMilliseconds()

/** Everything that the settings are turned into, except for the shared part. */
internal class Setup(val builder: ImageLoaderBuilder, shared: Shared) {
    private val network = builder.network
    val resolver: Resolver
    val io = builder.dispatchers.io ?: ioContext
    val fetcher = Fetcher(
        shared,
        (network.transport ?: platformTransport())?.let { transport ->
            Downloader(transport, builder.interceptors.toList(), DownloadRules(network.maxDownloadBytes, network.retries, 15.seconds, 20.seconds, network.publicHostsOnly), shared.now)
        },
        network.userAgent, io,
    ) { host -> builder.hostRules[host] ?: builder.rule }
    val decoder: Decoder

    init {
        val decoders = builder.decoders
        val sources = builder.sources.toMutableList()
        var finish = builder.finish
        var fromModules = emptyList<ImageEngine>()
        val own = decoders.added.toList() + decoders.preferred.map { it.first }
        if (builder.discover) {
            // Modules come last, so their settings must not replace those of the app.
            val modules = ImageLoaderBuilder()
            KiteImageModules.all().forEach { with(it) { modules.install() } }
            fromModules = modules.decoders.added.toList()
            sources += modules.sources
            finish = finish ?: modules.finish
        }
        resolver = Resolver(sources, builder.responsive.toMap(), builder.ignored.toSet())
        val engines = (own + platformEngines() + fromModules).distinctBy { it.name }
        decoder = Decoder(
            shared,
            DecoderRules(engines, decoders.preferred.toList(), decoders.only, decoders.maxPixels, builder.memory.maxAnimationBytes, builder.memorySafe, finish ?: ::platformFinish),
            builder.dispatchers.cpu,
        )
    }
}

/** A clock and a file system of their own are for tests. */
internal fun buildLoader(
    block: ImageLoaderBuilder.() -> Unit,
    now: () -> Long = ::systemNow,
    files: FileSystem = SystemFileSystem,
): ImageLoader {
    val builder = ImageLoaderBuilder().apply(block)
    val observers = builder.observers.toList()
    val scope = CoroutineScope(SupervisorJob() + builder.dispatchers.cpu)
    val maxMemory = builder.memory.maxBytes ?: defaultMemoryBytes(builder.memory.windows)
    val shared = Shared(
        scope,
        MemoryCache(maxMemory) { key, bytes -> observers.forEach { it.quietly { onEvicted(readable(key), bytes) } } },
        if (builder.store.isOff) null else openDisk(builder.store, files, now),
        Gate(builder.network.maxParallel.toLong(), builder.network.maxPerHost),
        Gate((maxMemory / 2).coerceIn(32.MB, 256.MB), maxRunning = 4),
        now,
    )
    val signals = object : AppSignals {
        override fun onHidden() { if (builder.memory.releaseWhenHidden) shared.memory.trimTo(shared.memory.maxBytes / 4) }
        override fun onVisible() = Unit
        override fun onMemoryLow(critical: Boolean) = shared.memory.trimTo(if (critical) 0 else shared.memory.maxBytes / 2)
    }
    return RealImageLoader(builder, shared, watchApp(signals))
}

/** Keys without credentials, for people. */
internal fun readable(key: String) = key.substringBefore('\u0002').split('\u0001').getOrElse(3) { key }.substringBefore('?')

/** An observer looks on. It must not be able to break a load. */
internal inline fun LoadObserver.quietly(call: LoadObserver.() -> Unit) { try { call() } catch (_: Exception) { } }

private val lock = SynchronizedObject()
private val open = HashMap<String, DiskCache>()

/** Two caches over the same directory would delete each other's files, so there is one for each directory. */
private fun openDisk(options: StoreOptions, files: FileSystem, now: () -> Long): DiskCache? {
    if (isWeb) return null
    val directory = options.directory ?: cacheDirectory(options.appName) ?: return null
    val make = {
        val limit = { options.maxBytes ?: ((freeBytes(directory) ?: Long.MAX_VALUE) / 20).coerceIn(64.MB, 512.MB) }
        DiskCache(files, Path(directory), limit, options.cipher, CoroutineScope(SupervisorJob() + ioContext), now)
    }
    // A file system of a test is no shared place.
    return if (files === SystemFileSystem) synchronized(lock) { open.getOrPut(directory) { make() } } else make()
}
