package io.github.yuroyami.kiteimage

public sealed interface MemoryAnswer {
    /** Good enough, show it. */
    public class Ready(public val image: LoadedImage) : MemoryAnswer
    /** The right picture in the wrong size. Show it while loading. */
    public class Preview(public val image: LoadedImage) : MemoryAnswer
    public data object None : MemoryAnswer
}

/** Pictures in memory, with several sizes of each. */
public interface MemoryStore {
    public val byteSize: Long
    public var maxBytes: Long
    public val entries: List<Entry>
    public fun sizes(model: Any?): List<LoadedImage>
    public fun put(request: ImageRequest, image: LoadedImage)
    public fun remove(model: Any?): Boolean
    public fun trimTo(bytes: Long)
    public fun clear()

    public class Entry(public val key: String, public val size: PixelSize, public val byteSize: Long, public val account: String?)
}

/** Files on disk, and what is known about each picture. */
public interface DiskStore {
    public val byteSize: Long
    public var maxBytes: Long
    /** Answered from memory, without I/O. */
    public fun info(model: Any?): StoredInfo?
    public fun entries(): List<StoredInfo>
    public suspend fun file(model: Any?): ImageFile?
    public suspend fun put(model: Any?, bytes: ByteArray, rule: CacheRule = CacheRule.Forever)
    public suspend fun remove(which: (StoredInfo) -> Boolean): Int
    /** Keeps a picture until it is unpinned, for offline use. */
    public suspend fun pin(model: Any?)
    public suspend fun unpin(model: Any?)
    public suspend fun pinned(): List<StoredInfo>
    public suspend fun clear()
}

public interface StoredInfo {
    /** Without its query, because queries can contain secrets. */
    public val address: String
    public val host: String?
    public val account: String?
    public val info: ImageInfo
    public val byteSize: Long
    public val storedAtMillis: Long
    public val isFresh: Boolean
    public val thumbHash: ByteArray?
}
