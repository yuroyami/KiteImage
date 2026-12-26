package io.github.yuroyami.kiteimage

/** Where the bytes of a picture come from. */
public sealed interface ImageSource {
    /** The identity of the picture, for all caches. */
    public val key: String
    public val host: String? get() = null

    public class Url(public val url: String) : ImageSource { override val key: String get() = url }
    public class File(public val path: String) : ImageSource { override val key: String get() = path }

    /** Bytes that you have, or that you can get. */
    public class Bytes(override val key: String, public val read: suspend () -> ByteArray) : ImageSource {
        public constructor(bytes: ByteArray) : this(key = TODO(), read = { bytes })
    }

    /** The same picture in several widths, like `srcset`. */
    public class Responsive(public val widths: List<Pair<String, Int>>) : ImageSource { override val key: String get() = TODO() }

    /** One picture for the light theme and one for the dark theme. */
    public class Themed(public val light: Any, public val dark: Any) : ImageSource { override val key: String get() = TODO() }

    /** Your own kind of source. */
    public interface Custom : ImageSource { public suspend fun open(): ByteSource }

    public companion object
}

/** Bytes that can be opened many times, in pieces or as a file. */
public interface ByteSource {
    public val size: Long?
    /** The path, when the bytes are a file. Platform decoders then read it themselves. */
    public val path: String?
    public suspend fun read(offset: Long, into: ByteArray, start: Int = 0, length: Int = into.size): Int
    public suspend fun readAll(): ByteArray
}

public interface ImageFile {
    public val path: String?
    public val info: ImageInfo
    public suspend fun readBytes(): ByteArray
}
