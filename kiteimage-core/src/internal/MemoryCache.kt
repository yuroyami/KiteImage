package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.ImageTransform
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.PixelSize
import io.github.yuroyami.kiteimage.PixelTarget
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/** Where pixels came from. It tells whether they are still current. */
internal class Birth(
    val decoder: String?,
    /** The width that the server was asked for. The largest number stands for the whole picture. */
    val variant: Int = Int.MAX_VALUE,
    /** The state of the file that the picture came from. */
    val stamp: String? = null,
    val checksum: Int = 0,
    freshness: Freshness? = null,
) {
    /** `null` for sources that never change. */
    @Volatile
    var freshness: Freshness? = freshness
}

/** The pixels of one picture, made with one recipe, at one size. */
internal class Rendition(
    val image: LoadedImage,
    /** The size before the transforms. */
    val basis: PixelSize,
    /** Nothing sharper exists. */
    val isWhole: Boolean,
    val birth: Birth,
) {
    private val lock = SynchronizedObject()
    private var known = emptyMap<String, Any>()

    /** The answers of analyzers. */
    var facts: Map<String, Any>
        get() = synchronized(lock) { known }
        set(value) = synchronized(lock) { known = known + value }
}

/** The best that is there: [verdict] tells whether it is good enough. */
internal class Found(val rendition: Rendition, val verdict: Verdict)

/**
 * Several sizes for each picture. The last used go last. Pictures that were loaded ahead of time are given up first,
 * until somebody shows them.
 */
internal class MemoryCache(maxBytes: Long, private val onEvicted: (key: String, bytes: Long) -> Unit = { _, _ -> }) {
    private data class Slot(val group: String, val size: PixelSize)
    private class WeakRendition(val rendition: WeakRef<LoadedImage>, val basis: PixelSize, val isWhole: Boolean, val birth: Birth, val facts: Map<String, Any>)

    private val lock = SynchronizedObject()
    private val shown = LinkedHashMap<Slot, Rendition>()
    private val ahead = LinkedHashMap<Slot, Rendition>()
    private val groups = HashMap<String, MutableSet<Slot>>()
    private val weak = HashMap<String, MutableList<WeakRendition>>()
    private var bytes = 0L
    private var puts = 0

    val byteSize: Long get() = synchronized(lock) { bytes }

    var maxBytes: Long = maxBytes
        get() = synchronized(lock) { field }
        set(value) {
            synchronized(lock) { field = value }
            trimTo(value)
        }

    /** [target] is `null` for the original size. [variant] is the width that a server would be asked for. [touch] marks the picture as used. */
    fun find(group: String, target: PixelTarget?, exact: Boolean, transforms: List<ImageTransform>, variant: Int = 0, touch: Boolean = true): Found? = synchronized(lock) {
        revive(group)
        var best: Pair<Slot, Found>? = null
        for (slot in groups[group].orEmpty()) {
            val rendition = shown[slot] ?: ahead[slot] ?: continue
            var verdict = judge(rendition.basis, rendition.isWhole, neededSize(rendition.image.info.size, target), exact, transforms)
            // A small version from the server says nothing about how sharp the picture can be.
            if (verdict == Verdict.Ready && rendition.birth.variant < variant) verdict = if (transforms.all { it.sizeIndependent }) Verdict.Preview else Verdict.Useless
            if (verdict == Verdict.Useless) continue
            val old = best
            val isBetter = old == null || verdict < old.second.verdict ||
                // The smallest that is good enough, or the largest preview.
                (verdict == old.second.verdict && (slot.size.width < old.first.size.width) == (verdict == Verdict.Ready))
            if (isBetter) best = slot to Found(rendition, verdict)
        }
        best?.also { (slot, found) ->
            if (touch) { shown.remove(slot); ahead.remove(slot); shown[slot] = found.rendition }
        }?.second
    }

    fun put(group: String, rendition: Rendition, isAhead: Boolean = false) {
        val size = rendition.image.byteSize
        val evicted = synchronized(lock) {
            if (++puts % 64 == 0) dropDead()
            weak.getOrPut(group) { mutableListOf() }.apply {
                removeAll { it.basis == rendition.basis }
                add(WeakRendition(WeakRef(rendition.image), rendition.basis, rendition.isWhole, rendition.birth, rendition.facts))
            }
            // A picture that is larger than the cache must not empty it.
            if (size > maxBytes) return
            val slots = groups.getOrPut(group) { mutableSetOf() }
            // Resizing a window makes many sizes that are nearly equal. The new one takes the place of the old one.
            slots.filter { near(it.size.width, rendition.basis.width) && near(it.size.height, rendition.basis.height) }.forEach(::drop)
            slots.toList().filter { it in shown || it in ahead }.let { if (it.size >= 3) drop(it.first()) }
            val slot = Slot(group, rendition.basis)
            groups.getOrPut(group) { mutableSetOf() } += slot
            (if (isAhead) ahead else shown)[slot] = rendition
            bytes += size
            shrinkTo(maxBytes)
        }
        evicted.forEach { (key, bytes) -> onEvicted(key, bytes) }
    }

    fun trimTo(limit: Long) {
        synchronized(lock) { shrinkTo(limit) }.forEach { (key, bytes) -> onEvicted(key, bytes) }
    }

    /** Removes the pictures whose group fits, also those that a view still shows. */
    fun remove(which: (group: String) -> Boolean): Boolean = synchronized(lock) {
        val found = groups.keys.filter(which)
        found.forEach { group -> groups[group]?.toList()?.forEach(::drop) }
        val faded = weak.keys.filter(which)
        faded.forEach { weak.remove(it) }
        found.isNotEmpty() || faded.isNotEmpty()
    }

    fun entries(): List<Triple<String, PixelSize, Long>> =
        synchronized(lock) { (ahead + shown).map { (slot, rendition) -> Triple(slot.group, slot.size, rendition.image.byteSize) } }

    fun images(which: (group: String) -> Boolean): List<LoadedImage> =
        synchronized(lock) { (ahead + shown).filterKeys { which(it.group) }.values.map { it.image } }

    private fun near(a: Int, b: Int) = a == b || (a > 64 && b > 64 && a in (b * 0.9).toInt()..(b * 1.1).toInt())

    private fun drop(slot: Slot) {
        val rendition = shown.remove(slot) ?: ahead.remove(slot) ?: return
        bytes -= rendition.image.byteSize
        groups[slot.group]?.let { it.remove(slot); if (it.isEmpty()) groups.remove(slot.group) }
    }

    private fun shrinkTo(limit: Long): List<Pair<String, Long>> {
        val evicted = mutableListOf<Pair<String, Long>>()
        while (bytes > limit) {
            val slot = ahead.keys.firstOrNull() ?: shown.keys.firstOrNull() ?: break
            evicted += slot.group to (ahead[slot] ?: shown.getValue(slot)).image.byteSize
            drop(slot)
        }
        return evicted
    }

    /** Pictures that are still alive in a view come back into the cache without a decode. */
    private fun revive(group: String) {
        val list = weak[group] ?: return
        for (entry in list) {
            val slot = Slot(group, entry.basis)
            if (slot in shown || slot in ahead) continue
            val image = entry.rendition.get() ?: continue
            if (bytes + image.byteSize > maxBytes) continue
            shown[slot] = Rendition(image, entry.basis, entry.isWhole, entry.birth).also { it.facts = entry.facts }
            groups.getOrPut(group) { mutableSetOf() } += slot
            bytes += image.byteSize
        }
    }

    private fun dropDead() {
        val groups = weak.iterator()
        while (groups.hasNext()) {
            val list = groups.next().value
            list.removeAll { it.rendition.get() == null }
            if (list.isEmpty()) groups.remove()
        }
    }
}
