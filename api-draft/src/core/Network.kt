package io.github.yuroyami.kiteimage

/** An HTTP client. The loader pulls the bytes, so progress, limits and previews work with every client. */
public interface HttpTransport {
    /** Calls [use] when the headers are there. Leaving [use], or cancelling, ends the transfer. */
    public suspend fun <T> execute(request: HttpRequest, use: suspend (HttpResponse) -> T): T
}

public interface HttpRequest {
    public val url: String
    public val method: String
    public val headers: HttpHeaders
    public val priority: Priority
    public fun copy(url: String = this.url, headers: HttpHeaders = this.headers): HttpRequest
}

public interface HttpResponse {
    public val status: Int
    public val headers: HttpHeaders
    /** After redirects. */
    public val url: String
    /** Returns the number of bytes, or -1 at the end. */
    public suspend fun read(into: ByteArray, offset: Int, length: Int): Int
}

/** Names without upper and lower case. A name can occur more than once. */
public interface HttpHeaders {
    public operator fun get(name: String): String?
    public fun getAll(name: String): List<String>
    public fun with(name: String, value: String): HttpHeaders
}
