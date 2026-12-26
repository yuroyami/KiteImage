package io.github.yuroyami.kiteimage.internal

import android.annotation.TargetApi
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import io.github.yuroyami.kiteimage.BitmapImage
import io.github.yuroyami.kiteimage.ByteSource
import io.github.yuroyami.kiteimage.DecodeSpec
import io.github.yuroyami.kiteimage.ImageEngine
import io.github.yuroyami.kiteimage.ImageFormat
import io.github.yuroyami.kiteimage.ImageInfo
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.Support
import java.nio.ByteBuffer

/** The decoders of Android. */
internal object AndroidEngine : ImageEngine {
    override val name: String get() = "Android"

    private fun reads(format: ImageFormat) = when (format) {
        ImageFormat.Jpeg, ImageFormat.Png, ImageFormat.WebP, ImageFormat.Gif, ImageFormat.Bmp -> true
        ImageFormat.Heic -> Build.VERSION.SDK_INT >= 28
        ImageFormat.Avif -> Build.VERSION.SDK_INT >= 31
        else -> false
    }

    override suspend fun probe(bytes: ByteArray, format: ImageFormat): ImageInfo? {
        if (!reads(format)) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        return if (bounds.outWidth > 0 && bounds.outHeight > 0) ImageInfo(format, bounds.outWidth, bounds.outHeight, hasAlpha = true) else null
    }

    override fun support(info: ImageInfo): Support = if (reads(info.format)) Support.Still else Support.No

    override suspend fun decode(source: ByteSource, info: ImageInfo, spec: DecodeSpec): LoadedImage {
        val bytes = source.readAll()
        // ImageDecoder of Android 9 has faults with some files. It turns only JPEG files upright in all versions.
        val isModern = Build.VERSION.SDK_INT >= 29 && (info.orientation == 1 || info.format == ImageFormat.Jpeg)
        val bitmap = if (isModern) modern(bytes, spec) else classic(bytes, info, spec)
        if (!info.hasAlpha) bitmap.setHasAlpha(false)
        bitmap.prepareToDraw()
        return BitmapImage(info, bitmap)
    }

    @TargetApi(29)
    private fun modern(bytes: ByteArray, spec: DecodeSpec): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, _, _ ->
            decoder.setTargetSize(spec.target.width, spec.target.height)
            // Pixels in graphics memory cannot be read back by transforms.
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
            decoder.setOnPartialImageListener { spec.allowPartial }
        }

    private fun classic(bytes: ByteArray, info: ImageInfo, spec: DecodeSpec): Bitmap {
        val isTurned = info.orientation in 5..8
        val storedWidth = if (isTurned) info.height else info.width
        val neededWidth = if (isTurned) spec.target.height else spec.target.width
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (storedWidth / (inSampleSize * 2) >= neededWidth) inSampleSize *= 2
            if (Build.VERSION.SDK_INT >= 26) inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
        }
        val stored = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: throw IllegalArgumentException("Android cannot read this file.")
        spec.checkNeeded()
        if (info.orientation == 1 && stored.width == spec.target.width && stored.height == spec.target.height) return stored
        val result = Bitmap.createBitmap(spec.target.width, spec.target.height, Bitmap.Config.ARGB_8888)
        val matrix = Matrix()
        val w = stored.width.toFloat()
        val h = stored.height.toFloat()
        when (info.orientation) {
            2 -> matrix.setValues(floatArrayOf(-1f, 0f, w, 0f, 1f, 0f, 0f, 0f, 1f))
            3 -> matrix.setValues(floatArrayOf(-1f, 0f, w, 0f, -1f, h, 0f, 0f, 1f))
            4 -> matrix.setValues(floatArrayOf(1f, 0f, 0f, 0f, -1f, h, 0f, 0f, 1f))
            5 -> matrix.setValues(floatArrayOf(0f, 1f, 0f, 1f, 0f, 0f, 0f, 0f, 1f))
            6 -> matrix.setValues(floatArrayOf(0f, -1f, h, 1f, 0f, 0f, 0f, 0f, 1f))
            7 -> matrix.setValues(floatArrayOf(0f, -1f, h, -1f, 0f, w, 0f, 0f, 1f))
            8 -> matrix.setValues(floatArrayOf(0f, 1f, 0f, -1f, 0f, w, 0f, 0f, 1f))
        }
        matrix.postScale(result.width / (if (isTurned) h else w), result.height / (if (isTurned) w else h))
        Canvas(result).drawBitmap(stored, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        stored.recycle()
        return result
    }
}
