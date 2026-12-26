package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.ImageFormat
import io.github.yuroyami.kiteimage.ImageInfo
import io.github.yuroyami.kiteimage.StoreCipher
import io.github.yuroyami.kiteimage.contentKey
import io.github.yuroyami.kiteimage.withoutQuery
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.readByteArray
import kotlinx.io.readString
import kotlinx.io.write
import kotlinx.io.writeString

/** One line of the index. It never changes: a new version of a picture is a new entry with a new file. */
internal data class DiskEntry(
    val id: String,
    /** Counts up for each version of the same picture. */
    val version: Long,
    val address: String,
    val host: String?,
    val account: String?,
    /** Bytes of the file on disk. */
    val length: Long,
    val checksum: Int?,
    val storedAt: Long,
    val freshness: Freshness,
    val usedAt: Long,
    val isPinned: Boolean = false,
    val info: ImageInfo? = null,
    val thumbHash: ByteArray? = null,
) {
    val fileName: String get() = "$id-$version"
}

internal class DiskHit(val entry: DiskEntry, val bytes: ByteArray, val path: String?)

/**
 * Originals as plain files, and an index of what is known about them.
 *
 * A file never changes after it has its name, so readers need no lock and old bytes cannot mix with new facts. The index
 * is a log with a checksum in each line. A line that is damaged or cut off is left out, and a file without a line is
 * found by its name.
 */
internal class DiskCache(
    private val files: FileSystem,
    private val root: Path,
    limit: () -> Long,
    private val cipher: StoreCipher?,
    scope: CoroutineScope,
    private val now: () -> Long,
) {
    private val originals = Path(root, "o")
    private val index = Path(root, "index")
    private val writing = Mutex()
    private val lock = SynchronizedObject()
    private val entries = LinkedHashMap<String, DiskEntry>()
    private var lines = 0
    private var isLoaded = false
    private var brokenUntil = 0L
    private val loading: Deferred<Unit> = scope.async(ioContext, CoroutineStart.LAZY) { load() }

    /** Worked out late, because it can ask the disk for its free space. */
    val maxBytes: Long by lazy(limit)

    val byteSize: Long get() = synchronized(lock) { entries.values.sumOf { it.length } }

    /** Reads the index in the background, so that [peek] has answers soon. */
    fun warmUp() { loading.start() }

    fun peek(key: String): DiskEntry? = synchronized(lock) { entries[contentKey(key.encodeToByteArray())] }
    fun all(): List<DiskEntry> = synchronized(lock) { entries.values.toList() }

    suspend fun find(key: String): DiskEntry? { loading.await(); return peek(key) }

    /** The bytes of a picture. A damaged file is removed, and counts as not there. */
    suspend fun read(key: String): DiskHit? {
        val entry = find(key) ?: return null
        return withContext(ioContext) {
            val path = Path(originals, entry.fileName)
            val stored = attempt { files.source(path).buffered().use { it.readByteArray() } }
            val bytes = if (stored == null || !entry.fits(stored)) null else if (cipher == null) stored else runCatching { cipher.decrypt(stored) }.getOrNull()
            if (bytes == null) {
                // A newer version can have replaced the file in the meantime.
                if (peek(key) == entry) remove(listOf(entry))
                return@withContext null
            }
            // Only in memory. The time goes to the disk with the next line of this entry, or when the log is written anew.
            synchronized(lock) { entries[entry.id]?.let { entries[entry.id] = it.copy(usedAt = now()) } }
            DiskHit(entry, bytes, path.toString().takeIf { cipher == null })
        }
    }

    /** Returns false when the picture was not stored. */
    suspend fun write(key: String, address: String, host: String?, account: String?, bytes: ByteArray, freshness: Freshness, info: ImageInfo?, pin: Boolean = false): Boolean {
        if (bytes.size > maxBytes / 8 && !pin) return false
        if (now() < synchronized(lock) { brokenUntil }) return false
        loading.await()
        return withContext(ioContext) {
            writing.withLock {
                val id = contentKey(key.encodeToByteArray())
                val old = synchronized(lock) { entries[id] }
                val stored = cipher?.encrypt(bytes) ?: bytes
                val entry = DiskEntry(
                    id, (old?.version ?: 0) + 1, withoutSecrets(address), host, account, stored.size.toLong(), crc32(stored),
                    now(), freshness, now(), pin || old?.isPinned == true, info,
                )
                val done = attempt {
                    files.createDirectories(originals)
                    val temporary = Path(originals, "tmp-${entry.fileName}")
                    files.sink(temporary).buffered().use { it.write(stored) }
                    files.atomicMove(temporary, Path(originals, entry.fileName))
                } != null
                if (!done) {
                    // The disk is full or read-only. Pictures go on without it, and it gets another chance later.
                    synchronized(lock) { brokenUntil = now() + 60_000 }
                    return@withLock false
                }
                synchronized(lock) { entries.remove(id); entries[id] = entry }
                append(entry)
                old?.let { attempt { files.delete(Path(originals, it.fileName), mustExist = false) } }
                evict()
                true
            }
        }
    }

    /** Changes facts, not bytes. [change] gets the current entry. */
    suspend fun update(key: String, change: (DiskEntry) -> DiskEntry): Boolean {
        find(key) ?: return false
        return withContext(ioContext) {
            writing.withLock {
                val id = contentKey(key.encodeToByteArray())
                val changed = synchronized(lock) { entries[id]?.let(change)?.also { entries[id] = it } } ?: return@withLock false
                append(changed)
                evict()
                true
            }
        }
    }

    suspend fun removeAll(which: (DiskEntry) -> Boolean): Int {
        loading.await()
        return withContext(ioContext) { remove(all().filter(which)) }
    }

    private suspend fun remove(gone: List<DiskEntry>): Int = writing.withLock { removeLocked(gone) }

    private fun removeLocked(gone: List<DiskEntry>): Int {
        for (entry in gone) {
            synchronized(lock) { if (entries[entry.id]?.version == entry.version) entries.remove(entry.id) }
            // The line goes first. If the app ends here, the file is found as an unknown one and shown once more at worst.
            appendLine("D\t${entry.id}\t${entry.version}")
            attempt { files.delete(Path(originals, entry.fileName), mustExist = false) }
        }
        return gone.size
    }

    /** One pass over a fixed list, so files that cannot be deleted do not cause an endless loop. */
    private fun evict() {
        val candidates = all().filterNot { it.isPinned }.sortedBy { it.usedAt }
        var total = candidates.sumOf { it.length }
        removeLocked(candidates.takeWhile { (total > maxBytes).also { over -> if (over) total -= it.length } })
    }

    private fun load() {
        attempt {
            val loaded = LinkedHashMap<String, DiskEntry>()
            val text = if (files.exists(index)) files.source(index).buffered().use { it.readString() } else ""
            for (line in text.split('\n')) {
                if (line.isEmpty()) continue
                lines++
                val body = line.substringAfter('\t', "")
                if (line.substringBefore('\t') != sum(body)) continue
                val fields = body.split('\t')
                when (fields[0]) {
                    "P" -> decode(fields)?.let { loaded.remove(it.id); loaded[it.id] = it }
                    "D" -> if (loaded[fields.getOrNull(1)]?.version?.toString() == fields.getOrNull(2)) loaded.remove(fields[1])
                }
            }
            val present = if (files.exists(originals)) files.list(originals).associateBy { it.name } else emptyMap()
            loaded.values.removeAll { it.fileName !in present }
            val known = loaded.values.mapTo(HashSet()) { it.fileName }
            for ((name, path) in present) {
                if (name in known) continue
                val id = name.substringBefore('-')
                val version = name.substringAfter('-').toLongOrNull()
                val length = files.metadataOrNull(path)?.size ?: 0
                val current = loaded[id]
                if (name.startsWith("tmp-") || version == null || id.length != 32 || length <= 0 || (current != null && current.version > version)) {
                    attempt { files.delete(path, mustExist = false) }
                } else {
                    // The line of this file is lost. The picture is still good, but it is checked once.
                    loaded[id] = DiskEntry(id, version, "", null, null, length, null, 0, Freshness(0), 0)
                }
            }
            synchronized(lock) { loaded.forEach { (id, entry) -> if (id !in entries) entries[id] = entry } }
            // A log without the last line break would swallow the next line.
            if (lines > 2 * loaded.size + 64 || (text.isNotEmpty() && !text.endsWith('\n'))) rewrite()
        }
        synchronized(lock) { isLoaded = true }
    }

    private fun append(entry: DiskEntry) {
        appendLine(encode(entry))
        if (lines > 2 * synchronized(lock) { entries.size } + 256) attempt { rewrite() }
    }

    private fun appendLine(body: String) {
        attempt { files.createDirectories(root); files.sink(index, append = true).buffered().use { it.writeString(sum(body) + "\t" + body + "\n") } }
        lines++
    }

    private fun rewrite() {
        val all = all()
        val temporary = Path(root, "index-new")
        files.sink(temporary).buffered().use { sink -> all.forEach { val body = encode(it); sink.writeString(sum(body) + "\t" + body + "\n") } }
        files.atomicMove(temporary, index)
        lines = all.size
    }

    private fun DiskEntry.fits(stored: ByteArray) = stored.size.toLong() == length && (checksum == null || checksum == crc32(stored))

    /** Runs a file operation. Every failure means that the disk has no answer. */
    private inline fun <T> attempt(block: () -> T): T? = try { block() } catch (_: Exception) { null }

    private fun sum(body: String) = crc32(body.encodeToByteArray()).toUInt().toString(16)

    /** Signatures and passwords live in the query and before the `@`. */
    private fun withoutSecrets(address: String) = withoutQuery(address).let {
        if ("://" in it) it.substringBefore("://") + "://" + it.substringAfter("://").let { rest -> rest.substringBefore('/').substringAfterLast('@') + rest.removePrefix(rest.substringBefore('/')) } else it
    }

    private fun encode(e: DiskEntry): String = with(e) {
        listOf(
            "P", id, version, escape(address), escape(host), escape(account), length, checksum, storedAt, usedAt,
            freshness.freshUntil, escape(freshness.etag), escape(freshness.lastModified), freshness.askFirst, isPinned,
            info?.let { "${escape(it.format.name)},${escape(it.format.mimeType)},${it.width},${it.height},${it.frameCount},${it.hasAlpha},${it.bitsPerChannel},${it.orientation}" },
            thumbHash?.joinToString("") { b -> (b.toInt() and 0xFF).toString(16).padStart(2, '0') },
        ).joinToString("\t") { it?.toString() ?: "" }
    }

    private fun decode(f: List<String>): DiskEntry? = runCatching {
        DiskEntry(
            id = f[1], version = f[2].toLong(), address = unescape(f[3]) ?: "", host = unescape(f[4]), account = unescape(f[5]),
            length = f[6].toLong(), checksum = f[7].toIntOrNull(), storedAt = f[8].toLong(), usedAt = f[9].toLong(),
            freshness = Freshness(f[10].toLong(), unescape(f[11]), unescape(f[12]), f[13].toBoolean()), isPinned = f[14].toBoolean(),
            info = f[15].ifEmpty { null }?.split(',')?.let {
                ImageInfo(ImageFormat(unescape(it[0])!!, unescape(it[1])!!), it[2].toInt(), it[3].toInt(), it[4].toInt(), it[5].toBoolean(), it[6].toInt(), it[7].toInt())
            },
            thumbHash = f[16].ifEmpty { null }?.chunked(2)?.map { it.toInt(16).toByte() }?.toByteArray(),
        )
    }.getOrNull()

    /** An empty field means `null`. */
    private fun escape(text: String?): String = text?.let { t ->
        "=" + buildString { for (c in t) if (c == '%' || c == '\t' || c == '\n' || c == '\r' || c == ',') append('%').append(c.code.toString(16).padStart(2, '0')) else append(c) }
    } ?: ""

    private fun unescape(text: String): String? =
        if (text.isEmpty()) null else Regex("%([0-9a-f]{2})").replace(text.drop(1)) { it.groupValues[1].toInt(16).toChar().toString() }
}

private val CRC = IntArray(256) { n -> (0 until 8).fold(n) { c, _ -> if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1 } }

internal fun crc32(bytes: ByteArray): Int {
    var c = -1
    for (b in bytes) c = CRC[(c xor b.toInt()) and 0xFF] xor (c ushr 8)
    return c.inv()
}
