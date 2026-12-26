package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.CacheRule
import io.github.yuroyami.kiteimage.FetchedBytes
import io.github.yuroyami.kiteimage.HttpHeaders
import io.github.yuroyami.kiteimage.HttpRequest
import io.github.yuroyami.kiteimage.ImageError
import io.github.yuroyami.kiteimage.ImageEvent
import io.github.yuroyami.kiteimage.ImageFormat
import io.github.yuroyami.kiteimage.ImageSource
import io.github.yuroyami.kiteimage.Options
import io.github.yuroyami.kiteimage.PixelTarget
import io.github.yuroyami.kiteimage.Trace
import io.github.yuroyami.kiteimage.hostOf
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray

/** The bytes of a picture, and where they came from. */
internal class Original(
    val bytes: ByteArray,
    val path: String?,
    val format: ImageFormat,
    val origin: Trace.Origin,
    val freshness: Freshness?,
    val isStale: Boolean,
    val stamp: String? = null,
    val variant: Int = Int.MAX_VALUE,
    /** The place in the disk cache, when the picture is there. */
    val diskKey: String? = null,
) {
    val checksum: Int by lazy { crc32(bytes) }
}

/** Gets the bytes: from the disk, from the server, or from a source of the app. */
internal class Fetcher(
    private val shared: Shared,
    private val downloader: Downloader?,
    private val userAgent: String?,
    private val io: CoroutineContext,
    private val ruleFor: (host: String?) -> CacheRule,
) {
    private val disk get() = shared.disk

    /** @param askServer asks the server even if the stored picture is fresh. */
    suspend fun fetch(r: Resolved, target: PixelTarget?, askServer: Boolean, urgency: Urgency, onProgress: ((ImageEvent.Progress) -> Unit)? = null): Landing<Original> {
        if (r.variants.isEmpty()) return shared.fetches.join("local\u0003${r.picture}", urgency) { local(r.source!!) }
        val variant = variantFor(r, target, askServer)
        val request = r.request
        val key = "${variant.diskKey}\u0003$askServer ${request[Options.Network]} ${request[Options.Disk]}"
        return shared.fetches.join(key, urgency, onProgress) { flight -> remote(r, variant, askServer, flight) }
    }

    /** A larger version on the disk is better than a download. */
    private suspend fun variantFor(r: Resolved, target: PixelTarget?, askServer: Boolean): Variant {
        val best = r.variantFor(target)
        if (r.variants.size == 1 || askServer || !r.request[Options.Disk].reads) return best
        return r.variants.firstOrNull { it.width >= best.width && disk?.find(it.diskKey) != null } ?: best
    }

    private suspend fun local(source: ImageSource): Original = withContext(io) {
        var stamp: String? = null
        var path: String? = null
        val bytes = when (source) {
            is ImageSource.File -> {
                stamp = fileStamp(source.path)
                path = source.path
                SystemFileSystem.source(Path(source.path)).buffered().use { it.readByteArray() }
            }
            is ImageSource.Bytes -> source.read()
            is ImageSource.Custom -> source.open().let { path = it.path; it.readAll() }
            else -> error("${source::class.simpleName} is no local source")
        }
        Original(bytes, path, formatOf(bytes, null), Trace.Origin.Local, null, false, stamp)
    }

    private suspend fun remote(r: Resolved, variant: Variant, askServer: Boolean, flight: Flight<Original>): Original {
        val request = r.request
        val stored = if (request[Options.Disk].reads) disk?.read(variant.diskKey) else null
        val now = shared.now()
        val mustAsk = askServer || stored?.entry?.freshness?.let { it.askFirst && !it.isFresh(now) } == true
        fun fromDisk(entry: DiskEntry, origin: Trace.Origin, isStale: Boolean) = Original(
            stored!!.bytes, stored.path, formatOf(stored.bytes, null), origin, entry.freshness, isStale, variant = widthOf(entry.info?.width, variant), diskKey = variant.diskKey,
        )
        if (stored != null && (!mustAsk || !request[Options.Network])) {
            shared.stats.add { diskHits++ }
            return fromDisk(stored.entry, Trace.Origin.Disk, !stored.entry.freshness.isFresh(now))
        }
        if (!request[Options.Network]) throw ImageError.NetworkDisabled()
        val client = downloader ?: throw ImageError.NoTransport()
        flight.whenAbandoned = Abandon.StopSoon
        val lines = buildList {
            userAgent?.let { add("User-Agent" to it) }
            add("Accept" to "image/*,*/*;q=0.8")
            request[Options.Headers].forEach { line -> removeAll { it.first.equals(line.name, ignoreCase = true) }; add(line.name to line.value) }
            stored?.entry?.freshness?.validators?.let(::addAll)
        }
        val method = request[Options.Method]
        val http = HttpRequest(variant.url, method?.method ?: "GET", HttpHeaders.of(lines), flight.now(), method?.body)
        val answer = try {
            shared.network.pass(1, hostOf(variant.url), flight) {
                client.download(http, request[Options.Headers].filter { it.sensitive }.mapTo(HashSet()) { it.name.lowercase() }) { received, total ->
                    flight.progress.value = ImageEvent.Progress(received, total)
                    val left = total?.minus(received)
                    if (left != null && request[Options.Disk].writes && disk != null && (left < received || left < 65_536)) flight.whenAbandoned = Abandon.Finish
                }
            }
        } catch (e: ImageError) {
            // An old picture is better than none while the server is away.
            if (stored != null && (e is ImageError.Connection || e is ImageError.Timeout || e is ImageError.Incomplete)) return fromDisk(stored.entry, Trace.Origin.Disk, true)
            throw e
        }
        val rule = request[Options.Rule] ?: ruleFor(hostOf(variant.url))
        if (answer.status == 304 && stored != null) {
            // Lines that the short answer leaves out keep their old value.
            val fresh = freshnessOf(answer.headers, rule, shared.now()).let { it.copy(etag = it.etag ?: stored.entry.freshness.etag, lastModified = it.lastModified ?: stored.entry.freshness.lastModified) }
            disk?.update(variant.diskKey) { it.copy(freshness = fresh) }
            return fromDisk(stored.entry.copy(freshness = fresh), Trace.Origin.Revalidated, false)
        }
        if (answer.status !in 200..299) {
            if (stored != null && answer.status >= 500) return fromDisk(stored.entry, Trace.Origin.Disk, true)
            if (answer.status == 404 || answer.status == 410) disk?.removeAll { it.id == stored?.entry?.id }
            throw ImageError.Http(answer.status, answer.headers, answer.body.copyOf(minOf(1024, answer.body.size)))
        }
        shared.stats.add { downloads++; downloadedBytes += answer.body.size }
        return keep(r, variant, answer, freshnessOf(answer.headers, rule, shared.now()))
    }

    private suspend fun keep(r: Resolved, variant: Variant, answer: FetchedBytes, freshness: Freshness): Original {
        val format = formatOf(answer.body, answer.headers["Content-Type"])
        val header = readHeader(answer.body, format)
        val isStored = !freshness.neverStore && r.request[Options.Disk].writes && header?.isComplete != false &&
            disk?.write(variant.diskKey, variant.url, hostOf(variant.url), r.request[Options.Account], answer.body, freshness, header?.info) == true
        return Original(
            answer.body, null, format, Trace.Origin.Network, freshness, false,
            variant = widthOf(header?.info?.width, variant), diskKey = variant.diskKey.takeIf { isStored },
        )
    }

    /** A server that sends less than it was asked for has nothing larger. */
    private fun widthOf(width: Int?, variant: Variant) = if (width != null && width < variant.width) Int.MAX_VALUE else variant.width

    private fun formatOf(bytes: ByteArray, contentType: String?): ImageFormat =
        sniffFormat(bytes) ?: throw ImageError.NotAnImage(contentType, bytes.copyOf(minOf(256, bytes.size)))
}
