package io.github.yuroyami.kiteimage

import kotlin.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The position in an animation. One for each view, or one for several views that move in step.
 * Use it from one thread, normally the main thread.
 */
public class Playback(isPlaying: Boolean = true, speed: Float = 1f, repeat: Repeat = Repeat.FromFile) {
    /** What a view needs to know: the frame to draw, and whether the time goes on. */
    public data class State(public val frame: Int, public val isPlaying: Boolean)

    private val current = MutableStateFlow(State(0, isPlaying))
    private var image: AnimatedImage? = null
    private var lastTick: Duration? = null
    private var time = Duration.ZERO
    private var rounds = 0

    /** Changes only when there is something new to draw. */
    public val state: StateFlow<State> = current.asStateFlow()

    public var isPlaying: Boolean
        get() = current.value.isPlaying
        set(value) {
            if (value == isPlaying) return
            lastTick = null
            // Play after the end starts from the beginning.
            if (value && isAtEnd()) { time = Duration.ZERO; rounds = 0 }
            show(value)
        }

    public var speed: Float = speed
        set(value) {
            require(value >= 0f) { "The speed must not be negative, but is $value." }
            field = value
        }

    public var repeat: Repeat = repeat
    public var onEnd: (() -> Unit)? = null

    public val frame: Int get() = current.value.frame

    /** The time inside of the current round. */
    public val position: Duration get() = time

    public fun seekTo(frame: Int) {
        val image = image ?: return
        seekTo((0 until frame.coerceIn(0, image.frameCount - 1)).fold(Duration.ZERO) { sum, i -> sum + image.delayOf(i) })
    }

    public fun seekTo(position: Duration) {
        time = position.coerceIn(Duration.ZERO, image?.duration ?: position.coerceAtLeast(Duration.ZERO))
        lastTick = null
        show(isPlaying)
    }

    public fun restart() {
        rounds = 0
        time = Duration.ZERO
        lastTick = null
        show(true)
    }

    /** Connects an animation. The position starts over when it is another one. */
    @InternalKiteImageApi
    public fun attach(image: AnimatedImage) {
        if (this.image === image) return
        // The same file at another size goes on where it was.
        val isSame = this.image.let { it != null && it.frameCount == image.frameCount && it.duration == image.duration }
        this.image = image
        if (!isSame) { time = Duration.ZERO; rounds = 0; lastTick = null }
        show(isPlaying)
    }

    /** Moves on to the time [now] of any steady clock. Several views may call it with the same time. */
    @InternalKiteImageApi
    public fun tick(now: Duration) {
        val image = image ?: return
        val last = lastTick
        lastTick = now
        if (!isPlaying || last == null || now <= last) return
        time += (now - last) * speed.toDouble()
        var isOver = false
        if (time >= image.duration) {
            val more = (time / image.duration).toInt()
            rounds += more
            val limit = when (val wanted = repeat) {
                Repeat.FromFile -> (image.repeat as? Repeat.Times)?.count
                Repeat.Forever -> null
                is Repeat.Times -> wanted.count
            }
            isOver = limit != null && rounds >= limit
            time = if (isOver) image.duration else time - image.duration * more
        }
        show(!isOver)
        if (isOver) onEnd?.invoke()
    }

    private fun isAtEnd() = image.let { it != null && time >= it.duration }

    private fun show(isPlaying: Boolean) {
        val image = image
        var frame = 0
        if (image != null) {
            var left = time - image.delayOf(0)
            while (left >= Duration.ZERO && frame < image.frameCount - 1) left -= image.delayOf(++frame)
        }
        current.value = State(frame, isPlaying)
    }
}
