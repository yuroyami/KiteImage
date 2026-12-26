package io.github.yuroyami.kiteimage

import kotlin.time.Duration

/** One picture and how it is wanted. Plain data: no view, no context, no callback. */
public class ImageRequest internal constructor(
    /** An address, a file, bytes, an [ImageSource] or a type that the loader knows. */
    public val model: Any?,
    internal val options: Map<ImageOption<*>, Any?>,
) {
    public operator fun <T> get(option: ImageOption<T>): T = options.read(option)

    /** The same request with changes. */
    public fun copy(block: ImageRequestBuilder.() -> Unit): ImageRequest =
        ImageRequest(model, ImageRequestBuilder(options.toMutableMap()).apply(block).options)

    internal fun withModel(model: Any?) = ImageRequest(model, options)

    override fun equals(other: Any?): Boolean = other is ImageRequest && other.model == model && other.options == options
    override fun hashCode(): Int = 31 * model.hashCode() + options.hashCode()
    override fun toString(): String = "ImageRequest(${if (model is String) withoutQuery(model) else model})"
}

/** Makes a request. In a UI module you rarely need one, because every place takes a plain address too. */
public fun ImageRequest(model: Any?, block: ImageRequestBuilder.() -> Unit = {}): ImageRequest =
    if (model is ImageRequest) model.copy(block) else ImageRequest(model, ImageRequestBuilder(mutableMapOf()).apply(block).options)

@Suppress("UNCHECKED_CAST")
internal fun <T> Map<ImageOption<*>, Any?>.read(option: ImageOption<T>): T = if (option in this) this[option] as T else option.default

/** What an option changes. The keys of the caches follow from it. */
public enum class Affects { Nothing, Bytes, Pixels }

/**
 * A setting of your own, for a source, an interceptor or a decoder.
 *
 * The value of an option that affects bytes or pixels becomes a part of the cache key, through its `toString()`.
 */
public class ImageOption<T>(public val name: String, public val default: T, public val affects: Affects) {
    override fun toString(): String = name
}

/** The settings of one request. The order of the calls does not matter. */
@KiteImageDsl
public class ImageRequestBuilder internal constructor(internal val options: MutableMap<ImageOption<*>, Any?>) {
    /** Only needed without a UI. A UI element gives its own size. A side of `null` is open. */
    public fun size(width: Int?, height: Int?, scale: Scale = Scale.Fit) {
        set(Options.Size, SizeSpec.Fixed(PixelTarget(width, height, scale)))
    }

    /** A size that is found out when the load starts. */
    public fun size(source: SizeSource, scale: Scale = Scale.Fit) { set(Options.Size, SizeSpec.Later(source, scale)) }

    /** The picture at its full size, without the limit for large pictures. */
    public fun originalSize() { set(Options.Size, SizeSpec.Original) }

    /** Exactly the pixels that are needed, never a larger or smaller copy from memory. */
    public fun exactSize(exact: Boolean = true) { set(Options.ExactSize, exact) }

    /** The size of the original, when your backend knows it. It reserves the place on the screen. */
    public fun sourceSize(width: Int, height: Int) { set(Options.SourceSize, PixelSize(width, height)) }

    /** Shown first: a smaller address, or another request. */
    public fun preview(model: Any?) { set(Options.Preview, model) }

    /** Tried in this order when loading fails. */
    public fun alternatives(vararg models: Any?) { set(Options.Alternatives, models.toList()) }

    public fun transform(vararg transforms: ImageTransform) { set(Options.Transforms, transforms.toList()) }
    public fun analyze(vararg analyzers: ImageAnalyzer<*>) { set(Options.Analyzers, analyzers.toList()) }

    /**
     * Adds a header line. A [sensitive] line is not sent on to another host, and it separates the picture in the
     * caches from the same picture with other credentials. `Authorization` and `Cookie` are always sensitive.
     * If a token changes often, call [account]: the picture is then found again with the new token.
     */
    public fun header(name: String, value: String, sensitive: Boolean = false) {
        val old = options.read(Options.Headers)
        set(Options.Headers, old.filterNot { it.name.equals(name, ignoreCase = true) } + HeaderLine(name, value, sensitive || isCredential(name)))
    }

    public fun method(method: String, body: ByteArray? = null) { set(Options.Method, MethodSpec(method.uppercase(), body)) }
    public fun cacheRule(rule: CacheRule) { set(Options.Rule, rule) }

    /** Asks the server first and waits for the answer, even if the stored picture is fresh. */
    public fun refresh(first: Boolean = true) { set(Options.Refresh, first) }

    /** What happens on the screen when a check in the background finds a new picture. */
    public fun afterRefresh(action: AfterRefresh) { set(Options.AfterRefreshing, action) }

    /** Separates the pictures of different users. [ImageLoader.clear] removes all pictures of one user. */
    public fun account(id: String?) { set(Options.Account, id) }

    /** Sets the identity of the picture by hand. */
    public fun key(key: String) { set(Options.Key, key) }

    /** Says that another source is the same picture, for example the local file that was just uploaded. Its pixels in memory are used. */
    public fun sameAs(model: Any?) { set(Options.SameAs, model) }

    public fun priority(priority: Priority) { set(Options.Urgency, priority) }

    /** The only decoder for this request. */
    public fun engine(engine: ImageEngine) { set(Options.Engine, engine) }

    /** Whether a picture that is cut off may be shown. It is never cached. */
    public fun allowPartial(allow: Boolean = true) { set(Options.AllowPartial, allow) }

    /** Whether an animated file plays. Without it, the first frame is a still picture. */
    public fun animated(animated: Boolean) { set(Options.Animated, animated) }

    public fun use(memory: CacheUse = CacheUse.On, disk: CacheUse = CacheUse.On, network: Boolean = true) {
        set(Options.Memory, memory)
        set(Options.Disk, disk)
        set(Options.Network, network)
    }

    public operator fun <T> set(option: ImageOption<T>, value: T) { options[option] = value }

    /** Back to the default of the loader. */
    public fun <T> unset(option: ImageOption<T>) { options.remove(option) }
}

/** [Fit] shows the whole picture inside the size. [Fill] covers the size and cuts the rest. */
public enum class Scale { Fit, Fill }

/** Who goes first. [High] is on the screen, [Soon] is about to be, [Idle] can wait. */
public enum class Priority { High, Normal, Soon, Idle }

public enum class CacheUse(internal val reads: Boolean, internal val writes: Boolean) {
    On(true, true), ReadOnly(true, false), WriteOnly(false, true), Off(false, false)
}

public enum class AfterRefresh { ShowNextTime, Replace }

/** A size that is found out later, for example by a view. */
public fun interface SizeSource { public suspend fun size(): PixelSize }

public data class PixelSize(public val width: Int, public val height: Int) {
    override fun toString(): String = "${width}x$height"
}

/** The place for a picture, in pixels. A side of `null` is open. */
public data class PixelTarget(public val width: Int?, public val height: Int?, public val scale: Scale = Scale.Fit) {
    override fun toString(): String = "${width ?: "any"}x${height ?: "any"} ${scale.name.lowercase()}"
}

/** The pixels that a server is asked for. [widthStep] rounds up to a list of steps, so that sizes repeat and caches hit. */
public class NeededSize internal constructor(public val width: Int, public val height: Int?, public val widthStep: Int)

/** How long a stored picture counts as fresh. */
public sealed interface CacheRule {
    /** What the server says, with the rules of HTTP for a private cache. The default. */
    public data object Http : CacheRule

    /** Like [Http], but fresh for at least this long. */
    public data class AtLeast(public val time: Duration) : CacheRule

    /** Ignores the server. */
    public data class Fixed(public val time: Duration) : CacheRule

    /** Never asks again. */
    public data object Forever : CacheRule
}

internal sealed interface SizeSpec {
    data class Fixed(val target: PixelTarget) : SizeSpec
    data class Later(val source: SizeSource, val scale: Scale) : SizeSpec
    data object Original : SizeSpec
}

internal data class HeaderLine(val name: String, val value: String, val sensitive: Boolean)
internal class MethodSpec(val method: String, val body: ByteArray?) {
    val key: String = method + (body?.let { ":" + contentKey(it) } ?: "")
    override fun equals(other: Any?) = other is MethodSpec && other.key == key
    override fun hashCode() = key.hashCode()
}

internal fun isCredential(name: String) = name.lowercase() in setOf("authorization", "cookie", "proxy-authorization")

/** The options of the library itself. [resolve] puts those that change bytes or pixels into the keys by hand. */
internal object Options {
    val Size = ImageOption<SizeSpec?>("size", null, Affects.Nothing)
    val ExactSize = ImageOption("exactSize", false, Affects.Nothing)
    val SourceSize = ImageOption<PixelSize?>("sourceSize", null, Affects.Nothing)
    val Preview = ImageOption<Any?>("preview", null, Affects.Nothing)
    val Alternatives = ImageOption<List<Any?>>("alternatives", emptyList(), Affects.Nothing)
    val Transforms = ImageOption<List<ImageTransform>>("transforms", emptyList(), Affects.Nothing)
    val Analyzers = ImageOption<List<ImageAnalyzer<*>>>("analyzers", emptyList(), Affects.Nothing)
    val Headers = ImageOption<List<HeaderLine>>("headers", emptyList(), Affects.Nothing)
    val Method = ImageOption<MethodSpec?>("method", null, Affects.Nothing)
    val Rule = ImageOption<CacheRule?>("cacheRule", null, Affects.Nothing)
    val Refresh = ImageOption("refresh", false, Affects.Nothing)
    val AfterRefreshing = ImageOption("afterRefresh", AfterRefresh.ShowNextTime, Affects.Nothing)
    val Account = ImageOption<String?>("account", null, Affects.Nothing)
    val Key = ImageOption<String?>("key", null, Affects.Nothing)
    val SameAs = ImageOption<Any?>("sameAs", null, Affects.Nothing)
    val Urgency = ImageOption("priority", Priority.Normal, Affects.Nothing)
    val Engine = ImageOption<ImageEngine?>("engine", null, Affects.Nothing)
    val AllowPartial = ImageOption("allowPartial", false, Affects.Nothing)
    val Animated = ImageOption("animated", true, Affects.Nothing)
    val Memory = ImageOption("memory", CacheUse.On, Affects.Nothing)
    val Disk = ImageOption("disk", CacheUse.On, Affects.Nothing)
    val Network = ImageOption("network", true, Affects.Nothing)
}
