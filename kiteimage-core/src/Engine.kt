package io.github.yuroyami.kiteimage

import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kiteimage.internal.findModules

/** A decoder: that of the platform, ImageKodec, or yours. It must be safe to use from several threads. */
public interface ImageEngine {
    public val name: String

    /** Whether the decoder runs without native code, so that a hostile file cannot write into foreign memory. */
    public val isMemorySafe: Boolean get() = false

    /**
     * Reads size, rotation and frames of a format that the loader itself cannot read, from the whole file.
     * `null` means that this engine does not know the format. Damaged files may throw.
     */
    public suspend fun probe(bytes: ByteArray, format: ImageFormat): ImageInfo? = null

    /** Answered from the header. An engine that names a format goes before one that says [Support.IfNobodyElse]. */
    public fun support(info: ImageInfo): Support

    /**
     * Makes the picture, upright and with exactly the size [DecodeSpec.target]. An engine that answered
     * [Support.Full] returns an [AnimatedImage] when [DecodeSpec.animate] is true.
     */
    public suspend fun decode(source: ByteSource, info: ImageInfo, spec: DecodeSpec): LoadedImage
}

/** [Still] shows the first frame of an animation, [Full] shows them all. */
public enum class Support { No, IfNobodyElse, Still, Full }

/** What a decoder should make. */
public class DecodeSpec internal constructor(
    /** The pixels to make: scale, limits and rounding are already worked out. */
    public val target: PixelSize,
    public val animate: Boolean,
    public val allowPartial: Boolean,
    /** Memory for the frames of one animation. An engine makes the frames smaller until they fit. */
    public val maxAnimationBytes: Long,
    private val options: Map<ImageOption<*>, Any?>,
    private val needed: () -> Boolean,
) {
    /** False when nobody waits any more. Cheap enough to ask for every row. */
    public val isNeeded: Boolean get() = needed()

    /** Ends the decode when nobody waits any more. */
    public fun checkNeeded() { if (!needed()) throw NotNeededException() }

    /** The value of an option of your own. */
    public operator fun <T> get(option: ImageOption<T>): T = options.read(option)

    /** The size of the frames of an animation with [frameCount] frames, so that all of them fit into the limit. */
    public fun frameSize(frameCount: Int): PixelSize {
        val bytes = 4L * target.width * target.height * frameCount
        if (bytes <= maxAnimationBytes) return target
        val shrink = kotlin.math.sqrt(maxAnimationBytes.toDouble() / bytes)
        return PixelSize((target.width * shrink).toInt().coerceAtLeast(1), (target.height * shrink).toInt().coerceAtLeast(1))
    }
}

/** A part of KiteImage in another artifact. It adds its decoders and sources to every new loader. */
public fun interface KiteImageModule {
    public fun ImageLoaderBuilder.install()
}

/** Modules that register themselves. An app does not need this. */
@InternalKiteImageApi
public object KiteImageModules {
    private val lock = kotlinx.atomicfu.locks.SynchronizedObject()
    private var registered = listOf<Pair<String, KiteImageModule>>()

    /** A second registration of the same [name] does nothing. */
    public fun register(name: String, module: KiteImageModule): Unit = kotlinx.atomicfu.locks.synchronized(lock) {
        if (registered.none { it.first == name }) registered = registered + (name to module)
    }

    internal fun all(): List<KiteImageModule> {
        findModules()
        return kotlinx.atomicfu.locks.synchronized(lock) { registered }.sortedBy { it.first }.map { it.second }
    }
}

/** Work on pixels that several engines need. */
@InternalKiteImageApi
public object PixelTools {
    /** Scales by averaging every pixel that a new pixel covers. */
    public fun resample(image: PixelBuffer, width: Int, height: Int): PixelBuffer = io.github.yuroyami.kiteimage.internal.resample(image, width, height)

    /** Turns stored pixels upright. [orientation] is the value of the EXIF tag. */
    public fun upright(image: PixelBuffer, orientation: Int): PixelBuffer = io.github.yuroyami.kiteimage.internal.upright(image, orientation)
}
