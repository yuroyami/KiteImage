package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.AfterRefresh
import io.github.yuroyami.kiteimage.AnimatedImage
import io.github.yuroyami.kiteimage.CacheLevel
import io.github.yuroyami.kiteimage.DiskStore
import io.github.yuroyami.kiteimage.ImageError
import io.github.yuroyami.kiteimage.ImageEvent
import io.github.yuroyami.kiteimage.ImageFile
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.ImageLoaderBuilder
import io.github.yuroyami.kiteimage.ImageRequest
import io.github.yuroyami.kiteimage.ImageResult
import io.github.yuroyami.kiteimage.ImageSource
import io.github.yuroyami.kiteimage.ImageTarget
import io.github.yuroyami.kiteimage.LoadHandle
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.LoaderStats
import io.github.yuroyami.kiteimage.MemoryAnswer
import io.github.yuroyami.kiteimage.MemoryMiss
import io.github.yuroyami.kiteimage.MemoryStore
import io.github.yuroyami.kiteimage.Options
import io.github.yuroyami.kiteimage.PixelImage
import io.github.yuroyami.kiteimage.PixelSize
import io.github.yuroyami.kiteimage.PixelTarget
import io.github.yuroyami.kiteimage.Plan
import io.github.yuroyami.kiteimage.Priority
import io.github.yuroyami.kiteimage.RasterImage
import io.github.yuroyami.kiteimage.Scale
import io.github.yuroyami.kiteimage.SizeSpec
import io.github.yuroyami.kiteimage.ThumbHash
import io.github.yuroyami.kiteimage.Trace
import kotlin.coroutines.CoroutineContext
import kotlin.time.DurationUnit
import kotlin.time.TimeSource
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class RealImageLoader(
    private val builder: ImageLoaderBuilder,
    private val shared: Shared,
    /** Only the first loader has one. A copy must not close what it shares. */
    private val signals: AutoCloseable?,
) : ImageLoader {
    private val setup = Setup(builder, shared)
    private val observers = builder.observers.toList()

    override val stats: LoaderStats get() = shared.stats
    override val memory: MemoryStore = MemoryView(shared, ::resolve, ::targetOf)
    override val store: DiskStore? = shared.disk?.let { DiskView(it, shared, ::resolve) { r -> setup.fetcher.fetch(r, null, false, Waiter(Priority.Normal)).value } }

    /** A picture that is ready, and what it takes to find out whether a newer one exists. */
    private class Shown(val resolved: Resolved, val target: PixelTarget?, val rendition: Rendition?, val isStale: Boolean)
    private class Outcome(val result: ImageResult, val shown: Shown?)

    // ---- Requests

    private fun requestOf(model: Any?): ImageRequest {
        val request = model as? ImageRequest ?: ImageRequest(model, emptyMap())
        val full = if (builder.defaults.isEmpty()) request else ImageRequest(request.model, builder.defaults + request.options)
        return builder.rewriters.fold(full) { next, rewriter ->
            try { rewriter.rewrite(next) } catch (e: CancellationException) { throw e } catch (e: ImageError) { throw e } catch (e: Exception) { throw ImageError.Failed(e) }
        }
    }

    private fun resolve(model: Any?): Resolved = resolved(requestOf(model))

    private fun resolved(request: ImageRequest): Resolved =
        try { setup.resolver.resolve(request) } catch (e: CancellationException) { throw e } catch (e: ImageError) { throw e } catch (e: Exception) { throw ImageError.Failed(e) }

    /** The target without waiting. A request without a size gets the default. */
    private fun targetOf(request: ImageRequest, size: PixelSize? = null): PixelTarget? = when (val spec = request[Options.Size]) {
        is SizeSpec.Fixed -> spec.target
        is SizeSpec.Original -> null
        is SizeSpec.Later -> size?.let { PixelTarget(it.width, it.height, spec.scale) } ?: DefaultTarget
        null -> size?.let { PixelTarget(it.width, it.height, Scale.Fit) } ?: DefaultTarget
    }

    private suspend fun awaitTarget(request: ImageRequest): PixelTarget? {
        val spec = request[Options.Size] as? SizeSpec.Later ?: return targetOf(request)
        return try {
            spec.source.size().let { PixelTarget(it.width, it.height, spec.scale) }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            throw ImageError.Aborted(e)
        } catch (e: Exception) {
            throw ImageError.Failed(e)
        }
    }

    /** The request for another picture in the same place. Its own settings win. */
    private fun inPlaceOf(request: ImageRequest, model: Any?): ImageRequest {
        val own = model as? ImageRequest ?: ImageRequest(model, emptyMap())
        val inherited = request.options - setOf(Options.Preview, Options.Alternatives, Options.Key, Options.SameAs, Options.SourceSize, Options.Method, Options.Headers)
        return ImageRequest(own.model, inherited + own.options)
    }

    // ---- Memory

    private fun find(r: Resolved, target: PixelTarget?, touch: Boolean = true): Found? {
        if (!r.request[Options.Memory].reads) return null
        val request = r.request
        fun search(r: Resolved) = shared.memory.find(r.group, target, request[Options.ExactSize], request[Options.Transforms], r.widthFor(target), touch)
        val own = search(r)
        if (own?.verdict == Verdict.Ready) return own
        return r.twin?.takeIf { it.source != null }?.let(::search)?.takeIf { own == null || it.verdict < own.verdict } ?: own
    }

    private fun isStale(r: Resolved, rendition: Rendition): Boolean {
        if (r.variants.isEmpty()) return false
        val known = r.variants.firstNotNullOfOrNull { shared.disk?.peek(it.diskKey) }?.freshness ?: rendition.birth.freshness
        return known?.isFresh(shared.now()) == false
    }

    /** The answer without waiting. `null` when there is work to do. */
    private fun immediately(r: Resolved, target: PixelTarget?): Shown? {
        if (r.request[Options.Refresh]) return null
        if (r.ready != null) return Shown(r, target, Rendition(r.ready, PixelSize(r.ready.width, r.ready.height), true, Birth(null)), false)
        val found = find(r, target)?.takeIf { it.verdict == Verdict.Ready } ?: return null
        val missing = r.request[Options.Analyzers].any { it.key !in found.rendition.facts }
        return if (missing) null else Shown(r, target, found.rendition, isStale(r, found.rendition))
    }

    override fun peek(model: Any?, size: PixelSize?): MemoryAnswer {
        val r = try { resolve(model) } catch (_: ImageError) { return MemoryAnswer.None }
        r.ready?.let { return MemoryAnswer.Ready(it) }
        val found = find(r, targetOf(r.request, size)) ?: return hashPreview(r)?.let { MemoryAnswer.Preview(it) } ?: MemoryAnswer.None
        return if (found.verdict == Verdict.Ready) MemoryAnswer.Ready(found.rendition.image) else MemoryAnswer.Preview(found.rendition.image)
    }

    /** A blurred copy from the index of the disk cache. It needs no I/O. */
    private fun hashPreview(r: Resolved): LoadedImage? {
        if (!r.request[Options.Disk].reads || r.request[Options.Transforms].isNotEmpty()) return null
        val entry = r.variants.firstNotNullOfOrNull { variant -> shared.disk?.peek(variant.diskKey)?.takeIf { it.thumbHash != null } } ?: return null
        return PixelImage(entry.info ?: return null, ThumbHash.decode(entry.thumbHash!!) ?: return null)
    }

    // ---- Loading

    /** One load with all of its alternatives. It ends with the first picture or with the first error. */
    private suspend fun first(start: ImageRequest, waiter: Waiter, isAhead: Boolean, emit: (ImageEvent) -> Unit): Outcome = shared.counted {
        val request = try { requestOf(start) } catch (e: ImageError) { return@counted failed(start, e, null, emit) }
        val lock = SynchronizedObject()
        var isOver = false
        var preview: LoadedImage? = null
        fun step(event: ImageEvent) = synchronized(lock) {
            if (isOver) return@synchronized
            if (event is ImageEvent.Preview) preview = event.image
            emit(event)
        }
        var error: ImageError? = null
        val outcome = coroutineScope {
            val early = request[Options.Preview]?.let { model ->
                launch {
                    val small = one(inPlaceOf(request, model), waiter, isAhead) {}
                    // Pixels of the right picture are better than those of its small copy.
                    small.result.image?.let { if (preview == null || preview is PixelImage) step(ImageEvent.Preview(it)) }
                }
            }
            try {
                for (candidate in listOf(request) + request[Options.Alternatives].map { inPlaceOf(request, it) }) {
                    val outcome = one(candidate, waiter, isAhead, ::step)
                    if (outcome.result.image != null) return@coroutineScope outcome
                    if (error == null) error = outcome.result.error
                }
                null
            } finally {
                early?.cancel()
            }
        }
        synchronized(lock) { isOver = true }
        if (outcome == null) return@counted failed(request, error!!, preview, emit)
        val result = outcome.result
        emit(ImageEvent.Success(result.image!!, result.isStale, result.trace))
        outcome
    }

    private fun failed(request: ImageRequest, error: ImageError, preview: LoadedImage?, emit: (ImageEvent) -> Unit): Outcome {
        shared.stats.add { errors[error::class.simpleName ?: "ImageError"] = (errors[error::class.simpleName ?: "ImageError"] ?: 0) + 1 }
        val trace = Trace(request.toString(), Trace.Origin.None, null, emptyList(), null, 0.0, null)
        emit(ImageEvent.Failure(error, preview, trace))
        return Outcome(ImageResult(request, null, error, false, trace, emptyMap()), null)
    }

    /** One model, without its alternatives. */
    private suspend fun one(request: ImageRequest, waiter: Waiter, isAhead: Boolean, emit: (ImageEvent) -> Unit): Outcome {
        val start = TimeSource.Monotonic.markNow()
        fun result(image: LoadedImage?, error: ImageError?, isStale: Boolean, origin: Trace.Origin, miss: MemoryMiss?, steps: List<Trace.Step>, rendition: Rendition?, target: PixelTarget?): ImageResult {
            val label = (request.model as? CharSequence)?.toString()?.let { if (it.startsWith("data:")) "data:" else it.substringBefore('?') } ?: request.model.toString()
            val trace = Trace(label, origin, miss, steps, rendition?.birth?.decoder, start.elapsedNow().toDouble(DurationUnit.MILLISECONDS), target?.toString())
            return ImageResult(request, image, error, isStale, trace, rendition?.facts.orEmpty())
        }
        try {
            val r = resolved(request)
            val target = awaitTarget(request)
            immediately(r, target)?.let { shown ->
                shared.stats.add { memoryHits++ }
                return Outcome(result(shown.rendition!!.image, null, shown.isStale, Trace.Origin.Memory, null, emptyList(), shown.rendition, target), shown)
            }
            val found = find(r, target)
            val miss = when {
                !request[Options.Memory].reads -> MemoryMiss.ForbiddenByRequest
                found != null -> MemoryMiss.WrongSize(found.rendition.basis, target ?: PixelTarget(null, null))
                else -> MemoryMiss.NotThere
            }
            (found?.rendition?.image ?: hashPreview(r))?.let { emit(ImageEvent.Preview(it)) }
            if (!request[Options.Refresh]) shared.failureOf(r.picture)?.let { throw it }
            val key = listOf(
                r.group, target, request[Options.ExactSize], request[Options.AllowPartial], request[Options.Refresh], request[Options.Network],
                request[Options.Memory], request[Options.Disk],
            ).joinToString("\u0004")
            val landing = shared.renders.join(key, waiter, { emit(it) }) { flight -> render(r, target, isAhead, flight) }
            val rendered = landing.value
            analyze(r, rendered.rendition)
            val original = rendered.original
            val steps = if (landing.sharedWith > 0) rendered.steps + Trace.Step("shared", 0.0, "with ${landing.sharedWith} others") else rendered.steps
            val isStale = original?.isStale == true
            return Outcome(
                result(rendered.rendition.image, null, isStale, original?.origin ?: Trace.Origin.Memory, miss, steps, rendered.rendition, target),
                Shown(r, target, rendered.rendition, isStale),
            )
        } catch (e: ImageError) {
            return Outcome(result(null, e, false, Trace.Origin.None, null, emptyList(), null, null), null)
        }
    }

    private suspend fun render(r: Resolved, target: PixelTarget?, isAhead: Boolean, flight: Flight<Rendered>): Rendered {
        val request = r.request
        // Another load can have made these pixels while this one was on its way.
        if (!request[Options.Refresh]) find(r, target)?.takeIf { it.verdict == Verdict.Ready }?.let { return Rendered(it.rendition, null, emptyList()) }
        val time = TimeSource.Monotonic
        val steps = mutableListOf<Trace.Step>()
        suspend fun fetched(askServer: Boolean): Original {
            val mark = time.markNow()
            val landing = setup.fetcher.fetch(r, target, askServer, flight) { flight.progress.value = it }
            steps += Trace.Step("fetch", mark.elapsedNow().toDouble(DurationUnit.MILLISECONDS), "${landing.value.bytes.size} bytes")
            return landing.value
        }
        suspend fun decoded(original: Original): Decoded {
            val mark = time.markNow()
            return setup.decoder.decode(r, original, target, flight).also {
                steps += Trace.Step("decode", mark.elapsedNow().toDouble(DurationUnit.MILLISECONDS), "${it.basis} of ${it.image.info.size}")
            }
        }
        try {
            var original = fetched(request[Options.Refresh])
            var picture = try {
                decoded(original)
            } catch (e: ImageError.Corrupt) {
                // A file on the disk can be damaged. The server gets one chance to replace it.
                if (original.origin != Trace.Origin.Disk || !request[Options.Network]) throw e
                original.diskKey?.let { key -> shared.disk?.peek(key)?.let { bad -> shared.disk.removeAll { it.id == bad.id && it.version == bad.version } } }
                original = fetched(true)
                decoded(original)
            }
            val birth = Birth(picture.engine, original.variant, original.stamp, original.checksum, original.freshness)
            val rendition = Rendition(picture.image, picture.basis, picture.isWhole, birth)
            // The new bytes replace every old size, or a refreshed list would mix old and new pictures.
            if (request[Options.Refresh] && original.origin == Trace.Origin.Network) shared.memory.remove { it.startsWith(r.picture + "\u0002") }
            if (request[Options.Memory].writes && picture.isComplete) shared.memory.put(r.group, rendition, isAhead)
            shared.forget { it == r.picture && request[Options.Refresh] }
            rememberHash(r, original, picture)
            return Rendered(rendition, original, steps)
        } catch (e: ImageError) {
            if (r.variants.isNotEmpty()) shared.remember(r.picture, e)
            throw e
        }
    }

    /** Keeps a tiny copy in the index, as the preview of the next start. */
    private fun rememberHash(r: Resolved, original: Original, picture: Decoded) {
        val key = original.diskKey ?: return
        val disk = shared.disk ?: return
        if (r.request[Options.Transforms].isNotEmpty() || disk.peek(key)?.thumbHash != null) return
        val image = picture.image as? RasterImage ?: (picture.image as? AnimatedImage)?.frame(0) ?: return
        shared.scope.launch {
            val hash = try { ThumbHash.encode(image.toPixels()) } catch (e: CancellationException) { throw e } catch (_: Exception) { return@launch }
            disk.update(key) { it.copy(thumbHash = hash, info = it.info ?: picture.image.info) }
        }
    }

    private suspend fun analyze(r: Resolved, rendition: Rendition) {
        val missing = r.request[Options.Analyzers].filter { it.key !in rendition.facts }
        if (missing.isEmpty()) return
        val image = rendition.image as? RasterImage ?: (rendition.image as? AnimatedImage)?.frame(0) ?: return
        try {
            withContext(builder.dispatchers.cpu) {
                val pixels = image.toPixels()
                missing.forEach { rendition.facts = mapOf(it.key to it.analyze(pixels)) }
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            throw ImageError.Aborted(e)
        } catch (e: ImageError) {
            throw e
        } catch (e: Exception) {
            throw ImageError.Failed(e)
        }
    }

    // ---- Checks for newer pictures

    private fun needsCheck(shown: Shown?): Boolean {
        val r = shown?.resolved ?: return false
        if (r.source is ImageSource.File) return shown.rendition?.birth?.stamp != null
        return shown.isStale && r.request[Options.Network]
    }

    /** Whether there is a newer picture. It is stored then, and the old pixels are gone from memory. */
    private suspend fun hasChanged(shown: Shown): Boolean {
        val r = shown.resolved
        val birth = shown.rendition?.birth ?: return false
        val source = r.source
        if (source is ImageSource.File) {
            val changed = withContext(setup.io) { fileStamp(source.path) } != birth.stamp
            if (changed) shared.memory.remove { it.startsWith(r.picture + "\u0002") }
            return changed
        }
        if (!shared.mayCheck(r.picture)) return false
        val original = try {
            setup.fetcher.fetch(r, shown.target, true, Waiter(Priority.Idle)).value
        } catch (e: ImageError) {
            if (e is ImageError.Http && (e.status == 404 || e.status == 410)) shared.memory.remove { it.startsWith(r.picture + "\u0002") }
            return false
        }
        if (original.checksum == birth.checksum) { birth.freshness = original.freshness; return false }
        shared.memory.remove { it.startsWith(r.picture + "\u0002") }
        return true
    }

    /** After a success: a file that has changed, or a request that wants the newer picture on the screen. */
    private suspend fun follow(request: ImageRequest, outcome: Outcome, waiter: Waiter, emit: (ImageEvent) -> Unit) {
        val shown = outcome.shown ?: return
        if (!needsCheck(shown)) return
        if (shown.resolved.source !is ImageSource.File && shown.resolved.request[Options.AfterRefreshing] == AfterRefresh.ShowNextTime) {
            shared.scope.launch { hasChanged(shown) }
        } else if (hasChanged(shown)) {
            first(ImageRequest(request.model, request.options - Options.Refresh), waiter, false) { if (it !is ImageEvent.Preview) emit(it) }
        }
    }

    private suspend fun run(request: ImageRequest, waiter: Waiter, emit: (ImageEvent) -> Unit) = follow(request, first(request, waiter, false, emit), waiter, emit)

    private fun observed(request: ImageRequest, emit: (ImageEvent) -> Unit): (ImageEvent) -> Unit =
        if (observers.isEmpty()) emit else { event -> observers.forEach { it.quietly { onEvent(request, event) } }; emit(event) }

    private fun plain(model: Any?) = model as? ImageRequest ?: ImageRequest(model, emptyMap())
    private fun waiterFor(request: ImageRequest) = Waiter(request[Options.Urgency])

    // ---- The public face

    override fun load(model: Any?): Flow<ImageEvent> = channelFlow {
        val request = plain(model)
        run(request, waiterFor(request), observed(request) { trySend(it) })
    }.buffer(Channel.UNLIMITED)

    override suspend fun execute(model: Any?): ImageResult {
        val request = plain(model)
        val outcome = first(request, waiterFor(request), false, observed(request) {})
        if (needsCheck(outcome.shown)) shared.scope.launch { hasChanged(outcome.shown!!) }
        return outcome.result
    }

    override suspend fun image(model: Any?): LoadedImage = execute(model).let { it.image ?: throw it.error!! }

    private class Handle(override val job: Job, private val waiter: Waiter) : LoadHandle {
        override var priority: Priority
            get() = waiter.priority
            set(value) { waiter.priority = value }
    }

    override fun enqueue(model: Any?, context: CoroutineContext, target: ImageTarget): LoadHandle {
        val request = plain(model)
        val waiter = waiterFor(request)
        val emit = observed(request, target::onEvent)
        // No coroutine for a picture in memory, or a list would lose a frame for each of them.
        val quick = try {
            resolve(request).takeIf { it.request[Options.Size] !is SizeSpec.Later }?.let { immediately(it, targetOf(it.request)) }
        } catch (_: ImageError) { null }
        if (quick != null) {
            shared.stats.add { memoryHits++ }
            val trace = Trace(request.model.toString().substringBefore('?'), Trace.Origin.Memory, null, emptyList(), quick.rendition!!.birth.decoder, 0.0, quick.target?.toString())
            emit(ImageEvent.Success(quick.rendition.image, quick.isStale, trace))
            if (!needsCheck(quick)) return Handle(Job().apply { complete() }, waiter)
            val outcome = Outcome(ImageResult(request, quick.rendition.image, null, quick.isStale, trace, quick.rendition.facts), quick)
            return Handle(shared.scope.launch(context) { follow(request, outcome, waiter, emit) }, waiter)
        }
        return Handle(shared.scope.launch(context) { load(request, waiter).collect { emit(it) } }, waiter)
    }

    /** Events cross over to the context of the collector. */
    private fun load(request: ImageRequest, waiter: Waiter): Flow<ImageEvent> = channelFlow<ImageEvent> { run(request, waiter) { trySend(it) } }.buffer(Channel.UNLIMITED)

    override fun prefetch(model: Any?, to: CacheLevel): LoadHandle {
        val request = plain(model)
        val waiter = Waiter(if (Options.Urgency in request.options) request[Options.Urgency] else Priority.Soon)
        return Handle(shared.scope.launch {
            if (to == CacheLevel.Memory) first(request, waiter, true, observed(request) {})
            else try {
                val r = resolve(request)
                // Local pictures are on the disk already.
                if (r.variants.isNotEmpty()) setup.fetcher.fetch(r, awaitTarget(r.request), false, waiter)
            } catch (_: ImageError) { }
        }, waiter)
    }

    override suspend fun download(model: Any?): ImageFile {
        val r = resolve(model)
        if (r.source == null) throw ImageError.NoSource("LoadedImage", "A finished picture has no file.")
        val original = setup.fetcher.fetch(r, if (r.request[Options.Size] == null) null else awaitTarget(r.request), r.request[Options.Refresh], waiterFor(r.request)).value
        val path = original.path ?: original.diskKey?.let { shared.disk?.read(it)?.path }
        return ImageFile(path, original.format, original.bytes)
    }

    override suspend fun explain(model: Any?, size: PixelSize?): Plan {
        val r = try { resolve(model) } catch (e: ImageError) { return Plan("nothing", listOf("error: ${e.message}")) }
        val target = targetOf(r.request, size)
        if (r.ready != null) return Plan("the picture itself", emptyList())
        val found = find(r, target, touch = false)
        val now = when (found?.verdict) {
            Verdict.Ready -> "${found.rendition.basis} from memory"
            Verdict.Preview -> "${found.rendition.basis} from memory as a preview"
            else -> if (hashPreview(r) != null) "a blurred preview" else "nothing"
        }
        if (found?.verdict == Verdict.Ready) return Plan(now, if (isStale(r, found.rendition)) listOf("check with the server in the background") else emptyList())
        val entry = if (r.request[Options.Disk].reads) r.variants.firstNotNullOfOrNull { shared.disk?.find(it.diskKey) } else null
        val path = buildList {
            add(when {
                r.variants.isEmpty() -> "read ${r.source}"
                entry != null -> "read ${entry.length} bytes from disk"
                !r.request[Options.Network] -> "error: the network is not allowed"
                else -> "download from ${r.source?.host}"
            })
            entry?.info?.let { info ->
                add("decode ${neededSize(info.size, target)} of ${info.size} with ${setup.decoder.namesFor(r, info).firstOrNull() ?: "no decoder"}")
            } ?: add("decode")
            r.request[Options.Transforms].forEach { add(it.key) }
        }
        return Plan(now, path)
    }

    override suspend fun clear(account: String) {
        val prefix = Resolver.accountPrefix(account) + "\u0001"
        shared.forget { it.startsWith(prefix) }
        shared.memory.remove { it.startsWith(prefix) }
        shared.disk?.removeAll { it.account == account }
        shared.memory.remove { it.startsWith(prefix) }
    }

    override fun copy(block: ImageLoaderBuilder.() -> Unit): ImageLoader = RealImageLoader(builder.duplicate().apply(block), shared, null)

    override suspend fun awaitIdle() = shared.awaitIdle()

    override fun close() {
        if (signals == null) return
        shared.isClosed = true
        signals.close()
        shared.scope.cancel()
    }
}

private fun ImageLoaderBuilder.duplicate(): ImageLoaderBuilder = ImageLoaderBuilder().also { new ->
    new.sources += sources
    new.defaults += defaults
    new.network.transport = network.transport
    new.network.userAgent = network.userAgent
    new.network.maxDownloadBytes = network.maxDownloadBytes
    new.network.retries = network.retries
    new.network.publicHostsOnly = network.publicHostsOnly
    new.decoders.added += decoders.added
    new.decoders.preferred += decoders.preferred
    new.decoders.only = decoders.only
    new.decoders.maxPixels = decoders.maxPixels
    new.memory.maxAnimationBytes = memory.maxAnimationBytes
    new.dispatchers.io = dispatchers.io
    new.dispatchers.cpu = dispatchers.cpu
    new.rule = rule
    new.hostRules += hostRules
    new.responsive += responsive
    new.ignored += ignored
    new.memorySafe = memorySafe
    new.rewriters += rewriters
    new.interceptors += interceptors
    new.observers += observers
    new.discover = discover
    new.finish = finish
}
