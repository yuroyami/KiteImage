package io.github.yuroyami.kiteimage

/**
 * An HTTP client. The loader pulls the bytes, so progress, limits and resumed downloads work with every client.
 *
 * An implementation does not follow redirects if it can avoid it: the loader follows them, and keeps credentials with
 * the host that they were meant for.
 */
public interface HttpTransport {
    /** Calls [use] when the headers are there. Leaving [use], or cancelling, ends the transfer. */
    public suspend fun <T> execute(request: HttpRequest, use: suspend (HttpResponse) -> T): T
}

/** One request to a server. */
public class HttpRequest(
    public val url: String,
    public val method: String = "GET",
    public val headers: HttpHeaders = HttpHeaders.Empty,
    public val priority: Priority = Priority.Normal,
    public val body: ByteArray? = null,
) {
    public fun copy(url: String = this.url, headers: HttpHeaders = this.headers): HttpRequest =
        HttpRequest(url, method, headers, priority, body)

    /** Leaves out the query and the headers, because they can contain secrets. */
    override fun toString(): String = "$method ${withoutQuery(url)}"
}

/** The answer of a server. It is valid only inside the `use` block of [HttpTransport.execute]. */
public interface HttpResponse {
    public val status: Int
    public val headers: HttpHeaders

    /** The address that answered. It differs from the request only if the client followed a redirect by itself. */
    public val url: String

    /** Reads up to [length] bytes. Returns the number of bytes, or -1 at the end. */
    public suspend fun read(into: ByteArray, offset: Int, length: Int): Int
}

/** Header lines. Upper and lower case do not matter in names, and a name can occur more than once. */
public class HttpHeaders private constructor(private val lines: List<Pair<String, String>>) {
    /** The last value of [name]. */
    public operator fun get(name: String): String? = lines.lastOrNull { it.first.equals(name, ignoreCase = true) }?.second

    public fun getAll(name: String): List<String> = lines.filter { it.first.equals(name, ignoreCase = true) }.map { it.second }

    /** Replaces every line of [name]. */
    public fun with(name: String, value: String): HttpHeaders = HttpHeaders(without(name).lines + (name to value))

    public fun without(name: String): HttpHeaders = HttpHeaders(lines.filterNot { it.first.equals(name, ignoreCase = true) })

    /** All lines, in their order. */
    public fun toList(): List<Pair<String, String>> = lines

    override fun equals(other: Any?): Boolean = other is HttpHeaders && other.lines == lines
    override fun hashCode(): Int = lines.hashCode()

    /** Only the names, because values can contain secrets. */
    override fun toString(): String = lines.joinToString(prefix = "[", postfix = "]") { it.first }

    public companion object {
        public val Empty: HttpHeaders = HttpHeaders(emptyList())
        public fun of(lines: List<Pair<String, String>>): HttpHeaders = HttpHeaders(lines.toList())
        public fun of(vararg lines: Pair<String, String>): HttpHeaders = HttpHeaders(lines.toList())
    }
}

internal fun withoutQuery(url: String): String = url.substringBefore('#').substringBefore('?')

/** The host in lower case, without user, password and port. */
internal fun hostOf(url: String): String? {
    val rest = url.substringAfter("://", "").ifEmpty { return null }
    val authority = rest.takeWhile { it != '/' && it != '?' && it != '#' }.substringAfterLast('@')
    val host = if (authority.startsWith('[')) authority.substringBefore(']') + "]" else authority.substringBefore(':')
    return host.lowercase().ifEmpty { null }
}

internal fun resolveUrl(base: String, location: String): String {
    val scheme = base.substringBefore("://")
    val origin = scheme + "://" + base.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' }
    return when {
        Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:").containsMatchIn(location) -> location
        location.startsWith("//") -> "$scheme:$location"
        location.startsWith("/") -> origin + location
        location.startsWith("?") -> withoutQuery(base) + location
        else -> {
            val path = withoutQuery(base).removePrefix(origin)
            val parts = (path.substringBeforeLast('/', "") + "/" + location.substringBefore('?')).split('/')
            val kept = mutableListOf<String>()
            for (part in parts) when (part) {
                ".", "" -> Unit
                ".." -> kept.removeLastOrNull()
                else -> kept += part
            }
            val query = if ('?' in location) "?" + location.substringAfter('?') else ""
            origin + "/" + kept.joinToString("/") + (if (location.substringBefore('?').endsWith("/")) "/" else "") + query
        }
    }
}
