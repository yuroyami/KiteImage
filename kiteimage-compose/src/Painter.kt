package io.github.yuroyami.kiteimage.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.IntSize
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.ImageSlot
import io.github.yuroyami.kiteimage.PixelTarget
import io.github.yuroyami.kiteimage.Scale
import kotlin.math.roundToInt

/**
 * For places that take a [Painter]. [size] is in pixels, and it must be given, because a painter does not know where it
 * is drawn. An animation shows its first frame. Prefer [KiteImage] where you can.
 */
@Composable
public fun rememberKiteImagePainter(
    model: Any?,
    size: IntSize,
    state: ImageState = rememberImageState(),
    scale: Scale = Scale.Fit,
    loader: ImageLoader = LocalImageLoader.current,
): Painter {
    val scope = rememberCoroutineScope()
    val painter = remember { SlotPainter() }
    val slot = remember(scope) { ImageSlot(loader, scope) { painter.show(it); state.follow(it) } }
    // In a composition that is thrown away, nothing must start. A picture in memory is there in the first frame all the same.
    DisposableEffect(slot, state) {
        state.slot = slot
        slot.isAttached = true
        onDispose { slot.isAttached = false; state.slot = null }
    }
    DisposableEffect(slot, model, size, scale, loader) {
        slot.loader = loader
        slot.target = PixelTarget(size.width, size.height, scale)
        slot.model = model
        onDispose {}
    }
    return painter
}

private class SlotPainter : Painter() {
    private var bitmap by mutableStateOf<ImageBitmap?>(null)
    private var natural by mutableStateOf(Size.Unspecified)
    private var alpha = 1f
    private var filter: ColorFilter? = null

    fun show(slot: ImageSlot) {
        val image = slot.image
        bitmap = image?.bitmapNow()
        natural = image?.let { Size(it.info.width.toFloat(), it.info.height.toFloat()) } ?: Size.Unspecified
    }

    override val intrinsicSize: Size get() = natural
    override fun applyAlpha(alpha: Float): Boolean { this.alpha = alpha; return true }
    override fun applyColorFilter(colorFilter: ColorFilter?): Boolean { filter = colorFilter; return true }
    override fun DrawScope.onDraw() {
        bitmap?.let { drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = alpha, colorFilter = filter) }
    }
}
