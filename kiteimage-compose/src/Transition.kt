package io.github.yuroyami.kiteimage.compose

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** One of the two pictures of an [ImageTransition]. It can be a placeholder too. */
public interface TransitionLayer {
    /** Whether it covers everything behind it. */
    public val isOpaque: Boolean
    public fun DrawScope.draw(alpha: Float = 1f)
}

/** How a new picture takes the place of the old one. A picture that is in memory is shown at once, without a transition. */
@Stable
public interface ImageTransition {
    public val duration: Duration get() = 150.milliseconds
    public val easing: Easing get() = FastOutSlowInEasing

    /** [progress] goes from 0 to 1. */
    public fun DrawScope.draw(progress: Float, old: TransitionLayer, new: TransitionLayer)

    public companion object {
        public val None: ImageTransition = object : ImageTransition {
            override val duration get() = Duration.ZERO
            override fun DrawScope.draw(progress: Float, old: TransitionLayer, new: TransitionLayer) = with(new) { draw() }
        }

        public fun Crossfade(duration: Duration = 150.milliseconds, easing: Easing = FastOutSlowInEasing): ImageTransition = CrossfadeTransition(duration, easing)
    }
}

private data class CrossfadeTransition(override val duration: Duration, override val easing: Easing) : ImageTransition {
    override fun DrawScope.draw(progress: Float, old: TransitionLayer, new: TransitionLayer) {
        if (new.isOpaque) {
            with(old) { draw() }
            with(new) { draw(progress) }
            return
        }
        // Two half transparent pictures on top of each other would let the background shine through, so their light is added.
        val area = Rect(Offset.Zero, size)
        val canvas = drawContext.canvas
        canvas.saveLayer(area, Paint())
        with(old) { draw(1f - progress) }
        canvas.saveLayer(area, Paint().apply { blendMode = BlendMode.Plus })
        with(new) { draw(progress) }
        canvas.restore()
        canvas.restore()
    }
}
