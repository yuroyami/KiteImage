package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kitecanvas.pixels.AlphaKind
import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kitecanvas.pixels.convertInto
import kotlin.math.max
import kotlin.math.roundToInt

/** A new array with one straight `0xAARRGGBB` value for each pixel, without gaps. */
internal fun PixelBuffer.toStraightInts(): IntArray {
    val out = IntArray(width * height)
    convertInto(PixelBuffer.ofInts(out, width, height, AlphaKind.Straight))
    return out
}

/** A copy whose longer side has at most [side] pixels. */
internal fun shrink(image: PixelBuffer, side: Int): PixelBuffer {
    val long = max(image.width, image.height)
    if (long <= side) return image
    val scale = side / long.toDouble()
    return resample(image, max(1, (image.width * scale).roundToInt()), max(1, (image.height * scale).roundToInt()))
}

/**
 * Scales by averaging every source pixel that a new pixel covers, so fine stripes become gray and not jagged.
 * Making a picture larger takes the nearest pixels.
 */
internal fun resample(image: PixelBuffer, width: Int, height: Int): PixelBuffer {
    if (image.width == width && image.height == height) return image
    val source = IntArray(image.width * image.height)
    image.convertInto(PixelBuffer.ofInts(source, image.width, image.height, AlphaKind.Premultiplied))
    val columns = Weights(image.width, width)
    val rows = Weights(image.height, height)
    // First the columns of each row, as four channels, then the rows.
    val middle = FloatArray(width * image.height * 4)
    for (y in 0 until image.height) for (x in 0 until width) {
        var a = 0f; var r = 0f; var g = 0f; var b = 0f
        for (i in columns.first[x]..columns.last[x]) {
            val w = columns.weight(x, i)
            val p = source[y * image.width + i]
            a += (p ushr 24) * w; r += (p shr 16 and 0xFF) * w; g += (p shr 8 and 0xFF) * w; b += (p and 0xFF) * w
        }
        val at = (y * width + x) * 4
        middle[at] = a; middle[at + 1] = r; middle[at + 2] = g; middle[at + 3] = b
    }
    val out = IntArray(width * height)
    for (y in 0 until height) for (x in 0 until width) {
        var a = 0f; var r = 0f; var g = 0f; var b = 0f
        for (i in rows.first[y]..rows.last[y]) {
            val w = rows.weight(y, i)
            val at = (i * width + x) * 4
            a += middle[at] * w; r += middle[at + 1] * w; g += middle[at + 2] * w; b += middle[at + 3] * w
        }
        fun c(v: Float) = v.roundToInt().coerceIn(0, 255)
        out[y * width + x] = (c(a) shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)
    }
    return PixelBuffer.ofInts(out, width, height, if (image.alphaKind == AlphaKind.Opaque) AlphaKind.Opaque else AlphaKind.Premultiplied)
}

/** Which source pixels one new pixel covers, and how much of each. */
private class Weights(private val from: Int, to: Int) {
    private val step = from / to.toDouble()
    val first = IntArray(to) { (it * step + 1e-9).toInt().coerceAtMost(from - 1) }
    val last = IntArray(to) { ((it + 1) * step - 1e-9).toInt().coerceIn(first[it], from - 1) }

    fun weight(target: Int, source: Int): Float {
        if (step <= 1) return if (source == first[target]) 1f else 0f
        val start = target * step
        return ((minOf(source + 1.0, start + step) - maxOf(source.toDouble(), start)) / step).toFloat()
    }
}

/** Turns stored pixels upright. [orientation] is the value of the EXIF tag. */
internal fun upright(image: PixelBuffer, orientation: Int): PixelBuffer {
    if (orientation !in 2..8) return image
    val w = image.width
    val h = image.height
    val source = image.toStraightInts()
    val turned = orientation >= 5
    val outW = if (turned) h else w
    val out = IntArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
        val nx: Int
        val ny: Int
        when (orientation) {
            2 -> { nx = w - 1 - x; ny = y }
            3 -> { nx = w - 1 - x; ny = h - 1 - y }
            4 -> { nx = x; ny = h - 1 - y }
            5 -> { nx = y; ny = x }
            6 -> { nx = h - 1 - y; ny = x }
            7 -> { nx = h - 1 - y; ny = w - 1 - x }
            else -> { nx = y; ny = w - 1 - x }
        }
        out[ny * outW + nx] = source[y * w + x]
    }
    return PixelBuffer.ofInts(out, outW, if (turned) w else h, if (image.alphaKind == AlphaKind.Opaque) AlphaKind.Opaque else AlphaKind.Straight)
}
