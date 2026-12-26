package io.github.yuroyami.kiteimage

public sealed interface ImageEvent {
    public class Progress(public val received: Long, public val total: Long?) : ImageEvent
    /** The right picture, not yet at its best. */
    public class Preview(public val image: LoadedImage) : ImageEvent
    public class Success(public val image: LoadedImage, public val isStale: Boolean, public val trace: Trace) : ImageEvent
    public class Failure(public val error: ImageError, public val stillShown: LoadedImage?, public val trace: Trace) : ImageEvent
}

public interface ImageResult {
    public val request: ImageRequest
    public val image: LoadedImage?
    public val error: ImageError?
    public val trace: Trace
    /** The answer of an analyzer, for example `result[Palette]`. */
    public operator fun <T : Any> get(analyzer: ImageAnalyzer<T>): T?
}

public sealed class ImageError(message: String? = null, cause: Throwable? = null) : Exception(message, cause) {
    /** Known before any request is sent. */
    public class Offline : ImageError()
    /** The request forbids the network, and the picture is not stored. */
    public class NetworkDisabled : ImageError()
    /** Name lookup, TLS, reset. */
    public class Connection(cause: Throwable) : ImageError(cause = cause)
    public class Timeout(public val phase: Phase) : ImageError()
    public class Http(public val status: Int, public val headers: HttpHeaders, public val bodyStart: ByteArray) : ImageError()
    public class Incomplete(public val expected: Long?, public val received: Long) : ImageError()
    public class NotAnImage(public val contentType: String?, public val bytesStart: ByteArray) : ImageError()
    /** [module] is the artifact to add, for example `kiteimage-heic`. */
    public class UnsupportedFormat(public val format: ImageFormat, public val module: String?) : ImageError()
    public class Corrupt(public val attempts: List<DecodeAttempt>) : ImageError()
    public class TooLarge(public val limit: String, public val actual: Long) : ImageError()
    /** No source was registered for this type. */
    public class NoSource(public val type: String) : ImageError()
    /** Somebody else's timeout or cancellation, not yours. */
    public class Aborted(cause: Throwable) : ImageError(cause = cause)

    public enum class Phase { Connect, Idle }
}

public class DecodeAttempt(public val engine: String, public val cause: Throwable)

/** What happened, step by step. `toString()` prints it as a small table. */
public interface Trace {
    public val origin: Origin
    public val memoryMiss: MemoryMiss?
    public val steps: List<Step>
    public val sharedWith: Int

    public class Step(public val name: String, public val millis: Double, public val detail: String?)
    public enum class Origin { Memory, Derived, Disk, Revalidated, Network, Local }
}

public sealed interface MemoryMiss {
    public data object NotThere : MemoryMiss
    public class TooSmall(public val had: PixelSize, public val needed: PixelSize) : MemoryMiss
    public class NeedsReadablePixels(public val had: PixelSize) : MemoryMiss
    public class ForbiddenByRequest : MemoryMiss
}

/** The plan of the planner: what to show now, and which way to the needed pixels. */
public interface Plan {
    public val now: String
    public val path: List<String>
}
