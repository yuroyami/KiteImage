package io.github.yuroyami.kiteimage

import io.github.yuroyami.kiteimage.internal.sniffFormat

/** A picture format. Two formats with the same [mimeType] are equal. */
public class ImageFormat(public val name: String, public val mimeType: String) {
    override fun equals(other: Any?): Boolean = other is ImageFormat && other.mimeType == mimeType
    override fun hashCode(): Int = mimeType.hashCode()
    override fun toString(): String = name

    public companion object {
        public val Jpeg: ImageFormat = ImageFormat("JPEG", "image/jpeg")
        public val Png: ImageFormat = ImageFormat("PNG", "image/png")
        public val WebP: ImageFormat = ImageFormat("WebP", "image/webp")
        public val Gif: ImageFormat = ImageFormat("GIF", "image/gif")
        public val Bmp: ImageFormat = ImageFormat("BMP", "image/bmp")
        public val Avif: ImageFormat = ImageFormat("AVIF", "image/avif")
        public val Heic: ImageFormat = ImageFormat("HEIC", "image/heic")
        public val JpegXl: ImageFormat = ImageFormat("JPEG XL", "image/jxl")
        public val Tiff: ImageFormat = ImageFormat("TIFF", "image/tiff")
        public val Jpeg2000: ImageFormat = ImageFormat("JPEG 2000", "image/jp2")
        public val JpegXr: ImageFormat = ImageFormat("JPEG XR", "image/vnd.ms-photo")
        public val Ico: ImageFormat = ImageFormat("ICO", "image/x-icon")

        /** Finds the format from the first bytes. 32 bytes are enough. */
        public fun sniff(bytes: ByteArray): ImageFormat? = sniffFormat(bytes)
    }
}

/** Facts about an original, read from its header before anything is decoded. */
public class ImageInfo(
    public val format: ImageFormat,
    /** Width of the original, after the rotation of the camera is applied. */
    public val width: Int,
    public val height: Int,
    public val frameCount: Int = 1,
    public val hasAlpha: Boolean = false,
    public val bitsPerChannel: Int = 8,
    /** How the pixels are stored: a value of the EXIF tag, from 1 (upright) to 8. */
    public val orientation: Int = 1,
) {
    public val isAnimated: Boolean get() = frameCount > 1
    public val size: PixelSize get() = PixelSize(width, height)

    override fun toString(): String =
        "$format ${width}x$height" + (if (isAnimated) ", $frameCount frames" else "") + (if (hasAlpha) ", alpha" else "")
}
