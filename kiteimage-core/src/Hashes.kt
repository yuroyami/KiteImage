package io.github.yuroyami.kiteimage

import io.github.yuroyami.kitecanvas.pixels.AlphaKind
import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kiteimage.internal.shrink
import io.github.yuroyami.kiteimage.internal.toStraightInts
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * A blurred preview of a picture in about 25 bytes, in the [ThumbHash format](https://evanw.github.io/thumbhash/).
 * As an analyzer it makes the hash, and [decode] turns a hash into a small picture.
 */
public object ThumbHash : ImageAnalyzer<ByteArray> {
    override val key: String get() = "thumbhash"

    override suspend fun analyze(image: PixelBuffer): ByteArray = encode(image)

    public fun encode(image: PixelBuffer): ByteArray {
        val small = shrink(image, 100)
        val w = small.width
        val h = small.height
        val pixels = small.toStraightInts()
        var avgR = 0.0; var avgG = 0.0; var avgB = 0.0; var avgA = 0.0
        for (p in pixels) {
            val alpha = (p ushr 24) / 255.0
            avgR += alpha / 255.0 * (p shr 16 and 0xFF)
            avgG += alpha / 255.0 * (p shr 8 and 0xFF)
            avgB += alpha / 255.0 * (p and 0xFF)
            avgA += alpha
        }
        if (avgA > 0) { avgR /= avgA; avgG /= avgA; avgB /= avgA }
        val hasAlpha = avgA < w * h - 1e-6
        val limit = if (hasAlpha) 5 else 7
        val lx = max(1, (limit * w / max(w, h).toDouble()).roundToInt())
        val ly = max(1, (limit * h / max(w, h).toDouble()).roundToInt())
        val l = DoubleArray(w * h); val pc = DoubleArray(w * h); val q = DoubleArray(w * h); val a = DoubleArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            val alpha = (c ushr 24) / 255.0
            val r = avgR * (1 - alpha) + alpha / 255.0 * (c shr 16 and 0xFF)
            val g = avgG * (1 - alpha) + alpha / 255.0 * (c shr 8 and 0xFF)
            val b = avgB * (1 - alpha) + alpha / 255.0 * (c and 0xFF)
            l[i] = (r + g + b) / 3
            pc[i] = (r + g) / 2 - b
            q[i] = r - g
            a[i] = alpha
        }

        class Channel(data: DoubleArray, nx: Int, ny: Int) {
            var dc = 0.0
            var scale = 0.0
            val ac = mutableListOf<Double>()

            init {
                val fx = DoubleArray(w)
                for (cy in 0 until ny) {
                    var cx = 0
                    while (cx * ny < nx * (ny - cy)) {
                        var f = 0.0
                        for (x in 0 until w) fx[x] = cos(PI / w * cx * (x + 0.5))
                        for (y in 0 until h) {
                            val fy = cos(PI / h * cy * (y + 0.5))
                            for (x in 0 until w) f += data[x + y * w] * fx[x] * fy
                        }
                        f /= w * h
                        if (cx > 0 || cy > 0) { ac += f; scale = max(scale, abs(f)) } else dc = f
                        cx++
                    }
                }
                if (scale > 0) for (i in ac.indices) ac[i] = 0.5 + 0.5 / scale * ac[i]
            }
        }

        val lc = Channel(l, max(3, lx), max(3, ly))
        val pcc = Channel(pc, 3, 3)
        val qc = Channel(q, 3, 3)
        val alphaChannel = if (hasAlpha) Channel(a, 5, 5) else null
        val landscape = w > h
        val header24 = (63 * lc.dc).roundToInt() or ((31.5 + 31.5 * pcc.dc).roundToInt() shl 6) or
            ((31.5 + 31.5 * qc.dc).roundToInt() shl 12) or ((31 * lc.scale).roundToInt() shl 18) or (if (hasAlpha) 1 shl 23 else 0)
        val header16 = (if (landscape) ly else lx) or ((63 * pcc.scale).roundToInt() shl 3) or
            ((63 * qc.scale).roundToInt() shl 9) or (if (landscape) 1 shl 15 else 0)
        val head = mutableListOf(header24 and 255, header24 shr 8 and 255, header24 shr 16, header16 and 255, header16 shr 8)
        alphaChannel?.let { head += (15 * it.dc).roundToInt() or ((15 * it.scale).roundToInt() shl 4) }
        val waves = lc.ac + pcc.ac + qc.ac + (alphaChannel?.ac ?: emptyList())
        val out = IntArray(head.size + (waves.size + 1) / 2) { head.getOrElse(it) { 0 } }
        waves.forEachIndexed { i, f -> out[head.size + (i shr 1)] = out[head.size + (i shr 1)] or ((15 * f).roundToInt() shl ((i and 1) shl 2)) }
        return ByteArray(out.size) { out[it].toByte() }
    }

    /** Width divided by height, or `null` when [hash] is no ThumbHash. */
    public fun aspectRatio(hash: ByteArray): Float? {
        if (hash.size < 5) return null
        val alpha = hash[2].toInt() and 0x80 != 0
        val landscape = hash[4].toInt() and 0x80 != 0
        val short = (hash[3].toInt() and 7).coerceAtLeast(1)
        val long = if (alpha) 5 else 7
        return if (landscape) long / short.toFloat() else short / long.toFloat()
    }

    /** A picture of at most 32 x 32 pixels, or `null` when [hash] is no ThumbHash. */
    public fun decode(hash: ByteArray): PixelBuffer? {
        fun u(i: Int) = hash[i].toInt() and 0xFF
        val ratio = aspectRatio(hash) ?: return null
        val header24 = u(0) or (u(1) shl 8) or (u(2) shl 16)
        val header16 = u(3) or (u(4) shl 8)
        val hasAlpha = header24 shr 23 != 0
        val landscape = header16 shr 15 != 0
        val lx = max(3, if (landscape) (if (hasAlpha) 5 else 7) else header16 and 7)
        val ly = max(3, if (landscape) header16 and 7 else (if (hasAlpha) 5 else 7))
        fun waves(nx: Int, ny: Int) = (0 until ny).sumOf { cy -> (0 until nx).count { it * ny < nx * (ny - cy) } } - 1
        val start = if (hasAlpha) 6 else 5
        val total = waves(lx, ly) + 2 * waves(3, 3) + if (hasAlpha) waves(5, 5) else 0
        if (hash.size < start + (total + 1) / 2) return null
        var index = 0
        fun channel(nx: Int, ny: Int, scale: Double) = DoubleArray(waves(nx, ny)) {
            val nibble = u(start + (index shr 1)) shr ((index and 1) shl 2) and 15
            index++
            (nibble / 7.5 - 1) * scale
        }
        val lDc = (header24 and 63) / 63.0
        val pDc = (header24 shr 6 and 63) / 31.5 - 1
        val qDc = (header24 shr 12 and 63) / 31.5 - 1
        val lAc = channel(lx, ly, (header24 shr 18 and 31) / 31.0)
        val pAc = channel(3, 3, (header16 shr 3 and 63) / 63.0 * 1.25)
        val qAc = channel(3, 3, (header16 shr 9 and 63) / 63.0 * 1.25)
        val aDc = if (hasAlpha) (u(5) and 15) / 15.0 else 1.0
        val aAc = if (hasAlpha) channel(5, 5, (u(5) shr 4) / 15.0) else DoubleArray(0)

        val w = max(1, (if (ratio > 1) 32f else 32 * ratio).roundToInt())
        val h = max(1, (if (ratio > 1) 32 / ratio else 32f).roundToInt())
        val fx = DoubleArray(8)
        val fy = DoubleArray(8)
        fun sum(ac: DoubleArray, nx: Int, ny: Int): Double {
            var s = 0.0
            var j = 0
            for (cy in 0 until ny) {
                var cx = if (cy > 0) 0 else 1
                while (cx * ny < nx * (ny - cy)) { s += ac[j++] * fx[cx] * fy[cy] * 2; cx++ }
            }
            return s
        }
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            for (c in 0 until 8) { fx[c] = cos(PI / w * (x + 0.5) * c); fy[c] = cos(PI / h * (y + 0.5) * c) }
            val l = lDc + sum(lAc, lx, ly)
            val p = pDc + sum(pAc, 3, 3)
            val q = qDc + sum(qAc, 3, 3)
            val a = if (hasAlpha) aDc + sum(aAc, 5, 5) else 1.0
            val b = l - 2.0 / 3.0 * p
            val r = (3 * l - b + q) / 2
            fun c(v: Double) = (v.coerceIn(0.0, 1.0) * 255).roundToInt()
            out[y * w + x] = (c(a) shl 24) or (c(r) shl 16) or (c(r - q) shl 8) or c(b)
        }
        return PixelBuffer.ofInts(out, w, h, AlphaKind.Straight)
    }
}

/** Reads hashes in the [BlurHash format](https://github.com/woltapp/blurhash), which some servers send. */
public object BlurHash {
    private const val DIGITS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz#$%*+,-.:;=?@[]^_{|}~"

    /** A small picture of [width] x [height] pixels, or `null` when [hash] is no BlurHash. */
    public fun decode(hash: String, width: Int = 32, height: Int = 32): PixelBuffer? {
        fun number(from: Int, to: Int) = hash.substring(from, to).fold(0) { sum, c -> sum * 83 + DIGITS.indexOf(c) }
        if (hash.length < 6 || hash.any { it !in DIGITS }) return null
        val nx = number(0, 1) % 9 + 1
        val ny = number(0, 1) / 9 + 1
        if (hash.length != 4 + 2 * nx * ny) return null
        fun linear(v: Int): Double = (v / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        fun encoded(v: Double): Int = v.coerceIn(0.0, 1.0).let { ((if (it <= 0.0031308) it * 12.92 else 1.055 * it.pow(1 / 2.4) - 0.055) * 255).roundToInt() }
        fun squared(v: Double) = if (v < 0) -(v * v) else v * v
        val strongest = (number(1, 2) + 1) / 166.0
        val colours = Array(nx * ny) { i ->
            if (i == 0) {
                val v = number(2, 6)
                doubleArrayOf(linear(v shr 16 and 255), linear(v shr 8 and 255), linear(v and 255))
            } else {
                val v = number(4 + i * 2, 6 + i * 2)
                doubleArrayOf(squared((v / 361 - 9) / 9.0) * strongest, squared((v / 19 % 19 - 9) / 9.0) * strongest, squared((v % 19 - 9) / 9.0) * strongest)
            }
        }
        val out = IntArray(width * height)
        for (y in 0 until height) for (x in 0 until width) {
            var r = 0.0; var g = 0.0; var b = 0.0
            for (j in 0 until ny) for (i in 0 until nx) {
                val basis = cos(PI * x * i / width) * cos(PI * y * j / height)
                val c = colours[i + j * nx]
                r += c[0] * basis; g += c[1] * basis; b += c[2] * basis
            }
            out[y * width + x] = (0xFF shl 24) or (encoded(r) shl 16) or (encoded(g) shl 8) or encoded(b)
        }
        return PixelBuffer.ofInts(out, width, height, AlphaKind.Opaque)
    }
}
