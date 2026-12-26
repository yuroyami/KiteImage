package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.HttpTransport
import io.github.yuroyami.kiteimage.ImageEngine
import io.github.yuroyami.kiteimage.RasterImage
import kotlin.coroutines.CoroutineContext

/** A weak reference, or an empty one where the platform has none. */
internal expect class WeakRef<T : Any>(value: T) {
    fun get(): T?
}

/** For blocking file and network calls. */
internal expect val ioContext: CoroutineContext

/** The HTTP client of the system. `null` when there is none. */
internal expect fun platformTransport(): HttpTransport?

/** The decoders of the system, the best one first. */
internal expect fun platformEngines(): List<ImageEngine>

/** Turns a type of the platform into a plain model, for example an Android `Uri` into its address. `null` when it is unknown. */
internal expect fun platformModel(model: Any): Any?

/** Reads an address with a scheme that only the platform knows, such as `content:`. `null` when it is unknown. */
internal expect suspend fun openPlatformAddress(address: String): ByteArray?

/** The cache directory of this app. `null` when there is no safe one. */
internal expect fun cacheDirectory(appName: String?): String?

/** Free bytes for this app on the disk that holds [path]. */
internal expect fun freeBytes(path: String): Long?

/** Changes when the file changes. `null` when there is no file. */
internal expect fun fileStamp(path: String): String?

/** The addresses behind a host name, where the platform can look them up without a connection. */
internal expect suspend fun addressesOf(host: String): List<String>

/** Memory for pictures that fits this device, in bytes. */
internal expect fun defaultMemoryBytes(windows: Float): Long

/** Finds the modules of the class path, where the platform needs a search for it. */
internal expect fun findModules()

/** Tells when the app is hidden and when the system wants memory back. */
internal interface AppSignals {
    fun onHidden()
    fun onVisible()
    fun onMemoryLow(critical: Boolean)
}

/** Registers [signals]. The answer ends it. */
internal expect fun watchApp(signals: AppSignals): AutoCloseable

/** Whether a text without a scheme is an address on the current server. */
internal expect val isWeb: Boolean

/** Turns plain pixels into the picture type of the platform, when there is one. */
internal expect suspend fun platformFinish(image: RasterImage): RasterImage
