package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.FetchInterceptor
import io.github.yuroyami.kiteimage.FetchedBytes
import io.github.yuroyami.kiteimage.HttpHeaders
import io.github.yuroyami.kiteimage.HttpRequest
import io.github.yuroyami.kiteimage.HttpResponse
import io.github.yuroyami.kiteimage.HttpTransport
import io.github.yuroyami.kiteimage.ImageError
import io.github.yuroyami.kiteimage.hostOf
import io.github.yuroyami.kiteimage.resolveUrl
import io.github.yuroyami.kiteimage.isCredential
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

internal class DownloadRules(
    val maxBytes: Long,
    val retries: Int,
    val connectTimeout: Duration,
    val idleTimeout: Duration,
    val publicHostsOnly: Boolean,
    val maxRedirects: Int = 5,
)

/** Gets whole answers: follows redirects, tries again, goes on where a download was cut off, and keeps to the limits. */
internal class Downloader(
    private val transport: HttpTransport,
    private val interceptors: List<FetchInterceptor>,
    private val rules: DownloadRules,
    private val now: () -> Long,
) {
    /** What a cut-off download left behind. */
    private class Partial { var bytes = ByteArray(0); var length = 0; var etag: String? = null; var headers = HttpHeaders.Empty; var total: Long? = null }

    /**
     * @param sensitive names of headers that must stay with the first host.
     * @param progress gets the received and the expected number of bytes.
     */
    suspend fun download(request: HttpRequest, sensitive: Set<String>, progress: (Long, Long?) -> Unit): FetchedBytes {
        suspend fun proceed(next: Int, request: HttpRequest): FetchedBytes =
            if (next == interceptors.size) withRetries(request, sensitive, progress)
            else interceptors[next].intercept(request) { proceed(next + 1, it) }
        return proceed(0, request)
    }

    private suspend fun withRetries(request: HttpRequest, sensitive: Set<String>, progress: (Long, Long?) -> Unit): FetchedBytes {
        val partial = Partial()
        var attempt = 0
        while (true) {
            var wait: Duration? = null
            val failure = try {
                val answer = withRedirects(request, sensitive, partial, progress)
                if (answer.status !in RETRY) return answer
                wait = answer.headers["Retry-After"]?.let { text ->
                    text.trim().toLongOrNull()?.seconds ?: parseHttpDate(text)?.let { (it - now()).milliseconds }
                }
                if (attempt >= rules.retries) return answer
                null
            } catch (e: ImageError) {
                if (e !is ImageError.Connection && e !is ImageError.Timeout && e !is ImageError.Incomplete) throw e
                e
            }
            if (attempt >= rules.retries) throw failure!!
            // A server that wants a long pause gets it with the next load, not while a user looks at the empty place.
            if (wait != null && wait > 30.seconds) wait = 30.seconds
            delay(wait?.coerceAtLeast(Duration.ZERO) ?: (400.milliseconds * (1 shl attempt) * (0.75 + Random.nextDouble() / 2)))
            attempt++
        }
    }

    private suspend fun withRedirects(first: HttpRequest, sensitive: Set<String>, partial: Partial, progress: (Long, Long?) -> Unit): FetchedBytes {
        var request = first
        repeat(rules.maxRedirects + 1) {
            if (rules.publicHostsOnly) refusePrivate(request.url)
            var target: String? = null
            val answer = exchange(request, partial, progress) { target = it }
            val location = target ?: return answer
            val url = resolveUrl(request.url, location)
            val isHttp = url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)
            if (!isHttp) throw ImageError.Connection(IllegalStateException("The server sent the request on to an address that is no web address."))
            val sameOrigin = hostOf(url) == hostOf(request.url) && !(request.url.startsWith("https", true) && !url.startsWith("https", true))
            val kept = if (sameOrigin) request.headers.toList() else request.headers.toList().filterNot { (name, _) -> isCredential(name) || name.lowercase() in sensitive }
            val asGet = answer.status == 303 || (answer.status in 301..302 && request.method == "POST")
            request = if (asGet) HttpRequest(url, "GET", HttpHeaders.of(kept), request.priority) else request.copy(url, HttpHeaders.of(kept))
        }
        throw ImageError.Connection(IllegalStateException("The server sent the request on more than ${rules.maxRedirects} times."))
    }

    private suspend fun exchange(request: HttpRequest, partial: Partial, progress: (Long, Long?) -> Unit, onRedirect: (String) -> Unit): FetchedBytes {
        val resumable = partial.length > 0 && partial.etag != null && request.method == "GET"
        val headers = if (resumable) request.headers.with("Range", "bytes=${partial.length}-").with("If-Range", partial.etag!!) else request.headers
        val sent = request.copy(headers = headers)
        return guarded {
            coroutineScope {
                val connected = CompletableDeferred<Unit>()
                val work = async {
                    try {
                        transport.execute(sent) { response ->
                            connected.complete(Unit)
                            receive(request, response, partial, progress, onRedirect)
                        }
                    } finally {
                        connected.complete(Unit)
                    }
                }
                // A limit for the time until the headers are there. After that, each read has its own limit.
                if (withTimeoutOrNull(rules.connectTimeout) { connected.await() } == null) {
                    work.cancel()
                    throw ImageError.Timeout(ImageError.Phase.Connect)
                }
                work.await()
            }
        }
    }

    private suspend fun receive(request: HttpRequest, response: HttpResponse, partial: Partial, progress: (Long, Long?) -> Unit, onRedirect: (String) -> Unit): FetchedBytes {
        val status = response.status
        val location = response.headers["Location"]
        if (status in REDIRECT && location != null) {
            onRedirect(location)
            return FetchedBytes(status, response.headers, ByteArray(0))
        }
        // A client that follows redirects by itself can end at a private address too.
        if (rules.publicHostsOnly && response.url != request.url) refusePrivate(response.url)
        val goesOn = status == 206 && response.headers["Content-Range"]?.substringAfter("bytes ")?.substringBefore('-')?.trim()?.toLongOrNull() == partial.length.toLong()
        if (status == 206 && !goesOn) throw ImageError.Incomplete(null, partial.length.toLong())
        val encoded = response.headers["Content-Encoding"].let { it != null && !it.equals("identity", ignoreCase = true) }
        // The declared length counts the compressed bytes, and the client has unpacked them already.
        val declared = if (encoded) null else response.headers["Content-Length"]?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
        if (!goesOn) {
            partial.length = 0
            partial.headers = response.headers
            partial.total = declared
            // Only a strong tag says that the rest belongs to the same bytes.
            partial.etag = response.headers["ETag"]?.takeIf { !it.startsWith("W/") && status == 200 && !encoded }
        }
        val total = partial.total
        if (status != 200 && !goesOn) {
            // Error pages are only read for the message.
            val start = ByteArray(1024)
            var length = 0
            while (length < start.size) { val n = read(response, start, length, start.size - length); if (n < 0) break; length += n }
            partial.length = 0
            return FetchedBytes(status, response.headers, start.copyOf(length))
        }
        if (total != null && total > rules.maxBytes) throw ImageError.TooLarge("The size of a download", rules.maxBytes, total)
        if (partial.bytes.isEmpty()) partial.bytes = ByteArray((total ?: 65_536).coerceIn(1024, 1 shl 20).toInt())
        while (true) {
            currentCoroutineContext().ensureActive()
            if (partial.length == partial.bytes.size) {
                val wanted = minOf(partial.bytes.size * 2L, maxOf(total ?: 0, partial.bytes.size + 1L).let { if (total == null) Long.MAX_VALUE else it }, rules.maxBytes + 1)
                partial.bytes = partial.bytes.copyOf(wanted.toInt())
            }
            val n = read(response, partial.bytes, partial.length, partial.bytes.size - partial.length)
            if (n < 0) break
            partial.length += n
            if (partial.length > rules.maxBytes) throw ImageError.TooLarge("The size of a download", rules.maxBytes, partial.length.toLong())
            progress(partial.length.toLong(), total)
        }
        if (total != null && partial.length < total) throw ImageError.Incomplete(total, partial.length.toLong())
        val body = if (partial.length == partial.bytes.size) partial.bytes else partial.bytes.copyOf(partial.length)
        return FetchedBytes(200, partial.headers, body)
    }

    private suspend fun read(response: HttpResponse, into: ByteArray, offset: Int, length: Int): Int =
        withTimeoutOrNull(rules.idleTimeout) { response.read(into, offset, length) } ?: throw ImageError.Timeout(ImageError.Phase.Idle)

    /** Every failure of a client becomes an [ImageError]. A cancellation of the caller stays one. */
    private suspend fun <T> guarded(block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        throw ImageError.Aborted(e)
    } catch (e: ImageError) {
        throw e
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        // Some clients wrap what the reading code threw.
        throw generateSequence(e.cause) { it.cause }.take(8).filterIsInstance<ImageError>().firstOrNull() ?: ImageError.Connection(e)
    }

    private suspend fun refusePrivate(url: String) {
        val host = hostOf(url) ?: return
        if (isPrivateAddress(host) || addressesOf(host).any(::isPrivateAddress)) {
            throw ImageError.Connection(IllegalStateException("$host is a private address, and `publicHostsOnly` is on."))
        }
    }

    private companion object {
        val RETRY = setOf(408, 429, 502, 503, 504)
        val REDIRECT = setOf(301, 302, 303, 307, 308)
    }
}

/** Loopback, private, link-local and other addresses that no public server has. */
internal fun isPrivateAddress(host: String): Boolean {
    val name = host.trim('[', ']').substringBefore('%').lowercase()
    if (name == "localhost" || name.endsWith(".localhost") || name.endsWith(".local") || name.endsWith(".internal")) return true
    if (':' in name) {
        val mapped = name.substringAfterLast(':')
        if ('.' in mapped) return isPrivateAddress(mapped)
        return name == "::" || name == "::1" || name.startsWith("fc") || name.startsWith("fd") || name.startsWith("fe8") ||
            name.startsWith("fe9") || name.startsWith("fea") || name.startsWith("feb") || name.startsWith("ff") || name.startsWith("::ffff:") || name.startsWith("64:ff9b:")
    }
    // "127.1", "0x7f.1" and "2130706433" are addresses too. A name of digits only cannot be a public host.
    val parts = name.trimEnd('.').split('.')
    if (parts.any { it.isEmpty() || !(it.all(Char::isDigit) || it.startsWith("0x")) }) return false
    if (parts.size != 4 || parts.any { it.length > 1 && it.startsWith('0') }) return true
    val (a, b) = parts.map { it.toIntOrNull() ?: return true }
    return a == 0 || a == 10 || a == 127 || a >= 224 || (a == 100 && b in 64..127) || (a == 169 && b == 254) ||
        (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 192 && b == 0) || (a == 198 && b in 18..19)
}
