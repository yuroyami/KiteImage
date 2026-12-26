package io.github.yuroyami.kiteimage

import io.github.yuroyami.kitecanvas.pixels.AlphaKind
import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kiteimage.internal.Freshness
import io.github.yuroyami.kiteimage.internal.Verdict
import io.github.yuroyami.kiteimage.internal.crc32
import io.github.yuroyami.kiteimage.internal.freshnessOf
import io.github.yuroyami.kiteimage.internal.isPrivateAddress
import io.github.yuroyami.kiteimage.internal.judge
import io.github.yuroyami.kiteimage.internal.neededSize
import io.github.yuroyami.kiteimage.internal.parseHttpDate
import io.github.yuroyami.kiteimage.internal.readHeader
import io.github.yuroyami.kiteimage.internal.resample
import io.github.yuroyami.kiteimage.internal.toStraightInts
import io.github.yuroyami.kiteimage.internal.upright
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds

class BasicsTest {
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }

    @Test fun sha256_matches_the_published_examples() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", hex(sha256(ByteArray(0))))
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hex(sha256("abc".encodeToByteArray())))
        assertEquals("248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1", hex(sha256("abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq".encodeToByteArray())))
        assertEquals("cdc76e5c9914fb9281a1c7e284d73e67f1809a48a497200e046d39ccc7112cd0", hex(sha256(ByteArray(1_000_000) { 'a'.code.toByte() })))
    }

    @Test fun crc32_matches_the_published_example() = assertEquals(0xCBF43926.toInt(), crc32("123456789".encodeToByteArray()))

    @Test fun all_three_http_dates_are_read() {
        for (text in listOf("Sun, 06 Nov 1994 08:49:37 GMT", "Sunday, 06-Nov-94 08:49:37 GMT", "Sun Nov  6 08:49:37 1994")) assertEquals(784_111_777_000, parseHttpDate(text), text)
        for (text in listOf("0", "", "-1", "Sun, 06 Foo 1994 08:49:37 GMT", "tomorrow")) assertNull(parseHttpDate(text), text)
    }

    private fun fresh(vararg headers: Pair<String, String>, rule: CacheRule = CacheRule.Http): Freshness = freshnessOf(HttpHeaders.of(*headers), rule, 0)

    @Test fun freshness_follows_the_headers() {
        assertEquals(60_000, fresh("Cache-Control" to "public, max-age=60").freshUntil)
        assertEquals(40_000, fresh("Cache-Control" to "max-age=60", "Age" to "20").freshUntil)
        assertEquals(3_600_000, fresh("Date" to "Sun, 06 Nov 1994 08:00:00 GMT", "Expires" to "Sun, 06 Nov 1994 09:00:00 GMT").freshUntil)
        assertEquals(0, fresh("Expires" to "0").freshUntil)
        assertEquals(0, fresh("ETag" to "\"a\"").freshUntil)
        assertEquals(86_400_000, fresh().freshUntil)
        assertTrue(fresh("Cache-Control" to "no-cache").askFirst)
        assertTrue(fresh("Cache-Control" to "no-store").neverStore)
        assertEquals(3_600_000, fresh("Cache-Control" to "max-age=60", rule = CacheRule.AtLeast(1.hours)).freshUntil)
        assertEquals(Long.MAX_VALUE, fresh("Cache-Control" to "no-store", rule = CacheRule.Forever).freshUntil)
    }

    @Test fun the_needed_size_keeps_the_shape_and_never_enlarges() {
        val original = PixelSize(4000, 3000)
        assertEquals(PixelSize(400, 300), neededSize(original, PixelTarget(400, 400)))
        assertEquals(PixelSize(533, 400), neededSize(original, PixelTarget(400, 400, Scale.Fill)))
        assertEquals(PixelSize(1080, 810), neededSize(original, PixelTarget(1080, null)))
        assertEquals(PixelSize(100, 50), neededSize(PixelSize(100, 50), PixelTarget(500, 500)))
        assertEquals(original, neededSize(original, null))
        assertEquals(PixelSize(4096, 1), neededSize(PixelSize(60_000, 2), PixelTarget(null, null)))
    }

    @Test fun pixels_from_memory_are_judged() {
        fun judged(had: Int, needed: Int, whole: Boolean = false, exact: Boolean = false, vararg t: ImageTransform) = judge(PixelSize(had, had), whole, PixelSize(needed, needed), exact, t.toList())
        assertEquals(Verdict.Ready, judged(100, 101))
        assertEquals(Verdict.Ready, judged(200, 100))
        assertEquals(Verdict.Preview, judged(50, 100))
        assertEquals(Verdict.Ready, judged(50, 100, whole = true))
        assertEquals(Verdict.Preview, judged(200, 100, exact = true))
        val pixelate = object : ImageTransform() { override val key = "p"; override fun PixelScope.transform() {} }
        assertEquals(Verdict.Useless, judge(PixelSize(200, 200), false, PixelSize(100, 100), false, listOf(pixelate)))
    }

    @Test fun private_addresses_are_found_in_every_spelling() {
        for (host in listOf("localhost", "127.0.0.1", "127.1", "2130706433", "0x7f.0.0.1", "10.1.2.3", "172.20.0.1", "192.168.1.1", "169.254.169.254", "[::1]", "[fe80::1%en0]", "[::ffff:127.0.0.1]", "fd00::1", "0177.0.0.1", "printer.local"))
            assertTrue(isPrivateAddress(host), host)
        for (host in listOf("example.com", "8.8.8.8", "172.32.0.1", "[2606:4700::1111]", "10.example.com")) assertFalse(isPrivateAddress(host), host)
    }

    @Test fun locations_are_resolved() {
        val base = "https://a.com/x/y.png?q=1"
        assertEquals("https://b.com/z", resolveUrl(base, "https://b.com/z"))
        assertEquals("https://b.com/z", resolveUrl(base, "//b.com/z"))
        assertEquals("https://a.com/z", resolveUrl(base, "/z"))
        assertEquals("https://a.com/x/z?k=v", resolveUrl(base, "z?k=v"))
        assertEquals("https://a.com/z", resolveUrl(base, "../z"))
        assertEquals("a.com", hostOf("https://user:pass@A.com:8080/x"))
    }

    @Test fun a_cut_file_is_not_complete() {
        val file = png(30, 20)
        assertTrue(readHeader(file, ImageFormat.Png)!!.isComplete)
        assertEquals(PixelSize(30, 20), readHeader(file, ImageFormat.Png)!!.info.size)
        assertFalse(readHeader(file.copyOf(file.size - 8), ImageFormat.Png)!!.isComplete)
        // No input may end in an exception or an endless loop.
        val formats = listOf(ImageFormat.Png, ImageFormat.Jpeg, ImageFormat.Gif, ImageFormat.WebP, ImageFormat.Bmp)
        for (length in file.indices) for (format in formats) readHeader(file.copyOf(length), format)
        val random = kotlin.random.Random(7)
        repeat(3000) { i -> val junk = random.nextBytes(random.nextInt(200)); readHeader(junk, formats[i % 5]); ImageFormat.sniff(junk) }
    }

    @Test fun fine_stripes_become_gray() {
        val stripes = PixelBuffer.ofInts(IntArray(64 * 64) { if (it % 2 == 0) -1 else 0xFF000000.toInt() }, 64, 64, AlphaKind.Opaque)
        for (p in resample(stripes, 16, 16).toStraightInts()) assertTrue(abs((p and 0xFF) - 128) <= 1, p.toString(16))
        val odd = resample(stripes, 21, 13)
        assertEquals(21, odd.width); assertEquals(13, odd.height)
    }

    @Test fun all_eight_rotations_are_right() {
        // The upright picture is 1 2 3 / 4 5 6. Each entry is how a camera stores it.
        val upright = listOf(1, 2, 3, 4, 5, 6)
        val stored = mapOf(
            2 to (3 to listOf(3, 2, 1, 6, 5, 4)), 3 to (3 to listOf(6, 5, 4, 3, 2, 1)), 4 to (3 to listOf(4, 5, 6, 1, 2, 3)),
            5 to (2 to listOf(1, 4, 2, 5, 3, 6)), 6 to (2 to listOf(3, 6, 2, 5, 1, 4)), 7 to (2 to listOf(6, 3, 5, 2, 4, 1)), 8 to (2 to listOf(4, 1, 5, 2, 6, 3)),
        )
        for ((orientation, picture) in stored) {
            val (width, pixels) = picture
            val image = PixelBuffer.ofInts(IntArray(6) { 0xFF000000.toInt() or pixels[it] }, width, 6 / width, AlphaKind.Opaque)
            val result = upright(image, orientation)
            assertEquals(3, result.width, "orientation $orientation")
            assertEquals(upright, result.toStraightInts().map { it and 0xFF }, "orientation $orientation")
        }
    }

    @Test fun hashes_survive_the_way_there_and_back() {
        val red = PixelBuffer.ofInts(IntArray(60 * 40) { if (it % 60 < 30) 0xFFFF0000.toInt() else 0xFF0000FF.toInt() }, 60, 40, AlphaKind.Opaque)
        val hash = ThumbHash.encode(red)
        assertTrue(hash.size in 5..30)
        val back = assertNotNull(ThumbHash.decode(hash))
        val left = back.argbAt(2, back.height / 2)
        val right = back.argbAt(back.width - 3, back.height / 2)
        assertTrue((left shr 16 and 0xFF) > 150 && (left and 0xFF) < 110, left.toUInt().toString(16))
        assertTrue((right and 0xFF) > 150 && (right shr 16 and 0xFF) < 110, right.toUInt().toString(16))
        assertEquals(1.5f, ThumbHash.aspectRatio(hash)!!, 0.3f)
        assertNull(ThumbHash.decode(ByteArray(2)))
        val blurry = assertNotNull(BlurHash.decode("LEHV6nWB2yk8pyo0adR*.7kCMdnj", 32, 32))
        assertEquals(32, blurry.width)
        assertNull(BlurHash.decode("nonsense"))
    }

    @Test fun effects_do_what_they_say() {
        val source = IntArray(81) { if (it == 40) -1 else 0xFF000000.toInt() }
        val scope = PixelScope(9, 9, source) { true }
        with(Blur(4)) { scope.transform() }
        assertTrue((scope.pixels[40] and 0xFF) in 2..60)
        assertTrue(scope.pixels.all { it ushr 24 == 255 })
        val gray = PixelScope(1, 1, intArrayOf(0x80FF0000.toInt())) { true }
        with(Grayscale) { gray.transform() }
        val p = gray.pixels[0]
        assertEquals(0x80, p ushr 24)
        assertEquals(p and 0xFF, p shr 16 and 0xFF)
    }

    private fun animation(repeat: Repeat, vararg delays: Int): FrameAnimation {
        val info = ImageInfo(ImageFormat.Gif, 1, 1, delays.size)
        return FrameAnimation(info, delays.indices.map { solid(info, PixelSize(1, 1), it) }, delays.map { it.milliseconds }, repeat)
    }

    @Test fun playback_follows_the_clock() {
        val playback = Playback()
        var ends = 0
        playback.onEnd = { ends++ }
        playback.attach(animation(Repeat.Times(2), 100, 200, 0))
        val frames = (0..900 step 50).map { playback.tick(it.milliseconds); playback.frame }
        // The delay of zero counts as 100 ms, so one round takes 400 ms.
        assertEquals(listOf(0, 0, 1, 1, 1, 1, 2, 2, 0, 0, 1, 1, 1, 1, 2, 2, 2, 2, 2), frames)
        assertEquals(1, ends)
        assertFalse(playback.isPlaying)
        playback.isPlaying = true
        assertEquals(0, playback.frame)
        playback.seekTo(2)
        assertEquals(300.milliseconds, playback.position)
        playback.speed = 0f
        playback.tick(2000.milliseconds); playback.tick(5000.milliseconds)
        assertEquals(2, playback.frame)
    }

    @Test fun crc_and_content_key_are_stable() = assertContentEquals(sha256(byteArrayOf(1)).copyOf(16), contentKey(byteArrayOf(1)).chunked(2).map { it.toInt(16).toByte() }.toByteArray())
}
