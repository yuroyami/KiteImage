package io.github.yuroyami.kiteimage

import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kiteimage.internal.shrink
import io.github.yuroyami.kiteimage.internal.toStraightInts
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Blurs a picture. [radius] is in pixels of the decoded picture. Three box blurs come close to a Gaussian blur. */
public class Blur(public val radius: Int) : ImageTransform() {
    init { require(radius >= 0) { "The radius must not be negative, but is $radius." } }

    override val key: String get() = "blur/$radius"
    override val sizeIndependent: Boolean get() = true

    override fun PixelScope.transform() {
        val box = (radius / 1.7).roundToInt().coerceAtMost(max(width, height))
        if (box < 1) return
        // Colours are weighted with their alpha, or transparent pixels would darken the edges.
        val channels = Array(4) { FloatArray(pixels.size) }
        for (i in pixels.indices) {
            val p = pixels[i]
            val a = (p ushr 24) / 255f
            channels[0][i] = (p ushr 24).toFloat()
            channels[1][i] = (p shr 16 and 0xFF) * a
            channels[2][i] = (p shr 8 and 0xFF) * a
            channels[3][i] = (p and 0xFF) * a
        }
        val line = FloatArray(max(width, height))
        for (channel in channels) repeat(3) {
            checkActive()
            for (y in 0 until height) boxLine(channel, line, y * width, 1, width, box)
            for (x in 0 until width) boxLine(channel, line, x, width, height, box)
        }
        for (i in pixels.indices) {
            val a = channels[0][i]
            val back = if (a > 0f) 255f / a else 0f
            fun c(n: Int) = (channels[n][i] * back).roundToInt().coerceIn(0, 255)
            pixels[i] = (a.roundToInt().coerceIn(0, 255) shl 24) or (c(1) shl 16) or (c(2) shl 8) or c(3)
        }
    }

    private fun boxLine(data: FloatArray, line: FloatArray, start: Int, step: Int, count: Int, radius: Int) {
        for (i in 0 until count) line[i] = data[start + i * step]
        // The pixels at the edge are repeated outwards.
        var sum = line[0] * radius
        for (i in 0..radius) sum += line[min(i, count - 1)]
        val size = 2 * radius + 1
        for (i in 0 until count) {
            data[start + i * step] = sum / size
            sum += line[min(i + radius + 1, count - 1)] - line[max(i - radius, 0)]
        }
    }
}

/** Removes the colours. */
public object Grayscale : ImageTransform() {
    override val key: String get() = "grayscale"
    override val sizeIndependent: Boolean get() = true
    override fun PixelScope.transform() {
        for (i in pixels.indices) {
            val p = pixels[i]
            val y = ((p shr 16 and 0xFF) * 54 + (p shr 8 and 0xFF) * 183 + (p and 0xFF) * 19) shr 8
            pixels[i] = (p and 0xFF000000.toInt()) or (y shl 16) or (y shl 8) or y
        }
    }
}

/** The main colours of a picture, as `0xAARRGGBB`: `loader.execute(request.copy { analyze(Palette) })[Palette]`. */
public class Palette internal constructor(
    /** The colour that covers the most area. */
    public val dominant: Int,
    /** The most lively colour that covers a visible area. */
    public val accent: Int,
    /** Black or white, whichever is easier to read on [dominant]. */
    public val onDominant: Int,
) {
    public companion object : ImageAnalyzer<Palette> {
        override val key: String get() = "palette"

        override suspend fun analyze(image: PixelBuffer): Palette {
            val pixels = shrink(image, 100).toStraightInts()
            // Buckets of 16 steps for each channel: count, red, green, blue.
            val buckets = HashMap<Int, IntArray>()
            for (p in pixels) {
                if (p ushr 24 < 128) continue
                val r = p shr 16 and 0xFF
                val g = p shr 8 and 0xFF
                val b = p and 0xFF
                val bucket = buckets.getOrPut((r shr 4 shl 8) or (g shr 4 shl 4) or (b shr 4)) { IntArray(4) }
                bucket[0]++; bucket[1] += r; bucket[2] += g; bucket[3] += b
            }
            if (buckets.isEmpty()) return Palette(0, 0, BLACK)
            fun colour(b: IntArray) = (0xFF shl 24) or (b[1] / b[0] shl 16) or (b[2] / b[0] shl 8) or (b[3] / b[0])
            fun saturation(c: Int): Double {
                val high = max(c shr 16 and 0xFF, max(c shr 8 and 0xFF, c and 0xFF))
                val low = min(c shr 16 and 0xFF, min(c shr 8 and 0xFF, c and 0xFF))
                return if (high == 0) 0.0 else (high - low) / 255.0
            }
            val dominant = colour(buckets.values.maxBy { it[0] })
            val accent = colour(buckets.values.maxBy { sqrt(it[0].toDouble()) * (0.02 + saturation(colour(it))) })
            return Palette(dominant, accent, if (luminance(dominant) > 0.179) BLACK else WHITE)
        }

        private const val BLACK = 0xFF000000.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()

        private fun luminance(c: Int): Double {
            fun linear(v: Int): Double = (v / 255.0).let { if (it <= 0.04045) it / 12.92 else kotlin.math.exp(2.4 * kotlin.math.ln((it + 0.055) / 1.055)) }
            return 0.2126 * linear(c shr 16 and 0xFF) + 0.7152 * linear(c shr 8 and 0xFF) + 0.0722 * linear(c and 0xFF)
        }
    }
}
