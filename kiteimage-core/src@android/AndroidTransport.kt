package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.HttpHeaders
import io.github.yuroyami.kiteimage.HttpRequest
import io.github.yuroyami.kiteimage.HttpResponse
import io.github.yuroyami.kiteimage.HttpTransport
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine

/** The HTTP client of Android. */
internal object AndroidTransport : HttpTransport {
    override suspend fun <T> execute(request: HttpRequest, use: suspend (HttpResponse) -> T): T {
        val connection = URL(request.url.replace(" ", "%20")).openConnection() as HttpURLConnection
        try {
            val status = connection.blocking {
                requestMethod = request.method
                instanceFollowRedirects = false
                useCaches = false
                connectTimeout = 15_000
                readTimeout = 60_000
                request.headers.toList().forEach { (name, value) -> addRequestProperty(name, value) }
                request.body?.let { body -> doOutput = true; outputStream.use { it.write(body) } }
                responseCode
            }
            val headers = HttpHeaders.of(connection.headerFields.flatMap { (name, values) -> if (name == null) emptyList() else values.map { name to it } })
            val stream = connection.blocking { if (status >= 400) errorStream else inputStream }
            return use(Response(connection, status, headers, stream))
        } finally {
            // Without this call, the rest of a transfer that was ended early would still be read.
            Dispatchers.IO.dispatch(EmptyCoroutineContext) { connection.disconnect() }
        }
    }

    private class Response(private val connection: HttpURLConnection, override val status: Int, override val headers: HttpHeaders, private val stream: InputStream?) : HttpResponse {
        override val url: String get() = connection.url.toString()
        override suspend fun read(into: ByteArray, offset: Int, length: Int): Int = connection.blocking { stream?.read(into, offset, length) ?: -1 }
    }

    /** A blocked read does not hear an interrupt. Only the end of the connection ends it. */
    private suspend fun <T> HttpURLConnection.blocking(work: HttpURLConnection.() -> T): T = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { Dispatchers.IO.dispatch(EmptyCoroutineContext) { disconnect() } }
        Dispatchers.IO.dispatch(continuation.context) {
            try { continuation.resume(work()) { _, _, _ -> } } catch (e: Exception) { continuation.resumeWithException(e) }
        }
    }
}
