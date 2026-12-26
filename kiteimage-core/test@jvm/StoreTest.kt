package io.github.yuroyami.kiteimage

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class StoreTest {
    private val folder: File = Files.createTempDirectory("kiteimage").toFile()

    @AfterTest fun clean() { folder.deleteRecursively() }

    /** Each start gets its own copy of the folder, because one process has one cache for each folder. */
    private var starts = 0
    private fun TestScope.start(web: FakeTransport, more: ImageLoaderBuilder.() -> Unit = {}): Bench {
        val next = File(folder, "${++starts}")
        if (starts > 1) File(folder, "${starts - 1}").copyRecursively(next)
        return Bench(this, web, store = next.path, more = more)
    }

    private val current get() = File(folder, "$starts")
    private fun originals() = File(current, "o").listFiles().orEmpty()

    @Test fun a_picture_survives_a_restart_with_a_blurred_preview() = runTest {
        val web = FakeTransport()
        web.on(URL, png(100, 100, 6), "Cache-Control" to "max-age=600")
        val a = start(web)
        a.loader.image(at(50)); a.loader.awaitIdle()
        val b = start(web)
        assertEquals(Trace.Origin.Disk, b.loader.execute(at(50)).trace.origin)
        assertEquals(1, web.requests.size)
        val c = start(web)
        assertNotNull(c.loader.store!!.file(URL))
        assertIs<MemoryAnswer.Preview>(c.loader.peek(at(50)))
        assertEquals("https://example.com/a.png", c.loader.store!!.entries().single().address)
        assertTrue(c.loader.explain(at(50)).path.toString().contains("from disk"))
    }

    @Test fun an_old_picture_is_checked_with_its_tag() = runTest {
        val web = FakeTransport()
        web.on(URL) { if (it.headers["If-None-Match"] == "\"1\"") Answer(304, HttpHeaders.of("Cache-Control" to "max-age=60")) else Answer(200, HttpHeaders.of("ETag" to "\"1\"", "Cache-Control" to "max-age=60"), png(10, 10)) }
        val a = start(web)
        a.loader.image(at(10))
        a.clock += 61_000
        assertTrue(a.loader.execute(at(10)).isStale)
        a.loader.awaitIdle()
        assertEquals(2, web.requests.size)
        assertEquals(false, a.loader.execute(at(10)).isStale)
        assertEquals(Trace.Origin.Revalidated, a.loader.execute(at(10) { refresh() }).trace.origin)
    }

    @Test fun offline_the_old_picture_is_shown() = runTest {
        val web = FakeTransport()
        web.on(URL, png(10, 10, 3), "Cache-Control" to "no-cache")
        val a = start(web) { network { retries = 0 } }
        a.loader.image(at(10)); a.loader.memory.clear()
        web.on(URL) { throw java.io.IOException("offline") }
        val result = a.loader.execute(at(10))
        assertEquals(3, result.image!!.seed())
        assertTrue(result.isStale)
    }

    @Test fun damaged_files_and_a_damaged_index_heal() = runTest {
        val web = FakeTransport()
        web.on(URL, png(10, 10, 3), "Cache-Control" to "max-age=600")
        start(web).loader.image(at(10))
        originals().single().let { it.writeBytes(it.readBytes().copyOf(50)) }
        val b = start(web)
        b.loader.awaitIdle()
        assertEquals(Trace.Origin.Network, b.loader.execute(at(10)).trace.origin)
        b.loader.awaitIdle()
        // Junk in the middle and a cut last line.
        val index = File(current, "index")
        index.writeText("junk\n" + index.readText().dropLast(5))
        val c = start(web)
        assertNotNull(c.loader.execute(at(10)).image)
        File(current, "index").delete()
        val d = start(web)
        // The file is found by its name. It is shown, and checked behind it.
        assertEquals(Trace.Origin.Disk, d.loader.execute(at(10)).trace.origin)
        d.loader.awaitIdle()
        File(current, "o").listFiles()!!.forEach { it.delete() }
        assertNotNull(start(web).loader.execute(at(10)).image)
    }

    @Test fun every_cut_of_the_index_can_be_opened() = runTest {
        val web = FakeTransport()
        for (i in 1..3) web.on("https://example.com/$i", png(10, 10, i))
        val a = start(web)
        for (i in 1..3) a.loader.image(at(10, model = "https://example.com/$i"))
        a.loader.awaitIdle()
        val full = File(current, "index").readBytes()
        val source = current
        for (cut in full.indices step 37) {
            val copy = File(folder, "cut$cut")
            source.copyRecursively(copy)
            File(copy, "index").writeBytes(full.copyOf(cut))
            val b = Bench(this, web, store = copy.path)
            for (i in 1..3) assertEquals(i, b.loader.image(at(10, model = "https://example.com/$i")).seed(), "cut at $cut")
        }
    }

    @Test fun the_store_keeps_its_limit_and_its_pins() = runTest {
        val web = FakeTransport()
        for (i in 1..30) web.on("https://example.com/$i", png(10, 10, i, 100_000))
        web.on("https://example.com/31", png(10, 10, 31, 300_000))
        val a = start(web)
        a.loader.store!!.pin("https://example.com/1")
        for (i in 2..30) { a.clock += 1000; a.loader.prefetch("https://example.com/$i", CacheLevel.Disk).job.join() }
        val store = a.loader.store!!
        assertTrue(store.byteSize <= store.maxBytes + 101_000, "${store.byteSize}")
        assertNotNull(store.file("https://example.com/1"))
        assertNull(store.file("https://example.com/2"))
        assertNotNull(store.file("https://example.com/30"))
        // A file that is larger than an eighth of the limit would push out too many others, unless the app wants it.
        a.loader.image(at(10, model = "https://example.com/31"))
        assertNull(store.file("https://example.com/31"))
        store.pin("https://example.com/31")
        assertNotNull(store.file("https://example.com/31"))
        assertEquals(2, store.pinned().size)
        store.clear()
        assertEquals(2, store.entries().size)
        assertEquals(2, store.remove { it.host == "example.com" })
        assertEquals(0, originals().size)
    }

    @Test fun a_cipher_hides_the_bytes() = runTest {
        val web = FakeTransport()
        web.on(URL, png(10, 10, 3))
        val xor = object : StoreCipher {
            override fun encrypt(plain: ByteArray) = ByteArray(plain.size) { (plain[it].toInt() xor 0x5A).toByte() }
            override fun decrypt(secret: ByteArray) = encrypt(secret)
        }
        val a = start(web) { store { wrap(xor) } }
        a.loader.image(at(10)); a.loader.memory.clear()
        val result = a.loader.execute(at(10))
        assertEquals(Trace.Origin.Disk, result.trace.origin)
        assertNull(ImageFormat.sniff(originals().single().readBytes()))
        assertNull(a.loader.store!!.file(URL)!!.path)
    }

    @Test fun no_store_and_secrets_do_not_reach_the_disk() = runTest {
        val web = FakeTransport()
        web.on(URL, png(10, 10), "Cache-Control" to "no-store")
        web.on("https://bob:pw@example.com/b?sig=topsecret", png(10, 10))
        val a = start(web)
        a.loader.image(at(10)); a.loader.image(at(10, model = "https://bob:pw@example.com/b?sig=topsecret") { header("Authorization", "topsecret") })
        a.loader.awaitIdle()
        assertEquals(1, originals().size)
        val index = File(current, "index").readText()
        assertTrue("topsecret" !in index && "pw" !in index, index)
    }

    @Test fun a_disk_that_cannot_be_written_costs_no_picture() = runTest {
        val file = File(folder, "file").apply { writeText("x") }
        val b = Bench(this, store = File(file, "below").path)
        b.web.on(URL, png(10, 10))
        assertNotNull(b.loader.execute(at(10)).image)
    }

    @Test fun a_file_that_changes_shows_its_new_picture() = runTest {
        val b = Bench(this)
        val file = File(folder, "a b.png").apply { writeBytes(png(10, 10, 1)) }
        assertEquals(1, b.loader.image(at(10, model = file)).seed())
        assertEquals(1, b.loader.image(at(10, model = file.toURI().toString())).seed())
        file.writeBytes(png(10, 10, 2, 200))
        b.loader.image(at(10, model = file)); b.loader.awaitIdle()
        assertEquals(2, b.loader.image(at(10, model = file)).seed())
        assertIs<ImageError.Failed>(b.loader.execute(at(10, model = File(folder, "none.png"))).error)
    }

    @Test fun the_jdk_client_loads_from_a_real_server() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val body = png(300, 200, 8, 200_000)
        server.createContext("/a b.png") { x -> x.sendResponseHeaders(200, body.size.toLong()); x.responseBody.use { it.write(body) } }
        server.createContext("/moved") { x -> x.responseHeaders.add("Location", "/a%20b.png"); x.sendResponseHeaders(302, -1); x.close() }
        server.createContext("/slow") { x -> x.sendResponseHeaders(200, body.size.toLong()); x.responseBody.write(body, 0, 1000); x.responseBody.flush(); x.close() }
        server.start()
        try {
            val loader = ImageLoader { discover = false; store { off() }; decoders { add(FakeEngine()) }; network { retries = 1 } }
            val base = "http://127.0.0.1:${server.address.port}"
            assertEquals(150, loader.executeBlocking(at(150, 150, "$base/moved")).let { it.image ?: throw it.error!! }.width)
            assertEquals(150, loader.executeBlocking(at(150, 150, "$base/a b.png")).image!!.width)
            val cut = loader.executeBlocking(at(150, 150, "$base/slow")).error
            assertTrue(cut is ImageError.Connection || cut is ImageError.Incomplete, "$cut")
            assertContentEquals(body, kotlinx.coroutines.runBlocking { loader.download("$base/moved") }.readBytes())
            loader.close()
        } finally { server.stop(0) }
    }
}
