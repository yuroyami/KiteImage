package io.github.yuroyami.kiteimage.internal

import android.annotation.SuppressLint
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import io.github.yuroyami.kitecanvas.pixels.toAndroidBitmap
import io.github.yuroyami.kiteimage.BitmapImage
import io.github.yuroyami.kiteimage.HttpTransport
import io.github.yuroyami.kiteimage.ImageEngine
import io.github.yuroyami.kiteimage.ImageFormat
import io.github.yuroyami.kiteimage.ImageInfo
import io.github.yuroyami.kiteimage.ImageSource
import io.github.yuroyami.kiteimage.PixelImage
import io.github.yuroyami.kiteimage.RasterImage
import java.io.File
import java.net.URI
import java.net.URL
import kotlin.concurrent.Volatile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/** The application, never an activity. */
internal object AppContext {
    @Volatile
    private var given: Context? = null

    fun give(context: Context) { given = context.applicationContext ?: context }

    val current: Context? get() = given ?: find()?.also { given = it }

    /** Android has no public way to find the application of the process. If this one ends, `ImageLoader.configure(context)` still works. */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun find(): Application? = try {
        Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null) as? Application
    } catch (_: Exception) {
        null
    }
}

internal actual fun platformTransport(): HttpTransport? = AndroidTransport
internal actual fun platformEngines(): List<ImageEngine> = listOf(AndroidEngine)

internal actual fun platformModel(model: Any): Any? = when (model) {
    is Uri -> model.toString()
    is File -> ImageSource.File(model.absolutePath)
    is Bitmap -> BitmapImage(ImageInfo(ImageFormat("bitmap", "image/x-bitmap"), model.width, model.height, hasAlpha = model.hasAlpha()), model)
    // The number of a drawable. Only pictures work, because a vector has no bytes of an image.
    is Int -> AppContext.current?.let { "android.resource://${it.packageName}/$model" }
    is URL, is URI -> model.toString()
    else -> null
}

internal actual suspend fun openPlatformAddress(address: String): ByteArray? {
    val context = AppContext.current ?: return null
    return runInterruptible(Dispatchers.IO) {
        val asset = "file:///android_asset/"
        when {
            address.startsWith(asset) -> context.assets.open(Uri.decode(address.removePrefix(asset)))
            address.startsWith("content:") || address.startsWith("android.resource:") -> context.contentResolver.openInputStream(Uri.parse(address))
            else -> null
        }?.use { it.readBytes() }
    }
}

internal actual fun cacheDirectory(appName: String?): String? = AppContext.current?.cacheDir?.let { File(it, "kiteimage").path }

internal actual fun defaultMemoryBytes(windows: Float): Long {
    val context = AppContext.current
    val screen = context?.resources?.displayMetrics?.let { 4L * it.widthPixels * it.heightPixels } ?: (4L * 1080 * 2400)
    // Before Android 8, bitmaps lie on the heap of the app, so a quarter of it is the limit.
    return (screen * windows.toDouble()).toLong().coerceAtMost(Runtime.getRuntime().maxMemory() / 4)
}

internal actual fun watchApp(signals: AppSignals): AutoCloseable {
    val context = AppContext.current ?: return AutoCloseable { }
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    val callbacks = object : ComponentCallbacks2 {
        override fun onConfigurationChanged(newConfig: Configuration) = Unit
        override fun onLowMemory() = signals.onMemoryLow(critical = true)
        override fun onTrimMemory(level: Int) = when {
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> signals.onMemoryLow(critical = true)
            level == ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> signals.onHidden()
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> signals.onMemoryLow(critical = true)
            else -> signals.onMemoryLow(critical = false)
        }
    }
    context.registerComponentCallbacks(callbacks)
    return AutoCloseable { context.unregisterComponentCallbacks(callbacks) }
}

internal actual suspend fun platformFinish(image: RasterImage): RasterImage =
    if (image is PixelImage) BitmapImage(image.info, image.pixels.toAndroidBitmap()) else image
