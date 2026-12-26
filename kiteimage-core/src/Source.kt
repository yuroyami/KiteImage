package io.github.yuroyami.kiteimage

/** Where the bytes of a picture come from. */
public sealed interface ImageSource {
    /** The identity of the picture, for all caches. */
    public val key: String

    /** The server, when there is one. */
    public val host: String? get() = null

    /** A picture on a server. */
    public class Url(public val url: String) : ImageSource {
        override val key: String get() = url
        override val host: String? get() = hostOf(url)
        override fun equals(other: Any?): Boolean = other is Url && other.url == url
        override fun hashCode(): Int = url.hashCode()
        override fun toString(): String = withoutQuery(url)
    }

    /** A file on this device. When the file changes, the picture changes too. */
    public class File(public val path: String) : ImageSource {
        override val key: String get() = "file:$path"
        override fun equals(other: Any?): Boolean = other is File && other.path == path
        override fun hashCode(): Int = path.hashCode()
        override fun toString(): String = path
    }

    /** Bytes that you have, or that you can get. Two sources with the same [key] are the same picture. */
    public class Bytes(override val key: String, public val read: suspend () -> ByteArray) : ImageSource {
        /** The key is a hash of the bytes. */
        public constructor(bytes: ByteArray) : this("bytes:" + contentKey(bytes), { bytes })

        override fun equals(other: Any?): Boolean = other is Bytes && other.key == key
        override fun hashCode(): Int = key.hashCode()
        override fun toString(): String = "bytes($key)"
    }

    /**
     * The same picture in several widths, like `srcset` in HTML. The loader takes the smallest width that is large
     * enough. All widths are one picture for the caches.
     */
    public class Responsive(public val widths: List<Pair<String, Int>>) : ImageSource {
        init { require(widths.isNotEmpty()) { "A responsive source needs at least one address." } }
        override val key: String get() = "responsive:" + widths.maxBy { it.second }.first
        override val host: String? get() = hostOf(widths.first().first)
        override fun equals(other: Any?): Boolean = other is Responsive && other.widths == widths
        override fun hashCode(): Int = widths.hashCode()
        override fun toString(): String = withoutQuery(widths.maxBy { it.second }.first)
    }

    /** Your own kind of source. */
    public interface Custom : ImageSource {
        public suspend fun open(): ByteSource
    }
}

/** Bytes that can be read many times, in pieces or as a file. */
public interface ByteSource {
    public val size: Long?

    /** The path, when the bytes are a plain file. Platform decoders then read it themselves. */
    public val path: String? get() = null

    /** All bytes. The caller must not change the array. */
    public suspend fun readAll(): ByteArray
}

/** A [ByteSource] over an array. The array must not change afterwards. */
public class MemoryBytes(private val bytes: ByteArray, override val path: String? = null) : ByteSource {
    override val size: Long get() = bytes.size.toLong()
    override suspend fun readAll(): ByteArray = bytes
}

/** The original file of a picture, as [ImageLoader.download] returns it. */
public class ImageFile internal constructor(
    /** Where the file is on this device. `null` when it is only in memory. */
    public val path: String?,
    public val format: ImageFormat?,
    private val bytes: ByteArray,
) {
    public val size: Int get() = bytes.size
    public fun readBytes(): ByteArray = bytes.copyOf()
}
