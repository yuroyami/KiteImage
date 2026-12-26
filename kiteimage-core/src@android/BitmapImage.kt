package io.github.yuroyami.kiteimage

import android.content.Context
import android.graphics.Bitmap
import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kitecanvas.pixels.toPixelBuffer
import io.github.yuroyami.kiteimage.internal.AppContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A picture as an Android [Bitmap]. Do not recycle or change the bitmap, because other views can show it too. */
public class BitmapImage(override val info: ImageInfo, public val bitmap: Bitmap) : RasterImage {
    override val width: Int get() = bitmap.width
    override val height: Int get() = bitmap.height
    override val byteSize: Long = bitmap.allocationByteCount.toLong()
    override suspend fun toPixels(): PixelBuffer = withContext(Dispatchers.Default) { bitmap.toPixelBuffer() }
}

/** Sets up the default loader with the context of the app. Call it in `Application.onCreate`. */
public fun ImageLoader.Companion.configure(context: Context, block: ImageLoaderBuilder.() -> Unit = {}) {
    AppContext.give(context)
    configure(block)
}
