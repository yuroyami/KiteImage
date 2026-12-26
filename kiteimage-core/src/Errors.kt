package io.github.yuroyami.kiteimage

/** Why a picture did not load. Each kind asks for another reaction. */
public sealed class ImageError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** The request forbids the network, and the picture is not stored. */
    public class NetworkDisabled : ImageError("The picture is not stored, and the request does not allow the network.")

    /** This platform has no built-in HTTP client. */
    public class NoTransport : ImageError("There is no HTTP client. Set `network { transport = … }`.")

    /** Offline, name lookup, TLS or a reset connection. */
    public class Connection(cause: Throwable) : ImageError("The server could not be reached: ${cause.message ?: cause}", cause)

    public class Timeout(public val phase: Phase) : ImageError("The server did not answer in time ($phase).")

    /** The server answered with an error. [bodyStart] holds the first bytes of its page. */
    public class Http(public val status: Int, public val headers: HttpHeaders, public val bodyStart: ByteArray) :
        ImageError("The server answered with status $status.")

    /** The connection ended before the whole picture was there. */
    public class Incomplete(public val expected: Long?, public val received: Long) :
        ImageError("The download ended after $received of ${expected ?: "unknown"} bytes.")

    /** The bytes are no picture, for example the login page of a hotel. */
    public class NotAnImage(public val contentType: String?, public val bytesStart: ByteArray) :
        ImageError("The bytes are no known picture format${contentType?.let { ". The server calls them $it" } ?: ""}.")

    /** No decoder reads this format here. [module] is the artifact to add, for example `kiteimage-heic`. */
    public class UnsupportedFormat(public val format: ImageFormat, public val module: String?) :
        ImageError("No decoder reads ${format.name} here." + (module?.let { " Add the artifact io.github.yuroyami:$it." } ?: ""))

    /** The file is damaged. [attempts] holds what each decoder said. */
    public class Corrupt(public val attempts: List<DecodeAttempt>) :
        ImageError(
            if (attempts.isEmpty()) "The file is damaged or cut off."
            else "No decoder could read the file: " + attempts.joinToString { "${it.engine}: ${it.cause.message ?: it.cause}" },
            attempts.lastOrNull()?.cause,
        )

    /** A limit was reached. Each limit is a setting of the loader. */
    public class TooLarge(public val limit: String, public val allowed: Long, public val actual: Long) :
        ImageError("$limit is limited to $allowed, but this is $actual.")

    /** No source was registered for this type. */
    public class NoSource(public val type: String, detail: String) : ImageError(detail)

    /** A source, an interceptor or a transform of the app failed. */
    public class Failed(cause: Throwable) : ImageError(cause.message ?: cause.toString(), cause)

    /** Somebody else's timeout or cancellation ended the load, not yours. */
    public class Aborted(cause: Throwable) : ImageError("The load was ended by a timeout or a cancellation inside of it.", cause)

    public enum class Phase { Connect, Idle }

    /** The same request will fail in the same way for a while. */
    internal val isLasting: Boolean
        get() = when (this) {
            is Http -> status == 404 || status == 410
            is NotAnImage, is Corrupt, is UnsupportedFormat -> true
            else -> false
        }
}

/** What one decoder said about a file that it could not read. */
public class DecodeAttempt(public val engine: String, public val cause: Throwable)
