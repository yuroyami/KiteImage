package io.github.yuroyami.kiteimage.ktor

import io.github.yuroyami.kiteimage.HttpHeaders
import io.github.yuroyami.kiteimage.HttpRequest
import io.github.yuroyami.kiteimage.HttpResponse
import io.github.yuroyami.kiteimage.HttpTransport
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.request
import io.ktor.http.HttpMethod
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable

/**
 * Loads pictures with your Ktor client: `network { transport = KtorTransport(client) }`.
 *
 * The client is a copy of yours that does not follow redirects and does not throw for a status, because the loader takes
 * care of both. It shares the engine with yours, so your client stays open as long as the loader needs it.
 */
public class KtorTransport(client: HttpClient) : HttpTransport {
    private val client = client.config {
        followRedirects = false
        expectSuccess = false
    }

    override suspend fun <T> execute(request: HttpRequest, use: suspend (HttpResponse) -> T): T =
        client.prepareRequest {
            url(request.url)
            method = HttpMethod.parse(request.method)
            request.headers.toList().forEach { (name, value) -> headers.append(name, value) }
            request.body?.let(::setBody)
        }.execute { response -> use(Response(response, response.bodyAsChannel())) }

    private class Response(response: io.ktor.client.statement.HttpResponse, private val body: ByteReadChannel) : HttpResponse {
        override val status: Int = response.status.value
        override val headers: HttpHeaders = HttpHeaders.of(response.headers.entries().flatMap { (name, values) -> values.map { name to it } })
        override val url: String = response.request.url.toString()

        override suspend fun read(into: ByteArray, offset: Int, length: Int): Int = body.readAvailable(into, offset, length)
    }
}
