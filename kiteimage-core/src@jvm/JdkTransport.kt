package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.HttpHeaders
import io.github.yuroyami.kiteimage.HttpRequest
import io.github.yuroyami.kiteimage.HttpResponse
import io.github.yuroyami.kiteimage.HttpTransport
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest.BodyPublishers
import java.net.http.HttpResponse.BodyHandlers
import java.util.concurrent.CompletionException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.future.await
import kotlinx.coroutines.runInterruptible

/** The HTTP client of the JDK, with HTTP/2. */
internal object JdkTransport : HttpTransport {
    private val client by lazy { HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build() }

    override suspend fun <T> execute(request: HttpRequest, use: suspend (HttpResponse) -> T): T {
        val builder = java.net.http.HttpRequest.newBuilder(addressOf(request.url))
        request.headers.toList().forEach { (name, value) -> builder.header(name, value) }
        builder.method(request.method, request.body?.let(BodyPublishers::ofByteArray) ?: BodyPublishers.noBody())
        val answer = try { client.sendAsync(builder.build(), BodyHandlers.ofInputStream()).await() } catch (e: CompletionException) { throw e.cause ?: e }
        return answer.body().use { use(Response(answer, it)) }
    }

    /** Browsers accept addresses with spaces and foreign letters, and lists of pictures are full of them. */
    private fun addressOf(url: String): URI = try {
        URI(url)
    } catch (_: java.net.URISyntaxException) {
        URI(buildString {
            for (byte in url.substringBefore('#').toByteArray()) {
                val c = byte.toInt() and 0xFF
                if (c <= 0x20 || c >= 0x7F || c.toChar() in "\"<>\\^`{|}") append('%').append(c.toString(16).uppercase().padStart(2, '0')) else append(c.toChar())
            }
        })
    }

    private class Response(private val answer: java.net.http.HttpResponse<InputStream>, private val body: InputStream) : HttpResponse {
        override val status: Int get() = answer.statusCode()
        override val headers = HttpHeaders.of(answer.headers().map().flatMap { (name, values) -> values.map { name to it } })
        override val url: String get() = answer.uri().toString()
        override suspend fun read(into: ByteArray, offset: Int, length: Int): Int = runInterruptible(Dispatchers.IO) { body.read(into, offset, length) }
    }
}
