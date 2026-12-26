package io.github.yuroyami.kiteimage.test

import io.github.yuroyami.kitecanvas.pixels.AlphaKind
import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kiteimage.CacheLevel
import io.github.yuroyami.kiteimage.ImageError
import io.github.yuroyami.kiteimage.ImageEvent
import io.github.yuroyami.kiteimage.ImageFile
import io.github.yuroyami.kiteimage.ImageFormat
import io.github.yuroyami.kiteimage.ImageInfo
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.ImageRequest
import io.github.yuroyami.kiteimage.ImageResult
import io.github.yuroyami.kiteimage.ImageTarget
import io.github.yuroyami.kiteimage.KiteImageDsl
import io.github.yuroyami.kiteimage.LoadHandle
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.MemoryAnswer
import io.github.yuroyami.kiteimage.PixelImage
import io.github.yuroyami.kiteimage.PixelSize
import io.github.yuroyami.kiteimage.Priority
import io.github.yuroyami.kiteimage.ImageLoaderBuilder
import io.github.yuroyami.kiteimage.fakes.Fakes
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * A loader for tests. It answers at once, without network, disk and threads, so that a screenshot is the same each time.
 *
 * ```
 * val loader = FakeImageLoader {
 *     on("https://example.com/cat.jpg") returns solid(0xFF3366FF, 400, 300)
 *     on("https://example.com/slow.jpg").staysLoading()
 *     otherwise fails ImageError.NetworkDisabled()
 * }
 * ```
 */
public class FakeImageLoader private constructor(private val rules: FakeRules, private val real: ImageLoader) : ImageLoader by real {
    public constructor(block: FakeRules.() -> Unit = {}) : this(FakeRules().apply(block), ImageLoader { discover = false; store { off() }; network { publicHostsOnly = true } })

    private val asked = mutableListOf<Any?>()

    /** The models that were asked for, in order. */
    public val requests: List<Any?> get() = asked.toList()

    private fun answer(model: Any?): Any? {
        val plain = if (model is ImageRequest) model.model else model
        asked += plain
        return rules.answerFor(plain)
    }

    /** A picture that this loader has counts as one in memory, so the first frame shows it. */
    override fun peek(model: Any?, size: PixelSize?): MemoryAnswer =
        (rules.answerFor(if (model is ImageRequest) model.model else model) as? LoadedImage)?.let { MemoryAnswer.Ready(it) } ?: MemoryAnswer.None

    override suspend fun execute(model: Any?): ImageResult = when (val answer = answer(model)) {
        is LoadedImage -> Fakes.success(model, answer)
        is ImageError -> Fakes.failure(model, answer)
        else -> awaitCancellation()
    }

    override suspend fun image(model: Any?): LoadedImage = execute(model).let { it.image ?: throw it.error!! }

    override fun load(model: Any?): Flow<ImageEvent> = flow {
        val result = execute(model)
        emit(Fakes.event(result))
    }

    override fun enqueue(model: Any?, context: CoroutineContext, target: ImageTarget): LoadHandle {
        val job = Job(context[Job])
        when (val answer = answer(model)) {
            is LoadedImage -> { target.onEvent(Fakes.event(Fakes.success(model, answer))); job.complete() }
            is ImageError -> { target.onEvent(Fakes.event(Fakes.failure(model, answer))); job.complete() }
        }
        return Handle(job)
    }

    override fun prefetch(model: Any?, to: CacheLevel): LoadHandle { answer(model); return Handle(Job().apply { complete() }) }

    override suspend fun download(model: Any?): ImageFile = throw UnsupportedOperationException("A fake picture has no file.")
    override fun copy(block: ImageLoaderBuilder.() -> Unit): ImageLoader = this
    override suspend fun awaitIdle() {}

    private class Handle(override val job: Job) : LoadHandle { override var priority = Priority.Normal }
}

/** The answers of a [FakeImageLoader]. The first rule that fits wins. */
@KiteImageDsl
public class FakeRules internal constructor() {
    private val rules = mutableListOf<Pair<(Any?) -> Boolean, Answer>>()

    /** For everything without a rule. At first, it is a gray picture. */
    public val otherwise: Answer = Answer(solid(0xFFBBBBBB, 100, 100))

    public fun on(model: Any?): Answer = on { it == model }
    public fun on(which: (model: Any?) -> Boolean): Answer = Answer(null).also { rules += which to it }

    /** A picture of one colour, given as `0xAARRGGBB`. */
    public fun solid(argb: Long, width: Int, height: Int): LoadedImage = PixelImage(
        ImageInfo(ImageFormat.Png, width, height, hasAlpha = argb ushr 24 != 0xFFL),
        PixelBuffer.ofInts(IntArray(width * height) { argb.toInt() }, width, height, AlphaKind.Straight),
    )

    internal fun answerFor(model: Any?): Any? = (rules.firstOrNull { it.first(model) }?.second ?: otherwise).value

    public class Answer internal constructor(internal var value: Any?) {
        public infix fun returns(image: LoadedImage) { value = image }
        public infix fun fails(error: ImageError) { value = error }

        /** The load never ends, for a picture of the placeholder. */
        public fun staysLoading() { value = null }
    }
}
