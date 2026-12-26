package io.github.yuroyami.kiteimage

/** What the memory has for a request, right now. */
public sealed interface MemoryAnswer {
    /** Good enough, show it. */
    public class Ready(public val image: LoadedImage) : MemoryAnswer

    /** The right picture in the wrong size. Show it while the right one loads. */
    public class Preview(public val image: LoadedImage) : MemoryAnswer
    public data object None : MemoryAnswer
}

/** Pictures in memory, with up to three sizes of each. */
public interface MemoryStore {
    /** Bytes in use. */
    public val byteSize: Long
    public var maxBytes: Long
    public val entries: List<Entry>

    /** Every size of one picture. */
    public fun sizes(model: Any?): List<LoadedImage>

    /** Adds a picture of your own, as the answer for this request. */
    public fun put(request: ImageRequest, image: LoadedImage)

    /** Removes all sizes of one picture. */
    public fun remove(model: Any?): Boolean

    /** Gives up the pictures that were not used for the longest time. */
    public fun trimTo(bytes: Long)
    public fun clear()

    public class Entry(public val key: String, public val size: PixelSize, public val byteSize: Long)
}

/** Original files on disk, and what is known about each. A problem with the disk never fails a picture. */
public interface DiskStore {
    /** Bytes in use. It is 0 until the index is read. */
    public val byteSize: Long

    /** Limit without the pinned files. */
    public val maxBytes: Long

    /** Answered from memory, without I/O. `null` while the index is not read yet. */
    public fun info(model: Any?): StoredInfo?
    public fun entries(): List<StoredInfo>

    /** The original, or `null` when it is not stored. */
    public suspend fun file(model: Any?): ImageFile?

    /** Stores a file of your own as the original of this model. */
    public suspend fun put(model: Any?, bytes: ByteArray)

    /** Removes all entries that fit. Returns how many. */
    public suspend fun remove(which: (StoredInfo) -> Boolean): Int

    /** Downloads the picture if needed, and keeps it until it is unpinned. For offline use. */
    public suspend fun pin(model: Any?)
    public suspend fun unpin(model: Any?)
    public fun pinned(): List<StoredInfo>

    /** Removes everything that is not pinned. */
    public suspend fun clear()
}

/** What is known about a stored picture. */
public class StoredInfo internal constructor(
    /** Without its query, because queries can contain secrets. */
    public val address: String,
    public val host: String?,
    public val account: String?,
    /** `null` until the picture was decoded once. */
    public val image: ImageInfo?,
    public val byteSize: Long,
    public val storedAtMillis: Long,
    public val isFresh: Boolean,
    public val isPinned: Boolean,
    /** A [ThumbHash], once the picture was decoded. */
    public val thumbHash: ByteArray?,
)

/** Encrypts stored files. Platform decoders then get the bytes and not the path. */
public interface StoreCipher {
    public fun encrypt(plain: ByteArray): ByteArray
    public fun decrypt(secret: ByteArray): ByteArray
}
