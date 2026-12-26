package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kitecanvas.pixels.AlphaKind
import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kiteimage.AnimatedImage
import io.github.yuroyami.kiteimage.DecodeAttempt
import io.github.yuroyami.kiteimage.DecodeSpec
import io.github.yuroyami.kiteimage.FrameAnimation
import io.github.yuroyami.kiteimage.ImageEngine
import io.github.yuroyami.kiteimage.ImageError
import io.github.yuroyami.kiteimage.ImageFormat
import io.github.yuroyami.kiteimage.ImageInfo
import io.github.yuroyami.kiteimage.ImageSource
import io.github.yuroyami.kiteimage.ImageTransform
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.MemoryBytes
import io.github.yuroyami.kiteimage.NotNeededException
import io.github.yuroyami.kiteimage.Options
import io.github.yuroyami.kiteimage.PixelImage
import io.github.yuroyami.kiteimage.PixelScope
import io.github.yuroyami.kiteimage.PixelSize
import io.github.yuroyami.kiteimage.PixelTarget
import io.github.yuroyami.kiteimage.RasterImage
import io.github.yuroyami.kiteimage.Support
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class DecoderRules(
    /** The best first. Those of the app come before those of the platform and of modules. */
    val engines: List<ImageEngine>,
    val preferred: List<Pair<ImageEngine, Set<ImageFormat>>>,
    val only: ImageEngine?,
    val maxPixels: Long,
    val maxAnimationBytes: Long,
    val memorySafe: (ImageSource) -> Boolean,
    val finish: suspend (RasterImage) -> RasterImage,
)

internal class Decoded(val image: LoadedImage, val basis: PixelSize, val isWhole: Boolean, val engine: String, val isComplete: Boolean)

/** Turns bytes into pixels of the needed size. */
internal class Decoder(private val shared: Shared, private val rules: DecoderRules, private val cpu: CoroutineContext) {
    suspend fun decode(r: Resolved, original: Original, target: PixelTarget?, flight: Flight<*>): Decoded {
        val request = r.request
        val bytes = original.bytes
        val header = readHeader(bytes, original.format)
        val candidates = candidates(r)
        val info = header?.info ?: withContext(cpu) { probe(candidates, bytes, original.format) }
        if (header?.isComplete == false && !request[Options.AllowPartial]) throw ImageError.Corrupt(emptyList())
        val pixels = info.width.toLong() * info.height
        if (pixels > rules.maxPixels) throw ImageError.TooLarge("The number of pixels", rules.maxPixels, pixels)
        val needed = neededSize(info.size, target)
        val animate = request[Options.Animated] && info.isAnimated
        val engines = inOrder(candidates, info, animate)
        if (engines.isEmpty()) throw ImageError.UnsupportedFormat(info.format, moduleFor(info.format))
        val spec = DecodeSpec(needed, animate, request[Options.AllowPartial], rules.maxAnimationBytes, request.options) { flight.isNeeded }
        val attempts = mutableListOf<DecodeAttempt>()
        val cost = 4L * needed.width * needed.height * (if (animate) info.frameCount.coerceAtMost(64) else 1)
        return shared.decoding.pass(cost.coerceAtMost(rules.maxAnimationBytes), null, flight) {
            withContext(cpu) {
                for (engine in engines) {
                    currentCoroutineContext().ensureActive()
                    if (!flight.isNeeded) throw NotNeededException()
                    val image = try {
                        engine.decode(MemoryBytes(bytes, original.path), info, spec)
                    } catch (e: CancellationException) {
                        currentCoroutineContext().ensureActive()
                        attempts += DecodeAttempt(engine.name, e); continue
                    } catch (e: NotNeededException) {
                        throw e
                    } catch (e: Throwable) {
                        if (!flight.isNeeded) throw NotNeededException()
                        attempts += DecodeAttempt(engine.name, e); continue
                    }
                    shared.stats.add { decodes++ }
                    val exact = if (image is RasterImage && (image.width != needed.width || image.height != needed.height)) {
                        PixelImage(image.info, resample(image.toPixels(), needed.width, needed.height))
                    } else image
                    val basis = PixelSize(exact.width, exact.height)
                    // An animation can be smaller than asked, to fit into memory. Another decode would not change that.
                    val isWhole = basis == info.size || exact is AnimatedImage
                    return@withContext Decoded(finished(transformed(exact, request[Options.Transforms], flight)), basis, isWhole, engine.name, header?.isComplete != false)
                }
                throw ImageError.Corrupt(attempts)
            }
        }
    }

    /** The names of the decoders that would be asked for this picture. */
    fun namesFor(r: Resolved, info: ImageInfo): List<String> = inOrder(candidates(r), info, r.request[Options.Animated] && info.isAnimated).map { it.name }

    private fun candidates(r: Resolved): List<ImageEngine> {
        val all = (r.request[Options.Engine] ?: rules.only)?.let(::listOf) ?: rules.engines
        return if (r.source?.let(rules.memorySafe) == true) all.filter { it.isMemorySafe } else all
    }

    private fun inOrder(engines: List<ImageEngine>, info: ImageInfo, animate: Boolean): List<ImageEngine> = engines
        .map { it to it.support(info) }.filter { it.second != Support.No }
        .sortedBy { (engine, support) ->
            when {
                rules.preferred.any { it.first === engine && (it.second.isEmpty() || info.format in it.second) } -> 0
                support == Support.IfNobodyElse -> 3
                animate && support == Support.Still -> 2
                else -> 1
            }
        }.map { it.first }

    private suspend fun probe(engines: List<ImageEngine>, bytes: ByteArray, format: ImageFormat): ImageInfo {
        val attempts = mutableListOf<DecodeAttempt>()
        for (engine in engines) try {
            engine.probe(bytes, format)?.let { return it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            attempts += DecodeAttempt(engine.name, e)
        }
        // The loader reads the headers of these formats itself, so the file is damaged.
        if (attempts.isNotEmpty() || format in OWN) throw ImageError.Corrupt(attempts)
        throw ImageError.UnsupportedFormat(format, moduleFor(format))
    }

    private suspend fun transformed(image: LoadedImage, transforms: List<ImageTransform>, flight: Flight<*>): LoadedImage = when {
        transforms.isEmpty() -> image
        image is RasterImage -> transforms.fold(image, { picture, transform -> run(picture, transform, flight) })
        image is AnimatedImage -> FrameAnimation(
            image.info,
            List(image.frameCount) { i -> transforms.fold(image.frame(i)) { picture, transform -> run(picture, transform, flight) } },
            List(image.frameCount, image::delayOf), image.repeat,
        )
        else -> image
    }

    private suspend fun finished(image: LoadedImage): LoadedImage = when (image) {
        is RasterImage -> rules.finish(image)
        is FrameAnimation -> FrameAnimation(image.info, List(image.frameCount) { rules.finish(image.frame(it)) }, List(image.frameCount, image::delayOf), image.repeat)
        else -> image
    }

    private suspend fun run(image: RasterImage, transform: ImageTransform, flight: Flight<*>): RasterImage {
        val pixels = image.toPixels()
        val scope = PixelScope(pixels.width, pixels.height, pixels.toStraightInts()) { flight.isNeeded }
        with(transform) { scope.transform() }
        return PixelImage(image.info, PixelBuffer.ofInts(scope.pixels, pixels.width, pixels.height, AlphaKind.Straight))
    }

    private companion object {
        val OWN = setOf(ImageFormat.Jpeg, ImageFormat.Png, ImageFormat.Gif, ImageFormat.WebP, ImageFormat.Bmp)
        fun moduleFor(format: ImageFormat) = if (format == ImageFormat.Heic) "kiteimage-heic" else "kiteimage-codecs"
    }
}
