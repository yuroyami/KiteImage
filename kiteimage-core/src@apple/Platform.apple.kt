@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.HttpTransport
import io.github.yuroyami.kiteimage.ImageEngine
import io.github.yuroyami.kiteimage.RasterImage
import kotlin.coroutines.CoroutineContext
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.WeakReference
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import platform.Foundation.NSBundle
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSFileSize
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.timeIntervalSince1970
import platform.posix.memcpy

internal actual class WeakRef<T : Any> actual constructor(value: T) {
    private val reference = WeakReference(value)
    actual fun get(): T? = reference.get()
}

internal actual val ioContext: CoroutineContext = Dispatchers.IO
internal actual val isWeb: Boolean = false
internal actual fun platformTransport(): HttpTransport? = AppleTransport
internal actual fun platformEngines(): List<ImageEngine> = listOf(AppleEngine)

internal actual fun platformModel(model: Any): Any? = when (model) {
    is NSURL -> model.absoluteString
    is NSData -> model.toByteArray()
    else -> null
}

internal fun NSData.toByteArray(): ByteArray {
    val out = ByteArray(length.toInt())
    if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}

internal actual suspend fun openPlatformAddress(address: String): ByteArray? = null

internal actual fun cacheDirectory(appName: String?): String? {
    val base = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).firstOrNull() as? String ?: return null
    // On macOS without a sandbox, all apps share this folder.
    val name = appName ?: NSBundle.mainBundle.bundleIdentifier ?: NSProcessInfo.processInfo.processName
    return "$base/${name.replace('/', '_')}/kiteimage"
}

internal actual fun freeBytes(path: String): Long? {
    var folder = path
    while (folder.length > 1 && !NSFileManager.defaultManager.fileExistsAtPath(folder)) folder = folder.substringBeforeLast('/').ifEmpty { "/" }
    return (NSFileManager.defaultManager.attributesOfFileSystemForPath(folder, null)?.get(NSFileSystemFreeSize) as? NSNumber)?.longLongValue
}

internal actual fun fileStamp(path: String): String? {
    val facts = NSFileManager.defaultManager.attributesOfItemAtPath(path, null) ?: return null
    return "${(facts[NSFileModificationDate] as? NSDate)?.timeIntervalSince1970}-${facts[NSFileSize]}"
}

/** Not looked up here. `publicHostsOnly` is for servers. */
internal actual suspend fun addressesOf(host: String): List<String> = emptyList()

internal actual fun defaultMemoryBytes(windows: Float): Long {
    // A large phone. The size of the screen is only known on the main thread.
    val window = 4L * 1320 * 2868
    return (window * windows.toDouble()).toLong().coerceAtMost((NSProcessInfo.processInfo.physicalMemory / 16u).toLong())
}

/** Modules register themselves when the program starts. */
internal actual fun findModules() = Unit

internal actual fun watchApp(signals: AppSignals): AutoCloseable {
    val center = NSNotificationCenter.defaultCenter
    // By name, because UIKit does not exist on every Apple system.
    val watchers = listOf<Pair<String, () -> Unit>>(
        "UIApplicationDidEnterBackgroundNotification" to signals::onHidden,
        "UIApplicationWillEnterForegroundNotification" to signals::onVisible,
        "UIApplicationDidReceiveMemoryWarningNotification" to { signals.onMemoryLow(critical = true) },
    ).map { (name, action) -> center.addObserverForName(name, null, null) { action() } }
    return AutoCloseable { watchers.forEach(center::removeObserver) }
}

internal actual suspend fun platformFinish(image: RasterImage): RasterImage = image
