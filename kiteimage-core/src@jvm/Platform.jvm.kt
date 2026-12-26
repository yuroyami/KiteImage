package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.HttpTransport
import io.github.yuroyami.kiteimage.ImageEngine
import io.github.yuroyami.kiteimage.ImageSource
import io.github.yuroyami.kiteimage.RasterImage
import java.io.File
import java.net.URI
import java.net.URL
import java.nio.file.Path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

internal actual fun platformTransport(): HttpTransport? = JdkTransport

/** The JVM has no decoder that every desktop has. `kiteimage-compose` brings that of Skia. */
internal actual fun platformEngines(): List<ImageEngine> = emptyList()

internal actual fun platformModel(model: Any): Any? = when (model) {
    is File -> ImageSource.File(model.absolutePath)
    is Path -> ImageSource.File(model.toAbsolutePath().toString())
    is URL -> fromUrl(model)
    is URI -> if (model.scheme == "jar") fromUrl(model.toURL()) else model.toString()
    else -> null
}

/** Files inside of a jar have an address too: `javaClass.getResource("/logo.png")`. */
private fun fromUrl(url: URL): Any = if (url.protocol == "jar") ImageSource.Bytes(url.toString()) { runInterruptible(Dispatchers.IO) { url.openStream().use { it.readBytes() } } } else url.toString()

internal actual suspend fun openPlatformAddress(address: String): ByteArray? =
    if (address.startsWith("jar:")) runInterruptible(Dispatchers.IO) { URI(address).toURL().openStream().use { it.readBytes() } } else null

internal actual fun cacheDirectory(appName: String?): String? {
    // Two apps must not share a folder, so the main class stands in for a missing name.
    val name = appName ?: System.getProperty("sun.java.command")?.substringBefore(' ')?.substringAfterLast('/')?.substringAfterLast('\\')?.ifEmpty { null } ?: return null
    val safe = name.map { if (it.isLetterOrDigit() || it in ".-_ ") it else '_' }.joinToString("").trim('.', ' ').ifEmpty { return null }
    val home = System.getProperty("user.home") ?: return null
    val system = System.getProperty("os.name").orEmpty().lowercase()
    val base = when {
        "mac" in system -> "$home/Library/Caches"
        "win" in system -> System.getenv("LOCALAPPDATA") ?: "$home\\AppData\\Local"
        else -> System.getenv("XDG_CACHE_HOME")?.takeIf { it.startsWith("/") } ?: "$home/.cache"
    }
    return File(File(base, safe), "kiteimage").path
}

internal actual fun defaultMemoryBytes(windows: Float): Long {
    // A window of 1920 by 1200 with two pixels for each point, but never more than a quarter of the heap.
    val window = 4L * 3840 * 2400
    return (window * windows).toLong().coerceAtMost(Runtime.getRuntime().maxMemory() / 4)
}

/** A desktop has room for the pictures of a hidden window. */
internal actual fun watchApp(signals: AppSignals): AutoCloseable = AutoCloseable { }

internal actual suspend fun platformFinish(image: RasterImage): RasterImage = image
