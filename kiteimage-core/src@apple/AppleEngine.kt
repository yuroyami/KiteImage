@file:OptIn(ExperimentalForeignApi::class)

package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kitecanvas.pixels.AlphaKind
import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kitecanvas.pixels.PixelLayout
import io.github.yuroyami.kiteimage.ByteSource
import io.github.yuroyami.kiteimage.DecodeSpec
import io.github.yuroyami.kiteimage.ImageEngine
import io.github.yuroyami.kiteimage.ImageFormat
import io.github.yuroyami.kiteimage.ImageInfo
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.PixelImage
import io.github.yuroyami.kiteimage.Support
import kotlin.math.max
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFArrayGetCount
import platform.CoreFoundation.CFArrayGetValueAtIndex
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextSetInterpolationQuality
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Big
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.CoreGraphics.kCGInterpolationHigh
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSNumber
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCopyTypeIdentifiers
import platform.ImageIO.CGImageSourceCreateThumbnailAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.CGImageSourceGetCount
import platform.ImageIO.CGImageSourceGetStatus
import platform.ImageIO.CGImageSourceRef
import platform.ImageIO.kCGImageStatusComplete
import platform.ImageIO.kCGImagePropertyHasAlpha
import platform.ImageIO.kCGImagePropertyOrientation
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth
import platform.ImageIO.kCGImageSourceCreateThumbnailFromImageAlways
import platform.ImageIO.kCGImageSourceCreateThumbnailWithTransform
import platform.ImageIO.kCGImageSourceThumbnailMaxPixelSize

/** The decoders of iOS and macOS. */
internal object AppleEngine : ImageEngine {
    override val name: String get() = "ImageIO"

    private val types = mapOf(
        ImageFormat.Jpeg to "public.jpeg", ImageFormat.Png to "public.png", ImageFormat.Gif to "com.compuserve.gif", ImageFormat.Bmp to "com.microsoft.bmp",
        ImageFormat.Tiff to "public.tiff", ImageFormat.WebP to "org.webmproject.webp", ImageFormat.Heic to "public.heic", ImageFormat.Avif to "public.avif",
        ImageFormat.JpegXl to "public.jpeg-xl", ImageFormat.Jpeg2000 to "public.jpeg-2000", ImageFormat.Ico to "com.microsoft.ico",
    )

    /** What this version of the system reads. */
    private val known: Set<String> by lazy {
        val list = CGImageSourceCopyTypeIdentifiers() ?: return@lazy emptySet()
        try {
            (0 until CFArrayGetCount(list)).mapNotNullTo(HashSet()) { i ->
                val text: CFStringRef? = CFArrayGetValueAtIndex(list, i)?.reinterpret()
                CFBridgingRelease(platform.CoreFoundation.CFRetain(text)) as? String
            }
        } finally {
            CFRelease(list)
        }
    }

    private fun reads(format: ImageFormat) = types[format] in known

    override suspend fun probe(bytes: ByteArray, format: ImageFormat): ImageInfo? {
        if (!reads(format)) return null
        return open(bytes) { source ->
            @Suppress("UNCHECKED_CAST")
            val facts = CFBridgingRelease(CGImageSourceCopyPropertiesAtIndex(source, 0u, null)) as? Map<Any?, *> ?: return@open null
            fun number(key: CFStringRef?) = (facts[CFBridgingRelease(platform.CoreFoundation.CFRetain(key))] as? NSNumber)?.intValue
            val width = number(kCGImagePropertyPixelWidth) ?: return@open null
            val height = number(kCGImagePropertyPixelHeight) ?: return@open null
            val orientation = number(kCGImagePropertyOrientation) ?: 1
            val isTurned = orientation in 5..8
            // The pages of a TIFF and the small copies in a HEIC are no animation.
            val frames = if (format == ImageFormat.Avif) CGImageSourceGetCount(source).toInt() else 1
            ImageInfo(format, if (isTurned) height else width, if (isTurned) width else height, frames, number(kCGImagePropertyHasAlpha) == 1, orientation = orientation)
        }
    }

    override fun support(info: ImageInfo): Support = if (reads(info.format)) Support.Still else Support.No

    override suspend fun decode(source: ByteSource, info: ImageInfo, spec: DecodeSpec): LoadedImage {
        val bytes = source.readAll()
        return open(bytes) { image ->
            require(spec.allowPartial || CGImageSourceGetStatus(image) == kCGImageStatusComplete) { "The file is cut off." }
            val target = spec.target
            val options = CFBridgingRetain(
                mapOf<Any?, Any?>(
                    CFBridgingRelease(platform.CoreFoundation.CFRetain(kCGImageSourceCreateThumbnailFromImageAlways)) to true,
                    CFBridgingRelease(platform.CoreFoundation.CFRetain(kCGImageSourceCreateThumbnailWithTransform)) to true,
                    CFBridgingRelease(platform.CoreFoundation.CFRetain(kCGImageSourceThumbnailMaxPixelSize)) to max(target.width, target.height),
                ),
            )
            val small = try {
                @Suppress("UNCHECKED_CAST")
                CGImageSourceCreateThumbnailAtIndex(image, 0u, options as CFDictionaryRef?)
            } finally {
                options?.let { CFRelease(it) }
            } ?: throw IllegalArgumentException("ImageIO cannot read this file.")
            try {
                PixelImage(info, draw(small, target.width, target.height, info.hasAlpha))
            } finally {
                CGImageRelease(small)
            }
        } ?: throw IllegalArgumentException("ImageIO cannot open this file.")
    }

    /** Draws into sRGB, which also makes the size exact. ImageIO can be one pixel off. */
    private fun draw(image: platform.CoreGraphics.CGImageRef, width: Int, height: Int, hasAlpha: Boolean): PixelBuffer {
        val pixels = ByteArray(4 * width * height)
        val space = CGColorSpaceCreateWithName(kCGColorSpaceSRGB)
        val alpha = if (hasAlpha) CGImageAlphaInfo.kCGImageAlphaPremultipliedLast else CGImageAlphaInfo.kCGImageAlphaNoneSkipLast
        try {
            pixels.usePinned { pinned ->
                val context = CGBitmapContextCreate(pinned.addressOf(0), width.convert(), height.convert(), 8u, (4 * width).convert(), space, alpha.value or kCGBitmapByteOrder32Big)
                    ?: throw IllegalStateException("CoreGraphics gives no context for ${width}x$height.")
                CGContextSetInterpolationQuality(context, kCGInterpolationHigh)
                CGContextDrawImage(context, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), image)
                CGContextRelease(context)
            }
        } finally {
            CGColorSpaceRelease(space)
        }
        return PixelBuffer.ofBytes(pixels, width, height, PixelLayout.RgbaBytes, if (hasAlpha) AlphaKind.Premultiplied else AlphaKind.Opaque)
    }

    private inline fun <T> open(bytes: ByteArray, use: (CGImageSourceRef) -> T): T? {
        if (bytes.isEmpty()) return null
        val data = bytes.usePinned { CFDataCreate(null, it.addressOf(0).reinterpret(), bytes.size.convert()) } ?: return null
        try {
            val source = CGImageSourceCreateWithData(data, null) ?: return null
            try { return use(source) } finally { CFRelease(source) }
        } finally {
            CFRelease(data)
        }
    }
}
