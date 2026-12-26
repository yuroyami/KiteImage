package io.github.yuroyami.kiteimage.codecs

import io.github.yuroyami.imagekodec.ColorTarget
import io.github.yuroyami.imagekodec.ImageKodec
import io.github.yuroyami.imagekodec.KiteBitmap
import io.github.yuroyami.imagekodec.UnsupportedImageException
import io.github.yuroyami.kitecanvas.pixels.AlphaKind
import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kiteimage.ByteSource
import io.github.yuroyami.kiteimage.DecodeSpec
import io.github.yuroyami.kiteimage.FrameAnimation
import io.github.yuroyami.kiteimage.ImageEngine
import io.github.yuroyami.kiteimage.ImageFormat
import io.github.yuroyami.kiteimage.ImageInfo
import io.github.yuroyami.kiteimage.ImageLoaderBuilder
import io.github.yuroyami.kiteimage.InternalKiteImageApi
import io.github.yuroyami.kiteimage.KiteImageModule
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.PixelImage
import io.github.yuroyami.kiteimage.PixelTools
import io.github.yuroyami.kiteimage.Repeat
import io.github.yuroyami.kiteimage.Support
import kotlin.time.Duration.Companion.milliseconds

/**
 * The decoders of [ImageKodec](https://github.com/yuroyami/ImageKodec): the same pixels on every platform, in plain
 * Kotlin. The loader uses them for animations, for formats that the platform does not read, and as the second try for a
 * file that the platform refuses.
 *
 * An app does not have to add this engine. The artifact registers itself.
 */
public object ImageKodecEngine : ImageEngine {
    override val name: String get() = "ImageKodec"
    override val isMemorySafe: Boolean get() = true

    override suspend fun probe(bytes: ByteArray, format: ImageFormat): ImageInfo? {
        val info = ImageKodec.probeOrNull(bytes) ?: return if (format in READS) ImageKodec.probe(bytes).toInfo(format) else null
        if (!info.isDecodable) {
            // HEIC needs another artifact, and the error of the loader names it.
            if (format == ImageFormat.Heic) return null
            throw UnsupportedImageException(info.unsupportedReason ?: "This kind of ${format.name} is not supported.")
        }
        return info.toInfo(format)
    }

    private fun io.github.yuroyami.imagekodec.ImageInfo.toInfo(format: ImageFormat) =
        ImageInfo(format, displayWidth, displayHeight, frameCount, hasAlpha, bitDepth, orientation.exifValue)

    override fun support(info: ImageInfo): Support = when {
        info.format !in READS && info.format != ImageFormat.Heic -> Support.No
        info.isAnimated || info.format !in COMMON -> Support.Full
        else -> Support.IfNobodyElse
    }

    override suspend fun decode(source: ByteSource, info: ImageInfo, spec: DecodeSpec): LoadedImage {
        val bytes = source.readAll()
        val check = { spec.checkNeeded() }
        if (spec.animate) {
            val size = spec.frameSize(info.frameCount)
            val animation = ImageKodec.decodeAnimationDownscaledTo(bytes, size.width, size.height, applyOrientation = true, colorTarget = ColorTarget.Srgb(), cancellationCheck = check)
            // A damaged animation can hold a single frame.
            if (animation.frames.size == 1) return animation.frames[0].bitmap.toImage(info)
            val repeat = if (animation.loopCount == 0L) Repeat.Forever else Repeat.Times(animation.loopCount.coerceIn(1, Int.MAX_VALUE.toLong()).toInt())
            return FrameAnimation(info, animation.frames.map { it.bitmap.toImage(info) }, animation.frames.map { it.delayMillis.milliseconds }, repeat)
        }
        if (spec.allowPartial) {
            val stored = ImageKodec.decodePartial(bytes, check).bitmap.toPixels(info)
            return PixelImage(info, PixelTools.resample(PixelTools.upright(stored, info.orientation), spec.target.width, spec.target.height))
        }
        return ImageKodec.decodeDownscaledTo(bytes, spec.target.width, spec.target.height, applyOrientation = true, colorTarget = ColorTarget.Srgb(), cancellationCheck = check).toImage(info)
    }

    private fun KiteBitmap.toPixels(info: ImageInfo) = PixelBuffer.ofInts(argb, width, height, if (info.hasAlpha || info.isAnimated) AlphaKind.Straight else AlphaKind.Opaque)
    private fun KiteBitmap.toImage(info: ImageInfo) = PixelImage(info, toPixels(info))

    /** The formats that platforms read too, faster than plain Kotlin. */
    private val COMMON = setOf(ImageFormat.Jpeg, ImageFormat.Png, ImageFormat.WebP, ImageFormat.Gif, ImageFormat.Bmp)
    private val READS = COMMON + setOf(ImageFormat.Avif, ImageFormat.JpegXl, ImageFormat.Tiff, ImageFormat.Jpeg2000, ImageFormat.JpegXr)
}

/** Adds [ImageKodecEngine] to every new loader. The platform finds it by itself. */
@InternalKiteImageApi
public class CodecsModule : KiteImageModule {
    override fun ImageLoaderBuilder.install() { decoders { add(ImageKodecEngine) } }
}
