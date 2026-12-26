package io.github.yuroyami.kiteimage

import kotlin.math.round

/** One step of a load. */
public sealed interface ImageEvent {
    public class Progress(public val received: Long, public val total: Long?) : ImageEvent

    /** The right picture, not yet at its best. */
    public class Preview(public val image: LoadedImage) : ImageEvent

    /**
     * The picture. With [isStale], a check for a newer one still runs in the background. A second success can follow
     * when the request asks for [AfterRefresh.Replace].
     */
    public class Success(public val image: LoadedImage, public val isStale: Boolean, public val trace: Trace) : ImageEvent

    /** [stillShown] is a preview that stays, when there is one. */
    public class Failure(public val error: ImageError, public val stillShown: LoadedImage?, public val trace: Trace) : ImageEvent
}

/** The end of a load: a picture or an error. */
public class ImageResult internal constructor(
    public val request: ImageRequest,
    public val image: LoadedImage?,
    public val error: ImageError?,
    public val isStale: Boolean,
    public val trace: Trace,
    private val facts: Map<String, Any>,
) {
    /** The answer of an analyzer of the request, for example `result[Palette]`. */
    @Suppress("UNCHECKED_CAST")
    public operator fun <T : Any> get(analyzer: ImageAnalyzer<T>): T? = facts[analyzer.key] as T?
}

/** What happened, step by step. [toString] prints it as a small table. */
public class Trace internal constructor(
    private val label: String,
    /** Where the pixels came from. */
    public val origin: Origin,
    /** Why the memory cache did not have the picture. `null` when it had it. */
    public val memoryMiss: MemoryMiss?,
    public val steps: List<Step>,
    /** The decoder that made the pixels. */
    public val decoder: String?,
    public val totalMillis: Double,
    private val size: String?,
) {
    public class Step(public val name: String, public val millis: Double, public val detail: String? = null)

    /** [Revalidated] means that the server said that the stored picture is still current. */
    public enum class Origin { Memory, Disk, Revalidated, Network, Local, None }

    override fun toString(): String = buildString {
        append(label)
        size?.let { append(" → ").append(it) }
        append("\n  total    ").append(ms(totalMillis))
        if (steps.isNotEmpty()) append(": ").append(steps.joinToString(" · ") { "${it.name} ${ms(it.millis)}" })
        append("\n  source   ").append(origin.name.lowercase())
        steps.firstOrNull { it.name == "fetch" }?.detail?.let { append(", ").append(it) }
        append("\n  memory   ").append(memoryMiss?.toString() ?: "hit")
        decoder?.let { append("\n  decoder  ").append(it) }
        steps.firstOrNull { it.name == "decode" }?.detail?.let { append(", ").append(it) }
    }

    private fun ms(value: Double): String = "${round(value * 10) / 10} ms"
}

/** Why the memory cache could not answer. */
public sealed interface MemoryMiss {
    public data object NotThere : MemoryMiss { override fun toString(): String = "was not there" }

    public data class WrongSize(public val had: PixelSize, public val wanted: PixelTarget) : MemoryMiss {
        override fun toString(): String = "had $had, but $wanted was needed"
    }

    public data object ForbiddenByRequest : MemoryMiss { override fun toString(): String = "not asked, the request forbids it" }
}

/** What would happen for a request: what to show now, and the way to the needed pixels. */
public class Plan(public val now: String, public val path: List<String>) {
    override fun toString(): String = "now: $now\nthen: " + path.ifEmpty { listOf("nothing") }.joinToString(" → ")
}
