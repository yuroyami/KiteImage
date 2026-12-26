package io.github.yuroyami.kiteimage.compose

import androidx.compose.ui.graphics.ImageBitmap
import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kitecanvas.pixels.compose.toImageBitmap
import io.github.yuroyami.kitecanvas.pixels.compose.toPixelBuffer
import io.github.yuroyami.kiteimage.AnimatedImage
import io.github.yuroyami.kiteimage.ImageInfo
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.PixelImage
import io.github.yuroyami.kiteimage.RasterImage

/** A picture that Compose draws without a copy. */
public class BitmapPicture(override val info: ImageInfo, public val bitmap: ImageBitmap) : RasterImage {
    override val width: Int get() = bitmap.width
    override val height: Int get() = bitmap.height
    override val byteSize: Long get() = 4L * width * height
    override suspend fun toPixels(): PixelBuffer = bitmap.toPixelBuffer()
}

/** The picture as an [ImageBitmap], without a copy where that is possible. An animation gives its first frame. */
public suspend fun LoadedImage.toImageBitmap(): ImageBitmap = bitmapNow() ?: (first() ?: throw IllegalArgumentException("${this::class.simpleName} has no pixels.")).toPixels().toImageBitmap()

private fun LoadedImage.first(): RasterImage? = this as? RasterImage ?: (this as? AnimatedImage)?.frame(0)

/** The bitmap without waiting. Pictures of a loader have one already. Small ones, such as blurred previews, are copied. */
internal fun LoadedImage.bitmapNow(): ImageBitmap? = when (val image = first()) {
    null -> null
    is BitmapPicture -> image.bitmap
    is PixelImage -> image.pixels.toImageBitmap()
    else -> platformBitmap(image)
}

/** The bitmap of a picture type of the platform. */
internal expect fun platformBitmap(image: RasterImage): ImageBitmap?
