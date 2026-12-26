package io.github.yuroyami.kiteimage.compose

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteimage.KiteImageDsl

/** How a picture is drawn. It costs no pixels of its own, so several uses share one cached picture. */
@Immutable
public class Look internal constructor(
    internal val shape: Shape?,
    internal val focus: FocalPoint?,
    internal val blur: Dp,
    internal val colorFilter: ColorFilter?,
    internal val border: Pair<Dp, Brush>?,
    internal val overlay: Brush?,
) {
    /** The same look with changes. */
    public fun copy(block: LookBuilder.() -> Unit): Look = LookBuilder(this).apply(block).build()

    override fun equals(other: Any?): Boolean = other is Look && other.shape == shape && other.focus == focus && other.blur == blur &&
        other.colorFilter == colorFilter && other.border == border && other.overlay == overlay
    override fun hashCode(): Int = listOf(shape, focus, blur, colorFilter, border, overlay).hashCode()

    public companion object {
        public val None: Look = Look(null, null, 0.dp, null, null, null)
    }
}

/** `Look { shape = CircleShape; border(1.dp, Color.Gray) }` */
public fun Look(block: LookBuilder.() -> Unit): Look = Look.None.copy(block)

@KiteImageDsl
public class LookBuilder internal constructor(from: Look) {
    /** Cuts the picture and its placeholder. */
    public var shape: Shape? = from.shape

    /** The part that stays visible when the picture is cropped. */
    public var focus: FocalPoint? = from.focus

    /** Blurs while drawing. Before Android 12, use the transform [Blur][io.github.yuroyami.kiteimage.Blur] instead. */
    public var blur: Dp = from.blur
    public var colorFilter: ColorFilter? = from.colorFilter
    private var border = from.border
    private var overlay = from.overlay

    public fun border(width: Dp, color: Color) { border(width, SolidColor(color)) }
    public fun border(width: Dp, brush: Brush) { border = width to brush }

    /** Drawn over the picture, for example a gradient under a title. */
    public fun overlay(brush: Brush) { overlay = brush }
    internal fun build() = Look(shape, focus, blur, colorFilter, border, overlay)
}

/** A point of the picture, from 0 to 1 on both axes. */
@Immutable
public data class FocalPoint(public val x: Float, public val y: Float) {
    init { require(x in 0f..1f && y in 0f..1f) { "A focal point is between 0 and 1, but this is $x, $y." } }

    public companion object { public val Center: FocalPoint = FocalPoint(0.5f, 0.5f) }
}
