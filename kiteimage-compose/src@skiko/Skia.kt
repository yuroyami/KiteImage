package io.github.yuroyami.kiteimage.compose

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import io.github.yuroyami.kitecanvas.pixels.compose.toImageBitmap
import io.github.yuroyami.kiteimage.ByteSource
import io.github.yuroyami.kiteimage.DecodeSpec
import io.github.yuroyami.kiteimage.ImageEngine
import io.github.yuroyami.kiteimage.ImageFormat
import io.github.yuroyami.kiteimage.ImageInfo
import io.github.yuroyami.kiteimage.ImageLoaderBuilder
import io.github.yuroyami.kiteimage.InternalKiteImageApi
import io.github.yuroyami.kiteimage.KiteImageModule
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.PixelSize
import io.github.yuroyami.kiteimage.RasterImage
import io.github.yuroyami.kiteimage.Support
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Codec
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.impl.use

/** The decoders of Skia, the library that Compose draws with outside of Android. */
public object SkiaEngine : ImageEngine {
    private val formats = setOf(ImageFormat.Jpeg, ImageFormat.Png, ImageFormat.WebP, ImageFormat.Gif, ImageFormat.Bmp)
    override val name: String get() = "Skia"
    override fun support(info: ImageInfo): Support = if (info.format in formats) Support.Still else Support.No

    override suspend fun decode(source: ByteSource, info: ImageInfo, spec: DecodeSpec): LoadedImage {
        val bytes = source.readAll()
        spec.checkNeeded()
        return Data.makeFromBytes(bytes).use { data -> Codec.makeFromData(data).use { it.readPixels() } }.use { stored ->
            spec.checkNeeded()
            BitmapPicture(info, draw(stored, info, spec.target))
        }
    }

    /** Draws the stored pixels upright, in sRGB and in the needed size. */
    private fun draw(stored: Bitmap, info: ImageInfo, target: PixelSize): ImageBitmap {
        val result = Bitmap()
        result.allocPixels(org.jetbrains.skia.ImageInfo(target.width, target.height, ColorType.N32, if (info.hasAlpha) ColorAlphaType.PREMUL else ColorAlphaType.OPAQUE, ColorSpace.sRGB))
        stored.setImmutable()
        val width = stored.width.toFloat()
        val height = stored.height.toFloat()
        Image.makeFromBitmap(stored).use { image ->
            Canvas(result).use { canvas ->
                val isTurned = info.orientation in 5..8
                canvas.scale(target.width / (if (isTurned) height else width), target.height / (if (isTurned) width else height))
                turn(info.orientation, width, height)?.let(canvas::concat)
                val area = Rect.makeWH(width, height)
                canvas.drawImageRect(image, area, area, FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true)
            }
        }
        // Compose copies a bitmap for each frame while it can still change.
        result.setImmutable()
        return result.asComposeImageBitmap()
    }

    /** From stored to upright, for each value of the EXIF tag. */
    private fun turn(orientation: Int, w: Float, h: Float): Matrix33? = when (orientation) {
        2 -> Matrix33(-1f, 0f, w, 0f, 1f, 0f, 0f, 0f, 1f)
        3 -> Matrix33(-1f, 0f, w, 0f, -1f, h, 0f, 0f, 1f)
        4 -> Matrix33(1f, 0f, 0f, 0f, -1f, h, 0f, 0f, 1f)
        5 -> Matrix33(0f, 1f, 0f, 1f, 0f, 0f, 0f, 0f, 1f)
        6 -> Matrix33(0f, -1f, h, 1f, 0f, 0f, 0f, 0f, 1f)
        7 -> Matrix33(0f, -1f, h, -1f, 0f, w, 0f, 0f, 1f)
        8 -> Matrix33(0f, 1f, 0f, -1f, 0f, w, 0f, 0f, 1f)
        else -> null
    }
}

/** Adds [SkiaEngine] and turns every picture into a bitmap of Skia, while it is still in the background. */
@InternalKiteImageApi
public class SkiaModule : KiteImageModule {
    override fun ImageLoaderBuilder.install() {
        decoders { add(SkiaEngine) }
        finish = { image: RasterImage -> image as? BitmapPicture ?: BitmapPicture(image.info, image.toPixels().toImageBitmap()) }
    }
}

internal actual fun platformBitmap(image: RasterImage): ImageBitmap? = null
