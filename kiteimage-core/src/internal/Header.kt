package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.ImageFormat
import io.github.yuroyami.kiteimage.ImageInfo

/** [isComplete] is false when the end of the file is missing. */
internal class Header(val info: ImageInfo, val isComplete: Boolean)

private fun ByteArray.u8(i: Int): Int = if (i in indices) this[i].toInt() and 0xFF else -1
private fun ByteArray.u16be(i: Int): Int = if (i >= 0 && i + 1 < size) (u8(i) shl 8) or u8(i + 1) else 0
private fun ByteArray.u16le(i: Int): Int = if (i >= 0 && i + 1 < size) u8(i) or (u8(i + 1) shl 8) else 0
private fun ByteArray.u24le(i: Int): Int = if (i >= 0 && i + 2 < size) u8(i) or (u8(i + 1) shl 8) or (u8(i + 2) shl 16) else 0
private fun ByteArray.u32be(i: Int): Long = (u16be(i).toLong() shl 16) or u16be(i + 2).toLong()
private fun ByteArray.u32le(i: Int): Long = (u16le(i + 2).toLong() shl 16) or u16le(i).toLong()
private fun ByteArray.has(i: Int, text: String): Boolean =
    i >= 0 && i + text.length <= size && text.indices.all { u8(i + it) == text[it].code }

internal fun sniffFormat(b: ByteArray): ImageFormat? = when {
    b.u8(0) == 0xFF && b.u8(1) == 0xD8 && b.u8(2) == 0xFF -> ImageFormat.Jpeg
    b.u8(0) == 0x89 && b.has(1, "PNG\r\n\u001A\n") -> ImageFormat.Png
    b.has(0, "GIF87a") || b.has(0, "GIF89a") -> ImageFormat.Gif
    b.has(0, "RIFF") && b.has(8, "WEBP") -> ImageFormat.WebP
    b.has(4, "ftyp") -> heifFormat(b)
    b.has(4, "jP  ") || (b.u8(0) == 0xFF && b.u8(1) == 0x4F && b.u8(2) == 0xFF) -> ImageFormat.Jpeg2000
    b.has(4, "JXL ") || (b.u8(0) == 0xFF && b.u8(1) == 0x0A) -> ImageFormat.JpegXl
    b.has(0, "II") && b.u8(2) == 0xBC -> ImageFormat.JpegXr
    b.has(0, "II") && (b.u8(2) == 0x2A || b.u8(2) == 0x2B) && b.u8(3) == 0 -> ImageFormat.Tiff
    b.has(0, "MM") && b.u8(2) == 0 && (b.u8(3) == 0x2A || b.u8(3) == 0x2B) -> ImageFormat.Tiff
    b.u8(0) == 0 && b.u8(1) == 0 && b.u8(2) == 1 && b.u8(3) == 0 && b.u8(4) in 1..64 && b.u8(5) == 0 && b.size > 22 -> ImageFormat.Ico
    // Two letters are a weak sign, so the size of the header has to fit too.
    b.has(0, "BM") && b.u32le(14) in setOf(12L, 40L, 52L, 56L, 64L, 108L, 124L) -> ImageFormat.Bmp
    else -> null
}

/** Reads the brands of the `ftyp` box. AVIF wins, because its files also name general HEIF brands. */
private fun heifFormat(b: ByteArray): ImageFormat? {
    val end = b.u32be(0).coerceIn(16, 256).toInt()
    val brands = (listOf(8) + (16 until end step 4)).mapNotNull { at -> if (at + 4 <= b.size) b.decodeToString(at, at + 4) else null }
    return when {
        brands.any { it == "avif" || it == "avis" } -> ImageFormat.Avif
        brands.any { it in setOf("heic", "heix", "heim", "heis", "hevc", "hevx", "mif1", "msf1") } -> ImageFormat.Heic
        else -> null
    }
}

/**
 * Reads the formats that nearly every app meets, with the same code on every platform. `null` for the others: their
 * engines read them. Never throws, because the bytes can be anything.
 */
internal fun readHeader(bytes: ByteArray, format: ImageFormat): Header? = when (format) {
    ImageFormat.Jpeg -> jpeg(bytes)
    ImageFormat.Png -> png(bytes)
    ImageFormat.Gif -> gif(bytes)
    ImageFormat.WebP -> webp(bytes)
    ImageFormat.Bmp -> bmp(bytes)
    else -> null
}

private fun header(format: ImageFormat, width: Int, height: Int, frames: Int, alpha: Boolean, bits: Int, orientation: Int, complete: Boolean): Header? {
    if (width <= 0 || height <= 0) return null
    val turned = orientation in 5..8
    return Header(
        ImageInfo(format, if (turned) height else width, if (turned) width else height, frames.coerceAtLeast(1), alpha, bits, orientation),
        complete,
    )
}

private fun jpeg(b: ByteArray): Header? {
    var at = 2
    var width = 0
    var height = 0
    var bits = 8
    var orientation = 1
    while (at + 4 <= b.size) {
        if (b.u8(at) != 0xFF) { at++; continue }
        val marker = b.u8(at + 1)
        if (marker == 0xFF) { at++; continue }
        if (marker == 0x01 || marker in 0xD0..0xD8) { at += 2; continue }
        if (marker == 0xD9) break
        val length = b.u16be(at + 2)
        if (length < 2) return null
        when {
            marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC && width == 0 -> {
                bits = b.u8(at + 4)
                height = b.u16be(at + 5)
                width = b.u16be(at + 7)
            }
            marker == 0xE1 && b.has(at + 4, "Exif\u0000\u0000") && orientation == 1 ->
                orientation = exifOrientation(b, at + 10, minOf(at + 2 + length, b.size))
            marker == 0xDA -> {
                // The height can stand behind the first scan.
                if (height == 0) height = heightBehindScan(b, at + 2 + length)
                return header(ImageFormat.Jpeg, width, height, 1, false, bits, orientation, hasJpegEnd(b, at + 2 + length))
            }
        }
        at += 2 + length
    }
    return header(ImageFormat.Jpeg, width, height, 1, false, bits, orientation, complete = false)
}

private fun heightBehindScan(b: ByteArray, from: Int): Int {
    for (i in from until b.size - 5) if (b.u8(i) == 0xFF && b.u8(i + 1) == 0xDC) return b.u16be(i + 4)
    return 0
}

/** Some cameras write data behind the end marker, so the search goes backwards from the end to the first scan. */
private fun hasJpegEnd(b: ByteArray, from: Int): Boolean {
    var i = b.size - 2
    while (i >= from) {
        if (b.u8(i) == 0xFF && b.u8(i + 1) == 0xD9) return true
        i--
    }
    return false
}

private fun exifOrientation(b: ByteArray, tiff: Int, end: Int): Int {
    val little = when {
        b.has(tiff, "II") -> true
        b.has(tiff, "MM") -> false
        else -> return 1
    }
    fun u16(i: Int) = if (i + 2 > end) 0 else if (little) b.u16le(i) else b.u16be(i)
    fun u32(i: Int) = if (i + 4 > end) 0 else if (little) b.u32le(i) else b.u32be(i)
    val directory = tiff + u32(tiff + 4)
    if (directory < tiff || directory + 2 > end) return 1
    val start = directory.toInt()
    repeat(u16(start)) { n ->
        val entry = start + 2 + 12 * n
        if (entry + 12 > end) return 1
        if (u16(entry) == 0x0112) return u16(entry + 8).takeIf { it in 1..8 } ?: 1
    }
    return 1
}

private fun png(b: ByteArray): Header? {
    if (!b.has(12, "IHDR")) return null
    val width = b.u32be(16)
    val height = b.u32be(20)
    if (width !in 1..Int.MAX_VALUE.toLong() || height !in 1..Int.MAX_VALUE.toLong()) return null
    val bits = b.u8(24)
    val colour = b.u8(25)
    var alpha = colour == 4 || colour == 6
    var frames = 1
    var orientation = 1
    var complete = false
    var at = 8L
    while (at + 8 <= b.size) {
        val i = at.toInt()
        val length = b.u32be(i)
        when {
            b.has(i + 4, "tRNS") -> alpha = true
            b.has(i + 4, "acTL") -> frames = b.u32be(i + 8).coerceIn(1, 100_000).toInt()
            b.has(i + 4, "eXIf") -> orientation = exifOrientation(b, i + 8, minOf(at + 8 + length, b.size.toLong()).toInt())
            b.has(i + 4, "IEND") -> { complete = true; break }
        }
        at += 12 + length
    }
    return header(ImageFormat.Png, width.toInt(), height.toInt(), frames, alpha, if (bits == 16) 16 else 8, orientation, complete)
}

private fun gif(b: ByteArray): Header? {
    fun table(flags: Int) = if (flags and 0x80 != 0) 3 * (2 shl (flags and 7)) else 0
    var frames = 0
    var alpha = false
    var at = 13 + table(b.u8(10))

    /** Steps over data blocks. False when the file ends inside of them. */
    fun skipBlocks(): Boolean {
        while (at < b.size) {
            val length = b.u8(at)
            at += 1 + length
            if (length == 0) return true
        }
        return false
    }

    var complete = false
    loop@ while (true) {
        when (b.u8(at)) {
            0x21 -> {
                if (b.u8(at + 1) == 0xF9 && b.u8(at + 3) and 1 != 0) alpha = true
                at += 2
                if (!skipBlocks()) break@loop
            }
            0x2C -> {
                at += 10 + table(b.u8(at + 9)) + 1
                val whole = skipBlocks()
                frames++
                if (!whole) break@loop
            }
            // Many tools leave out the last byte, so a file that ends between two blocks is complete.
            0x3B, -1 -> { complete = frames > 0; break@loop }
            else -> break@loop
        }
    }
    return header(ImageFormat.Gif, b.u16le(6), b.u16le(8), frames, alpha, 8, 1, complete)
}

private fun webp(b: ByteArray): Header? {
    val complete = b.u32le(4) + 8 <= b.size
    var width = 0
    var height = 0
    var alpha = false
    var frames = 0
    var orientation = 1
    var at = 12L
    while (at + 8 <= b.size) {
        val i = at.toInt()
        val length = b.u32le(i + 4)
        val data = i + 8
        when {
            b.has(i, "VP8X") -> {
                alpha = b.u8(data) and 0x10 != 0
                width = b.u24le(data + 4) + 1
                height = b.u24le(data + 7) + 1
            }
            b.has(i, "VP8 ") && width == 0 -> {
                width = b.u16le(data + 6) and 0x3FFF
                height = b.u16le(data + 8) and 0x3FFF
            }
            b.has(i, "VP8L") && width == 0 -> {
                val packed = b.u32le(data + 1)
                width = (packed and 0x3FFF).toInt() + 1
                height = ((packed shr 14) and 0x3FFF).toInt() + 1
                alpha = (packed shr 28) and 1L != 0L
            }
            b.has(i, "ANMF") -> frames++
            b.has(i, "EXIF") -> {
                val tiff = if (b.has(data, "Exif\u0000\u0000")) data + 6 else data
                orientation = exifOrientation(b, tiff, minOf(at + 8 + length, b.size.toLong()).toInt())
            }
        }
        // A chunk with an odd length is followed by one empty byte.
        at += 8 + length + (length and 1)
    }
    return header(ImageFormat.WebP, width, height, frames, alpha, 8, orientation, complete)
}

private fun bmp(b: ByteArray): Header? {
    val old = b.u32le(14) == 12L
    val width = if (old) b.u16le(18) else b.u32le(18).toInt()
    // A negative height means that the first row is at the top.
    val height = if (old) b.u16le(20) else b.u32le(22).toInt().let { if (it == Int.MIN_VALUE) 0 else kotlin.math.abs(it) }
    val bits = b.u16le(if (old) 24 else 28)
    return header(ImageFormat.Bmp, width, height, 1, bits == 32, 8, 1, b.size > b.u32le(10))
}
