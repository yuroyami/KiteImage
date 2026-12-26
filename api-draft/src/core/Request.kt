package io.github.yuroyami.kiteimage

/** One picture and how it is wanted. Plain data: no view, no context, no callback. */
public class ImageRequest internal constructor(public val model: Any?) {
    public operator fun <T> get(option: ImageOption<T>): T = TODO()
    public fun copy(block: ImageRequestBuilder.() -> Unit): ImageRequest = TODO()
    override fun equals(other: Any?): Boolean = TODO()
    override fun hashCode(): Int = TODO()
}

public fun ImageRequest(model: Any?, block: ImageRequestBuilder.() -> Unit = {}): ImageRequest = TODO()

public fun ImageRequest.transform(vararg transforms: ImageTransform): ImageRequest = copy { transform(*transforms) }
public fun ImageRequest.analyze(vararg analyzers: ImageAnalyzer<*>): ImageRequest = copy { analyze(*analyzers) }

@KiteImageDsl
public interface ImageRequestBuilder {
    /** Only needed without a UI. A UI element gives its own size. A side of `null` is open. */
    public fun size(width: Int?, height: Int?, scale: Scale = Scale.Fit)
    public fun size(source: SizeSource, scale: Scale = Scale.Fit)
    public fun originalSize()
    /** Exactly these pixels, never a larger or smaller copy. */
    public fun exactSize()
    /** The size of the original, when your backend knows it. Reserves the place on the screen. */
    public fun sourceSize(width: Int, height: Int)

    /** Shown first: a smaller address, a ThumbHash, another request. */
    public fun preview(model: Any?)
    /** Tried in this order when loading fails. */
    public fun alternatives(vararg models: Any?)

    public fun transform(vararg transforms: ImageTransform)
    public fun analyze(vararg analyzers: ImageAnalyzer<*>)

    public fun header(name: String, value: String, sensitive: Boolean = false)
    public fun method(method: String, body: ByteArray? = null)
    public fun cacheRule(rule: CacheRule)
    /** Asks the server first and waits for the answer, even if the stored picture is fresh. */
    public fun refresh()
    /** What happens on the screen when a check in the background finds a new picture. */
    public fun afterRefresh(action: AfterRefresh)

    /** Separates pictures of different users. */
    public fun account(id: String?)
    /** Sets the identity by hand. */
    public fun key(key: String)
    /** Says that another source shows the same picture, for example a local file that was just uploaded. */
    public fun sameAs(key: String)

    public fun priority(priority: Priority)
    public fun engine(engine: ImageEngine)
    /** Whether an incomplete picture may be shown. It is never cached. */
    public fun allowPartial(allow: Boolean = true)
    public fun use(memory: CacheUse = CacheUse.On, disk: CacheUse = CacheUse.On, network: Boolean = true)
    public fun derived(copies: DerivedCopies)

    public operator fun <T> set(option: ImageOption<T>, value: T)
    /** Back to the default of the loader, for this one request. */
    public fun <T> unset(option: ImageOption<T>)
}

public enum class Scale { Fit, Fill }
public enum class Priority { High, Normal, Soon, Idle }
public enum class CacheUse { On, ReadOnly, WriteOnly, Off }
public enum class AfterRefresh { ShowNextTime, Replace }

/** A size that is found out later, for example by a view. */
public fun interface SizeSource { public suspend fun size(): PixelSize }

public data class PixelSize(public val width: Int, public val height: Int)

/** The pixels that are needed. [widthStep] rounds up to a list of steps, so that sizes repeat and caches hit. */
public interface NeededSize {
    public val width: Int
    public val height: Int
    public val widthStep: Int
}

/** What an option changes. The keys of the caches follow from it. */
public enum class Affects { Nothing, Bytes, Pixels }

public class ImageOption<T>(public val name: String, public val default: T, public val affects: Affects)

/** How long a stored picture counts as fresh. */
public sealed interface CacheRule {
    /** What the server says, with the rules of HTTP for a private cache. The default. */
    public data object Http : CacheRule
    /** Like [Http], but fresh for at least this long. */
    public class AtLeast(public val time: kotlin.time.Duration) : CacheRule
    /** Ignores the server. */
    public class Fixed(public val time: kotlin.time.Duration) : CacheRule
    /** Never asks again, like Coil. */
    public data object Forever : CacheRule
}
