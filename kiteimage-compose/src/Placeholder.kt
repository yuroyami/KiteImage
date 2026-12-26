package io.github.yuroyami.kiteimage.compose

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.IntSize
import io.github.yuroyami.kitecanvas.pixels.compose.toImageBitmap
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.DurationUnit

/** What is shown while there is no picture. */
@Stable
public interface Placeholder {
    /** Width divided by height of the coming picture, when the placeholder knows it. */
    public val aspectRatio: Float? get() = null

    /** Whether it is drawn anew for each frame. */
    public val isMoving: Boolean get() = false

    /** [time] counts from the start of the loading. */
    public fun DrawScope.draw(alpha: Float, time: Duration)

    public companion object {
        public val None: Placeholder = object : Placeholder { override fun DrawScope.draw(alpha: Float, time: Duration) {} }

        /** A gray area with a light that moves over it. */
        public val Shimmer: Placeholder = Shimmer(androidx.compose.ui.graphics.Color(0x1F888888), androidx.compose.ui.graphics.Color(0x40AAAAAA))
        public fun Shimmer(base: androidx.compose.ui.graphics.Color, light: androidx.compose.ui.graphics.Color): Placeholder = ShimmerPlaceholder(base, light)
        public fun Color(color: androidx.compose.ui.graphics.Color): Placeholder = ColorPlaceholder(color)

        /** An icon in its own size in the middle, or smaller when it does not fit. */
        public fun Painter(painter: Painter): Placeholder = PainterPlaceholder(painter)

        /** A ThumbHash that came with your data. It also reserves the right shape. */
        public fun ThumbHash(hash: ByteArray): Placeholder = HashPlaceholder(hash.contentHashCode(), io.github.yuroyami.kiteimage.ThumbHash.aspectRatio(hash)) { io.github.yuroyami.kiteimage.ThumbHash.decode(hash)?.toImageBitmap() }

        /** A BlurHash that came with your data. */
        public fun BlurHash(hash: String, aspectRatio: Float? = null): Placeholder = HashPlaceholder(hash, aspectRatio) { io.github.yuroyami.kiteimage.BlurHash.decode(hash)?.toImageBitmap() }
    }
}

@Immutable
private data class ColorPlaceholder(val color: androidx.compose.ui.graphics.Color) : Placeholder {
    override fun DrawScope.draw(alpha: Float, time: Duration) = drawRect(color, alpha = alpha)
}

@Immutable
private data class ShimmerPlaceholder(val base: androidx.compose.ui.graphics.Color, val light: androidx.compose.ui.graphics.Color) : Placeholder {
    override val isMoving get() = true
    override fun DrawScope.draw(alpha: Float, time: Duration) {
        drawRect(base, alpha = alpha)
        val progress = (time.toDouble(DurationUnit.MILLISECONDS) % 1400 / 1400).toFloat()
        val band = maxOf(size.width * 0.6f, 1f)
        val x = -band + (size.width + 2 * band) * progress
        drawRect(Brush.linearGradient(listOf(light.copy(alpha = 0f), light, light.copy(alpha = 0f)), Offset(x - band / 2, 0f), Offset(x + band / 2, band * 0.2f)), alpha = alpha)
    }
}

@Immutable
private data class PainterPlaceholder(val painter: Painter) : Placeholder {
    override fun DrawScope.draw(alpha: Float, time: Duration) {
        val own = painter.intrinsicSize
        val scale = minOf(1f, size.width / own.width, size.height / own.height)
        // A painter without a size of its own fills the place.
        val drawn = if (scale.isNaN() || own.width.isInfinite()) size else own * scale
        drawContext.transform.translate((size.width - drawn.width) / 2, (size.height - drawn.height) / 2)
        with(painter) { draw(drawn, alpha) }
        drawContext.transform.translate(-(size.width - drawn.width) / 2, -(size.height - drawn.height) / 2)
    }
}

private class HashPlaceholder(private val key: Any, override val aspectRatio: Float?, decode: () -> androidx.compose.ui.graphics.ImageBitmap?) : Placeholder {
    private val bitmap by lazy(decode)
    override fun DrawScope.draw(alpha: Float, time: Duration) {
        bitmap?.let { drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = alpha, filterQuality = FilterQuality.Medium) }
    }
    override fun equals(other: Any?) = other is HashPlaceholder && other.key == key
    override fun hashCode() = key.hashCode()
}
