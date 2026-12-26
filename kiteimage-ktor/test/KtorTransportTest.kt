package io.github.yuroyami.kiteimage.ktor

import io.github.yuroyami.kiteimage.ImageLoader
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

class KtorTransportTest {
    @Test fun it_downloads_and_leaves_redirects_to_the_loader() = runTest {
        val gif = "GIF89a".encodeToByteArray() + ByteArray(100_000) { it.toByte() }
        val asked = mutableListOf<String>()
        val client = HttpClient(MockEngine { request ->
            asked += request.url.toString() + " " + request.headers["Authorization"]
            if (request.url.encodedPath == "/moved") respond("", HttpStatusCode.Found, headersOf("Location", "https://cdn.net/a.gif")) else respond(gif, HttpStatusCode.OK, headersOf("ETag", "x"))
        }) { install(HttpTimeout) }
        val loader = ImageLoader { discover = false; store { off() }; network { transport = KtorTransport(client) } }
        val file = loader.download(io.github.yuroyami.kiteimage.ImageRequest("https://example.com/moved") { header("Authorization", "secret") })
        assertContentEquals(gif, file.readBytes())
        assertEquals(listOf("https://example.com/moved secret", "https://cdn.net/a.gif null"), asked)
        loader.close()
    }
}
