package io.github.yuroyami.kiteimage

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout

class LoaderTest {
    @Test fun a_picture_loads_and_then_comes_from_memory() = runTest {
        val b = Bench(this)
        b.web.on(URL, png(400, 300, 7))
        val first = b.loader.execute(at(100))
        assertEquals(PixelSize(100, 75), first.image!!.let { PixelSize(it.width, it.height) }, first.error?.toString())
        assertEquals(7, first.image!!.seed())
        assertEquals(Trace.Origin.Network, first.trace.origin)
        assertEquals(MemoryMiss.NotThere, first.trace.memoryMiss)
        val second = b.loader.execute(at(100))
        assertSame(first.image, second.image)
        assertEquals(Trace.Origin.Memory, second.trace.origin)
        assertEquals(1, b.web.requests.size)
        assertIs<MemoryAnswer.Ready>(b.loader.peek(at(100)))
    }

    @Test fun a_smaller_size_uses_the_larger_pixels_and_a_larger_one_shows_the_small_ones_first() = runTest {
        val b = Bench(this)
        b.web.on(URL, png(1000, 1000))
        b.loader.image(at(100))
        val events = b.loader.load(at(400)).toList()
        assertEquals(100, events.filterIsInstance<ImageEvent.Preview>().first().image.width)
        assertEquals(400, assertIs<ImageEvent.Success>(events.last()).image.width)
        b.loader.image(at(200))
        assertEquals(listOf(PixelSize(100, 100), PixelSize(400, 400)), b.engine.targets)
        assertEquals(200, b.loader.image(at(200) { exactSize() }).width)
    }

    @Test fun equal_requests_share_one_download_and_one_decode() = runTest {
        val b = Bench(this)
        b.web.connectMillis = 50
        b.web.on(URL, png(500, 500))
        List(20) { async { b.loader.image(at(50)) } }.awaitAll()
        assertEquals(1, b.web.requests.size)
        assertEquals(1, b.engine.targets.size)
        b.loader.memory.clear()
        listOf(10, 20, 30, 40).map { async { b.loader.image(at(it)) } }.awaitAll()
        assertEquals(2, b.web.requests.size)
    }

    @Test fun one_caller_that_leaves_does_not_break_the_others() = runTest {
        val b = Bench(this)
        b.web.millisPerRead = 20
        b.web.on(URL, png(500, 500))
        val leaves = launch { b.loader.image(at(50)) }
        val stays = async { b.loader.execute(at(50)) }
        advanceTimeBy(30)
        leaves.cancel()
        assertNotNull(stays.await().image)
        assertEquals(1, b.web.requests.size)
    }

    @Test fun work_stops_when_nobody_waits() = runTest {
        val b = Bench(this)
        b.web.millisPerRead = 100
        b.web.on(URL, png(500, 500, filler = 5000))
        val job = launch { b.loader.image(at(50)) }
        advanceTimeBy(500)
        job.cancel()
        b.loader.awaitIdle()
        assertEquals(1, b.web.cancelled)
        assertTrue(currentTime < 1500, "$currentTime")
        assertEquals(0, b.engine.targets.size)
    }

    @Test fun a_caller_that_comes_back_quickly_joins_the_running_download() = runTest {
        val b = Bench(this)
        b.web.millisPerRead = 20
        b.web.on(URL, png(500, 500, filler = 2000))
        val job = launch { b.loader.image(at(50)) }
        advanceTimeBy(100)
        job.cancel()
        advanceTimeBy(100)
        assertNotNull(b.loader.execute(at(50)).image)
        assertEquals(1, b.web.requests.size)
    }

    @Test fun errors_say_what_happened() = runTest {
        val b = Bench(this)
        b.web.on("https://example.com/page", "<html>login</html>".encodeToByteArray(), "Content-Type" to "text/html")
        b.web.on("https://example.com/cut") { Answer(200, HttpHeaders.of(), png(10, 10).copyOf(90)) }
        b.web.on("https://example.com/bad", png(100_000, 100_000))
        suspend fun error(model: Any?) = b.loader.execute(at(10, model = model)).error
        assertEquals(404, assertIs<ImageError.Http>(error("https://example.com/none")).status)
        assertEquals("text/html", assertIs<ImageError.NotAnImage>(error("https://example.com/page")).contentType)
        assertIs<ImageError.Corrupt>(error("https://example.com/cut"))
        assertIs<ImageError.TooLarge>(error("https://example.com/bad"))
        assertIs<ImageError.NoSource>(error(null))
        assertIs<ImageError.NoSource>(error(""))
        assertIs<ImageError.NoSource>(error(Any()))
        assertIs<ImageError.NoSource>(error("nothing://image.png"))
        assertIs<ImageError.NetworkDisabled>(b.loader.execute(at(10) { use(network = false) }).error)
        // The same request again does not ask the server for a minute.
        error("https://example.com/none")
        assertEquals(1, b.web.countOf("https://example.com/none"))
        b.clock += 61_000
        error("https://example.com/none")
        assertEquals(2, b.web.countOf("https://example.com/none"))
        assertTrue(b.loader.stats.errors.getValue("NoSource") >= 3)
    }

    @Test fun the_next_decoder_gets_a_chance_and_all_are_named_in_the_error() = runTest {
        val broken = object : FakeEngine("Broken", Support.Full) { override suspend fun decode(source: ByteSource, info: ImageInfo, spec: DecodeSpec): LoadedImage = throw IllegalStateException("bang") }
        val b = Bench(this) { decoders { prefer(broken) } }
        b.web.on(URL, png(10, 10))
        val result = b.loader.execute(at(10))
        assertEquals("Fake", result.trace.decoder)
        val alone = Bench(this) { decoders { only(broken) } }
        alone.web.on(URL, png(10, 10))
        assertEquals(listOf("Broken"), assertIs<ImageError.Corrupt>(alone.loader.execute(at(10)).error).attempts.map { it.engine })
    }

    @Test fun a_format_without_a_decoder_names_the_artifact() = runTest {
        val engine = FakeEngine(support = Support.No)
        // Alone, because some systems bring a decoder.
        val b = Bench(this, engine = engine) { decoders { only(engine) } }
        b.web.on(URL, png(10, 10))
        val error = assertIs<ImageError.UnsupportedFormat>(b.loader.execute(at(10)).error)
        assertEquals("kiteimage-codecs", error.module)
    }

    @Test fun a_lost_connection_goes_on_where_it_was_cut() = runTest {
        val b = Bench(this)
        val file = png(100, 100, 5, 1000)
        b.web.on(URL) { request ->
            val range = request.headers["Range"]
            if (range == null) Answer(200, HttpHeaders.of("ETag" to "\"v1\""), file, cutAt = 400)
            else {
                assertEquals("bytes=400-", range)
                assertEquals("\"v1\"", request.headers["If-Range"])
                Answer(206, HttpHeaders.of("Content-Range" to "bytes 400-${file.size - 1}/${file.size}"), file.copyOfRange(400, file.size))
            }
        }
        assertEquals(5, b.loader.image(at(10)).seed())
        assertEquals(2, b.web.requests.size)
    }

    @Test fun a_changed_file_is_not_joined_with_the_old_half() = runTest {
        val b = Bench(this)
        val new = png(100, 100, 9, 1000)
        b.web.on(URL) { request -> if (request.headers["Range"] == null) Answer(200, HttpHeaders.of("ETag" to "\"v1\""), png(100, 100, 5, 1000), cutAt = 400) else Answer(200, HttpHeaders.of("ETag" to "\"v2\""), new) }
        assertContentEquals(new, b.loader.download(URL).readBytes())
    }

    @Test fun a_busy_server_is_asked_again_and_a_silent_one_times_out() = runTest {
        val b = Bench(this)
        var tries = 0
        b.web.on(URL) { if (++tries < 3) Answer(503, HttpHeaders.of("Retry-After" to "2")) else Answer(200, body = png(10, 10)) }
        assertNotNull(b.loader.execute(at(10)).image)
        assertTrue(currentTime in 4000..4500, "$currentTime")
        val silent = Bench(this) { network { retries = 0 } }
        silent.web.connectMillis = 1_000_000
        assertEquals(ImageError.Phase.Connect, assertIs<ImageError.Timeout>(silent.loader.execute(at(10)).error).phase)
        silent.web.connectMillis = 0
        silent.web.millisPerRead = 1_000_000
        silent.web.on(URL, png(10, 10))
        assertEquals(ImageError.Phase.Idle, assertIs<ImageError.Timeout>(silent.loader.execute(at(10)).error).phase)
    }

    @Test fun credentials_stay_with_their_host() = runTest {
        val b = Bench(this)
        b.web.on(URL) { Answer(302, HttpHeaders.of("Location" to "/b.png")) }
        b.web.on("https://example.com/b.png") { Answer(302, HttpHeaders.of("Location" to "https://cdn.net/c.png")) }
        b.web.on("https://cdn.net/c.png", png(10, 10))
        assertNotNull(b.loader.execute(at(10) { header("Authorization", "secret"); header("X-Key", "k", sensitive = true); header("X-Open", "o") }).image)
        assertEquals("secret", b.web.requests[1].headers["authorization"])
        assertNull(b.web.requests[2].headers["Authorization"])
        assertNull(b.web.requests[2].headers["X-Key"])
        assertEquals("o", b.web.requests[2].headers["X-Open"])
    }

    @Test fun redirects_to_private_addresses_and_circles_are_refused() = runTest {
        val b = Bench(this) { network { publicHostsOnly = true; retries = 0 } }
        b.web.on("https://8.8.8.8/a.png") { Answer(302, HttpHeaders.of("Location" to "http://169.254.169.254/latest")) }
        assertIs<ImageError.Connection>(b.loader.execute(at(10, model = "https://8.8.8.8/a.png")).error)
        assertEquals(1, b.web.requests.size)
        val circle = Bench(this) { network { retries = 0 } }
        circle.web.on(URL) { Answer(302, HttpHeaders.of("Location" to URL)) }
        assertIs<ImageError.Connection>(circle.loader.execute(at(10)).error)
        assertEquals(6, circle.web.requests.size)
    }

    @Test fun a_download_that_is_too_large_stops() = runTest {
        val b = Bench(this) { network { maxDownloadBytes = 500 } }
        b.web.on(URL) { Answer(200, HttpHeaders.Empty, png(10, 10, filler = 5000), sendLength = false) }
        assertIs<ImageError.TooLarge>(b.loader.execute(at(10)).error)
        assertEquals(1, b.web.requests.size)
    }

    @Test fun users_and_tokens_do_not_see_each_others_pictures() = runTest {
        val b = Bench(this)
        b.web.on(URL) { Answer(200, body = png(10, 10, it.headers["Authorization"]!!.toInt())) }
        suspend fun load(token: Int, account: String? = null) = b.loader.image(at(10) { header("Authorization", "$token"); account(account) }).seed()
        assertEquals(1, load(1))
        assertEquals(2, load(2))
        assertEquals(3, load(3, "ann"))
        // A new token of the same user finds the picture again.
        assertEquals(3, load(4, "ann"))
        assertEquals(5, load(5, "bob"))
        b.loader.clear("ann")
        assertEquals(6, load(6, "ann"))
        assertEquals(5, load(7, "bob"))
    }

    @Test fun signed_addresses_are_one_picture() = runTest {
        val b = Bench(this) { ignoreQuery(*SignedUrls.S3) }
        b.web.on("$URL?w=1&X-Amz-Signature=a", png(10, 10))
        b.loader.image(at(10, model = "$URL?w=1&X-Amz-Signature=a"))
        assertIs<MemoryAnswer.Ready>(b.loader.peek(at(10, model = "$URL?w=1&X-Amz-Signature=b")))
        assertIs<MemoryAnswer.None>(b.loader.peek(at(10, model = "$URL?w=2&X-Amz-Signature=a")))
    }

    @Test fun a_server_that_resizes_is_asked_for_the_right_width() = runTest {
        val b = Bench(this) { responsive("example.com") { url, size -> "$url?w=${size.widthStep}" } }
        for (width in listOf(128, 512, 1024)) b.web.on("$URL?w=$width", png(minOf(width, 800), minOf(width, 800), 1))
        assertEquals(100, b.loader.image(at(100)).width)
        assertEquals("$URL?w=128", b.web.requests.single().url)
        // The small version is a preview, not the answer.
        assertIs<MemoryAnswer.Preview>(b.loader.peek(at(500)))
        assertEquals(500, b.loader.image(at(500)).width)
        assertIs<MemoryAnswer.Ready>(b.loader.peek(at(300)))
        // The original has only 800 pixels, so nothing larger exists.
        assertEquals(800, b.loader.image(at(1000)).width)
        assertIs<MemoryAnswer.Ready>(b.loader.peek(at(4000)))
    }

    @Test fun previews_alternatives_and_twins() = runTest {
        val b = Bench(this)
        b.web.on("https://example.com/small.png", png(20, 20, 1))
        b.web.on(URL) { delay(100); Answer(200, body = png(500, 500, 2)) }
        val events = b.loader.load(at(300) { preview("https://example.com/small.png") }).toList()
        assertEquals(1, events.filterIsInstance<ImageEvent.Preview>().single().image.seed())
        assertEquals(2, assertIs<ImageEvent.Success>(events.last()).image.seed())
        assertEquals(1, b.loader.image(at(10, model = "https://example.com/none") { alternatives("https://example.com/none2", "https://example.com/small.png") }).seed())
        assertEquals(1, b.loader.image(at(10, model = null) { alternatives("https://example.com/small.png") }).seed())
        val failed = b.loader.load(at(10, model = "https://example.com/none") { preview("https://example.com/small.png") }).toList()
        assertIs<ImageEvent.Failure>(failed.last())
        assertIs<MemoryAnswer.Ready>(b.loader.peek(at(300, model = "https://example.com/uploaded.png") { sameAs(URL) }))
    }

    @Test fun data_addresses_bytes_and_own_types_load() = runTest {
        class Song(val cover: String?)
        val b = Bench(this) { source<Song> { it.cover } }
        b.web.on(URL, png(10, 10, 3))
        assertEquals(3, b.loader.image(at(10, model = Song(URL))).seed())
        assertIs<ImageError.NoSource>(b.loader.execute(at(10, model = Song(null))).error)
        assertEquals(4, b.loader.image(at(10, model = png(10, 10, 4))).seed())
        val text = "data:image/png;base64," + kotlin.io.encoding.Base64.encode(png(10, 10, 5))
        assertEquals(5, b.loader.image(at(10, model = text)).seed())
    }

    @Test fun transforms_run_once_and_analyzers_keep_their_answers() = runTest {
        var runs = 0
        val b = Bench(this)
        b.web.on(URL, png(10, 10, 200))
        class Invert : ImageTransform() {
            override val key = "invert"
            override fun PixelScope.transform() { runs++; for (i in pixels.indices) pixels[i] = pixels[i] xor 0xFFFFFF }
        }
        assertEquals(55, b.loader.image(at(10) { transform(Invert()) }).seed())
        assertEquals(55, b.loader.image(at(10) { transform(Invert()) }).seed())
        assertEquals(1, runs)
        assertEquals(200, b.loader.image(at(10)).seed())
        assertEquals(0xFF0000C8.toInt(), b.loader.execute(at(10) { analyze(Palette) })[Palette]!!.dominant)
    }

    @Test fun a_hook_that_fails_or_times_out_is_an_error_and_not_a_cancellation() = runTest {
        val b = Bench(this) { add(FetchInterceptor { request, proceed -> if (request.url == URL) withTimeout(10) { delay(1000); proceed(request) } else throw IllegalStateException("no token") }) }
        assertIs<ImageError.Aborted>(b.loader.execute(at(10)).error)
        assertIs<ImageError.Failed>(b.loader.execute(at(10, model = "https://example.com/x")).error)
        val rude = Bench(this) { add(object : LoadObserver { override fun onEvent(request: ImageRequest, event: ImageEvent) = throw IllegalStateException() }) }
        rude.web.on(URL, png(10, 10))
        assertNotNull(rude.loader.execute(at(10)).image)
    }

    @Test fun an_interceptor_can_renew_a_token() = runTest {
        val b = Bench(this) {
            add(FetchInterceptor { request, proceed ->
                val first = proceed(request)
                if (first.status == 401) proceed(request.copy(headers = request.headers.with("Authorization", "new"))) else first
            })
        }
        b.web.on(URL) { if (it.headers["Authorization"] == "new") Answer(200, body = png(10, 10)) else Answer(401) }
        assertNotNull(b.loader.execute(at(10)).image)
    }

    @Test fun enqueue_answers_from_memory_before_it_returns() = runTest {
        val b = Bench(this)
        b.web.on(URL, png(10, 10))
        val events = mutableListOf<ImageEvent>()
        b.loader.enqueue(at(10)) { events += it }.job.join()
        assertIs<ImageEvent.Success>(events.last())
        events.clear()
        val handle = b.loader.enqueue(at(10)) { events += it }
        assertIs<ImageEvent.Success>(events.single())
        assertFalse(handle.isActive)
    }

    @Test fun an_old_picture_is_shown_at_once_and_checked_behind_it() = runTest {
        val b = Bench(this)
        var seed = 1
        b.web.on(URL) { Answer(200, HttpHeaders.of("Cache-Control" to "max-age=60"), png(10, 10, seed)) }
        b.loader.image(at(10))
        b.clock += 61_000
        seed = 2
        val stale = b.loader.execute(at(10))
        assertTrue(stale.isStale)
        assertEquals(1, stale.image!!.seed())
        b.loader.awaitIdle()
        assertEquals(2, b.loader.image(at(10)).seed())
        b.clock += 400_000
        seed = 3
        val replaced = b.loader.load(at(10) { afterRefresh(AfterRefresh.Replace) }).toList().filterIsInstance<ImageEvent.Success>()
        assertEquals(listOf(2, 3), replaced.map { it.image.seed() })
        seed = 4
        assertEquals(4, b.loader.image(at(10) { refresh() }).seed())
        assertEquals(4, b.loader.image(at(10)).seed())
    }

    @Test fun memory_keeps_its_limit_and_gives_up_the_oldest() = runTest {
        val b = Bench(this) { memory { maxBytes = 4L * 100 * 100 * 3 } }
        for (i in 1..5) { b.web.on("https://example.com/$i", png(100, 100, i)); b.loader.image(at(100, model = "https://example.com/$i")) }
        assertEquals(120_000, b.loader.memory.byteSize)
        assertEquals(listOf(3, 4, 5), b.loader.memory.entries.map { it.key.last().digitToInt() })
        assertTrue(b.loader.memory.remove("https://example.com/4"))
        b.loader.memory.clear()
        assertEquals(0, b.loader.memory.byteSize)
    }

    @Test fun the_visible_picture_goes_first() = runTest {
        val b = Bench(this) { network { maxParallel = 1 } }
        b.web.connectMillis = 10
        for (i in 0..5) b.web.on("https://example.com/$i", png(10, 10, i))
        val jobs = mutableListOf<Job>()
        jobs += b.loader.prefetch("https://example.com/0").job
        runCurrent()
        for (i in 1..3) jobs += b.loader.prefetch("https://example.com/$i").job
        runCurrent()
        jobs += launch { b.loader.image(at(10, model = "https://example.com/5") { priority(Priority.High) }) }
        jobs.forEach { it.join() }
        assertEquals(listOf(0, 5, 3, 2, 1), b.web.requests.map { it.url.last().digitToInt() })
    }

    @Test fun copies_share_the_caches() = runTest {
        val b = Bench(this)
        b.web.on(URL, png(100, 100))
        b.loader.image(at(10))
        val copy = b.loader.copy { defaults { size(10, 10) } }
        assertIs<MemoryAnswer.Ready>(copy.peek(URL))
        copy.close()
        assertNotNull(b.loader.execute(at(50)).image)
    }

    @Test fun explain_and_trace_can_be_read() = runTest {
        val b = Bench(this)
        b.web.on(URL, png(400, 300))
        assertEquals("nothing", b.loader.explain(at(100)).now)
        val trace = b.loader.execute(at(100)).trace.toString()
        assertTrue("network" in trace && "Fake" in trace && "100x75 of 400x300" in trace, trace)
        assertEquals("100x75 from memory", b.loader.explain(at(100)).now)
    }

    @Test fun a_slot_loads_releases_and_reloads() = runTest {
        val b = Bench(this)
        b.web.on(URL, png(1000, 1000, 1))
        b.web.on("https://example.com/b", png(1000, 1000, 2))
        var changes = 0
        val slot = ImageSlot(b.loader, this) { changes++ }
        slot.model = URL
        slot.isAttached = true
        assertIs<SlotState.Waiting>(slot.state)
        slot.target = PixelTarget(100, 100)
        assertIs<SlotState.Loading>(slot.state)
        advanceTimeBy(1000)
        assertIs<SlotState.Showing>(slot.state)
        assertEquals(100, slot.image!!.width)
        // Growing keeps the picture until the sharper one is there.
        slot.target = PixelTarget(110, 110)
        slot.target = PixelTarget(300, 300)
        assertEquals(100, slot.image!!.width)
        advanceTimeBy(1000)
        assertEquals(300, slot.image!!.width)
        slot.model = "https://example.com/b"
        assertNull(slot.image)
        advanceTimeBy(1000)
        assertEquals(2, slot.image!!.seed())
        slot.model = URL
        assertEquals(1, slot.image!!.seed(), "a picture in memory must be there at once")
        slot.whenModelChanges = WhenModelChanges.KeepOld
        slot.model = "https://example.com/none"
        assertEquals(1, slot.image!!.seed())
        assertTrue(slot.isOld)
        advanceTimeBy(1000)
        assertIs<SlotState.Failed>(slot.state)
        assertNull(slot.image)
        slot.model = URL
        slot.isVisible = false
        advanceTimeBy(6000)
        assertNull(slot.image)
        slot.isVisible = true
        assertNotNull(slot.image)
        slot.isAttached = false
        assertNull(slot.image)
    }
}
