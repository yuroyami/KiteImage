package io.github.yuroyami.kiteimage

import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** A finished picture. It never changes, and any number of views can show it. Libraries can add their own kinds. */
public interface LoadedImage {
    /** Facts about the original. */
    public val info: ImageInfo

    /** Width of these pixels. It can be smaller than the width of the original in [info]. */
    public val width: Int
    public val height: Int

    /** Memory that this picture holds. */
    public val byteSize: Long
}

/** Pixels, in the form that the platform draws fastest. */
public interface RasterImage : LoadedImage {
    /** The pixels in a form that common code can read. Do not write into the buffer. */
    public suspend fun toPixels(): PixelBuffer
}

/** Frames and their times. The position is in a [Playback], not here, so views can share one animation. */
public interface AnimatedImage : LoadedImage {
    public val frameCount: Int
    public val duration: Duration

    /** How often the file says that the animation plays. */
    public val repeat: Repeat

    /** The picture of one frame. */
    public fun frame(index: Int): RasterImage

    /** How long a frame is shown. */
    public fun delayOf(index: Int): Duration
}

/** How often an animation plays. */
public sealed interface Repeat {
    /** As the file says. */
    public data object FromFile : Repeat
    public data object Forever : Repeat
    public data class Times(public val count: Int) : Repeat {
        init { require(count >= 1) { "An animation plays at least once, but count is $count." } }
    }
}

/** A picture in plain memory, on every platform. */
public class PixelImage(override val info: ImageInfo, public val pixels: PixelBuffer) : RasterImage {
    override val width: Int get() = pixels.width
    override val height: Int get() = pixels.height
    override val byteSize: Long get() = 4L * pixels.width * pixels.height
    override suspend fun toPixels(): PixelBuffer = pixels
}

/** An animation that holds all of its frames. */
public class FrameAnimation(
    override val info: ImageInfo,
    private val frames: List<RasterImage>,
    delays: List<Duration>,
    override val repeat: Repeat,
) : AnimatedImage {
    private val delays = delays.map(::shownFor)

    init {
        require(frames.isNotEmpty()) { "An animation needs at least one frame." }
        require(frames.size == delays.size) { "${frames.size} frames have ${delays.size} delays." }
    }

    override val width: Int get() = frames[0].width
    override val height: Int get() = frames[0].height
    override val byteSize: Long = frames.sumOf { it.byteSize }
    override val frameCount: Int get() = frames.size
    override val duration: Duration = this.delays.fold(Duration.ZERO) { sum, delay -> sum + delay }
    override fun frame(index: Int): RasterImage = frames[index]
    override fun delayOf(index: Int): Duration = delays[index]
}

/** Browsers and other viewers show very short times as a tenth of a second, and files count on it. */
private fun shownFor(delay: Duration): Duration = if (delay <= 10.milliseconds) 100.milliseconds else delay
