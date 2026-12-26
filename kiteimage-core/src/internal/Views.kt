package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.CacheRule
import io.github.yuroyami.kiteimage.DiskStore
import io.github.yuroyami.kiteimage.HttpHeaders
import io.github.yuroyami.kiteimage.ImageError
import io.github.yuroyami.kiteimage.ImageFile
import io.github.yuroyami.kiteimage.ImageRequest
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.MemoryStore
import io.github.yuroyami.kiteimage.Options
import io.github.yuroyami.kiteimage.PixelSize
import io.github.yuroyami.kiteimage.PixelTarget
import io.github.yuroyami.kiteimage.StoredInfo

/** The memory cache, seen from outside. */
internal class MemoryView(
    private val shared: Shared,
    private val resolve: (Any?) -> Resolved,
    private val targetOf: (ImageRequest, PixelSize?) -> PixelTarget?,
) : MemoryStore {
    override val byteSize: Long get() = shared.memory.byteSize
    override var maxBytes: Long
        get() = shared.memory.maxBytes
        set(value) { shared.memory.maxBytes = value }
    override val entries: List<MemoryStore.Entry> get() = shared.memory.entries().map { (group, size, bytes) -> MemoryStore.Entry(readable(group), size, bytes) }

    private fun prefixOf(model: Any?): String? = try { resolve(model).takeIf { it.source != null }?.let { it.picture + "\u0002" } } catch (_: ImageError) { null }

    override fun sizes(model: Any?): List<LoadedImage> = prefixOf(model)?.let { prefix -> shared.memory.images { it.startsWith(prefix) } }.orEmpty()

    override fun put(request: ImageRequest, image: LoadedImage) {
        val r = resolve(request)
        if (r.source == null) return
        val size = PixelSize(image.width, image.height)
        // It counts as the answer for this size, even if the original could give more pixels.
        shared.memory.put(r.group, Rendition(image, size, size == image.info.size || size != neededSize(image.info.size, targetOf(r.request, null)), Birth(null)))
    }

    override fun remove(model: Any?): Boolean = prefixOf(model)?.let { prefix -> shared.memory.remove { it.startsWith(prefix) } } ?: false
    override fun trimTo(bytes: Long) = shared.memory.trimTo(bytes)
    override fun clear() { shared.memory.remove { true } }
}

/** The disk cache, seen from outside. */
internal class DiskView(
    private val disk: DiskCache,
    private val shared: Shared,
    private val resolve: (Any?) -> Resolved,
    private val fetch: suspend (Resolved) -> Original,
) : DiskStore {
    override val byteSize: Long get() = disk.byteSize
    override val maxBytes: Long get() = disk.maxBytes

    private fun DiskEntry.toInfo() = StoredInfo(address, host, account, info, length, storedAt, freshness.isFresh(shared.now()), isPinned, thumbHash)
    private fun keysOf(model: Any?): List<String> = try { resolve(model).variants.map { it.diskKey }.asReversed() } catch (_: ImageError) { emptyList() }

    override fun info(model: Any?): StoredInfo? { disk.warmUp(); return keysOf(model).firstNotNullOfOrNull(disk::peek)?.toInfo() }
    override fun entries(): List<StoredInfo> { disk.warmUp(); return disk.all().map { it.toInfo() } }

    override suspend fun file(model: Any?): ImageFile? {
        for (key in keysOf(model)) disk.read(key)?.let { return ImageFile(it.path, sniffFormat(it.bytes), it.bytes) }
        return null
    }

    override suspend fun put(model: Any?, bytes: ByteArray) {
        val r = resolve(model)
        val variant = r.variants.lastOrNull() ?: throw ImageError.NoSource("local", "Only pictures with a web address have a place in the store.")
        val format = sniffFormat(bytes) ?: throw ImageError.NotAnImage(null, bytes.copyOf(minOf(256, bytes.size)))
        val freshness = freshnessOf(HttpHeaders.Empty, r.request[Options.Rule] ?: CacheRule.Http, shared.now())
        disk.write(variant.diskKey, variant.url, r.source?.host, r.request[Options.Account], bytes, freshness, readHeader(bytes, format)?.info)
        shared.memory.remove { it.startsWith(r.picture + "\u0002") }
        shared.forget { it == r.picture }
    }

    override suspend fun remove(which: (StoredInfo) -> Boolean): Int { disk.find(""); return disk.removeAll { which(it.toInfo()) } }

    override suspend fun pin(model: Any?) {
        for (key in keysOf(model)) if (disk.update(key) { it.copy(isPinned = true) }) return
        val r = resolve(model)
        if (r.variants.isEmpty()) return
        val original = fetch(r)
        val variant = r.variantFor(null)
        if (disk.update(variant.diskKey) { it.copy(isPinned = true) }) return
        // It was too large for the normal place, or the server does not want it stored. The app asked for it by name.
        val stored = disk.write(
            variant.diskKey, variant.url, r.source?.host, r.request[Options.Account], original.bytes,
            original.freshness ?: Freshness(0), readHeader(original.bytes, original.format)?.info, pin = true,
        )
        if (!stored) throw ImageError.Failed(IllegalStateException("The disk did not take the picture."))
    }

    override suspend fun unpin(model: Any?) { for (key in keysOf(model)) disk.update(key) { it.copy(isPinned = false) } }
    override fun pinned(): List<StoredInfo> = entries().filter { it.isPinned }
    override suspend fun clear() { disk.removeAll { !it.isPinned } }
}
