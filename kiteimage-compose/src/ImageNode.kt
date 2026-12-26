package io.github.yuroyami.kiteimage.compose

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.invalidateMeasurement
import androidx.compose.ui.node.requireGraphicsContext
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteimage.AnimatedImage
import io.github.yuroyami.kiteimage.ImageEvent
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.ImageSlot
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.PixelTarget
import io.github.yuroyami.kiteimage.Playback
import io.github.yuroyami.kiteimage.Scale
import io.github.yuroyami.kiteimage.SlotState
import io.github.yuroyami.kiteimage.Trace
import io.github.yuroyami.kiteimage.WhenModelChanges
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.DurationUnit
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class ImageElement(
    val model: Any?,
    val state: ImageState,
    val alignment: Alignment,
    val contentScale: ContentScale,
    val alpha: Float,
    val colorFilter: ColorFilter?,
    val filterQuality: FilterQuality,
    val look: Look,
    val expectedAspectRatio: Float?,
    val placeholder: Placeholder,
    val error: Placeholder,
    val transition: ImageTransition,
    val whenModelChanges: WhenModelChanges,
    val playback: Playback?,
    val onEvent: ((ImageEvent) -> Unit)?,
    val loader: ImageLoader,
    val debug: Boolean,
) : ModifierNodeElement<ImageNode>() {
    override fun create() = ImageNode(this)
    override fun update(node: ImageNode) = node.update(this)
    override fun InspectorInfo.inspectableProperties() { name = "kiteImage"; properties["model"] = model }
}

/** Measures, loads and draws one picture. A new state of the load repeats only the drawing, or the layout when the shape changes. */
internal class ImageNode(private var element: ImageElement) :
    Modifier.Node(), LayoutModifierNode, DrawModifierNode, GlobalPositionAwareModifierNode {

    override val shouldAutoInvalidate: Boolean get() = false

    private var slot: ImageSlot? = null
    private var isMeasuring = false
    private var shown: Picture? = null
    private var old: TransitionLayer? = null
    private var isFailed = false
    private var progress: Animatable<Float, *>? = null
    private var fading: Job? = null
    private var playing: Job? = null
    private var moving: Job? = null
    private var movingTime = Duration.ZERO
    private var ownPlayback: Playback? = null
    private var layer: GraphicsLayer? = null
    private var outline: Triple<Size, Look, Outline>? = null

    /** A picture with its bitmap, ready to be drawn. */
    private inner class Picture(val image: LoadedImage) : TransitionLayer {
        private var frame = -1
        private var bitmap: ImageBitmap? = null
        val natural = Size(image.info.width.toFloat(), image.info.height.toFloat())
        override val isOpaque get() = !image.info.hasAlpha && covers()

        /** A picture with empty bands beside it does not cover what is behind it. */
        private fun covers(): Boolean {
            val scale = element.contentScale
            return scale == ContentScale.Crop || scale == ContentScale.FillBounds || (lastSize.isSpecified && dstSize(lastSize).let { it.width >= lastSize.width - 1 && it.height >= lastSize.height - 1 })
        }

        fun bitmap(): ImageBitmap? {
            val wanted = if (image is AnimatedImage) playback().takeIf { image === shown?.image }?.frame ?: maxOf(frame, 0) else 0
            if (wanted != frame) { frame = wanted; bitmap = if (image is AnimatedImage) image.frame(wanted.coerceAtMost(image.frameCount - 1)).bitmapNow() else image.bitmapNow() }
            return bitmap
        }

        fun dstSize(size: Size): Size = element.contentScale.computeScaleFactor(natural, size).let { Size(natural.width * it.scaleX, natural.height * it.scaleY) }

        override fun DrawScope.draw(alpha: Float) {
            val bitmap = bitmap() ?: return
            val dst = dstSize(size)
            if (dst.width < 0.5f || dst.height < 0.5f || !(dst.width + dst.height).isFinite()) return
            val rounded = IntSize(dst.width.roundToInt(), dst.height.roundToInt())
            val space = IntSize(size.width.roundToInt(), size.height.roundToInt())
            val focus = element.look.focus
            val offset = if (focus == null) element.alignment.align(rounded, space, layoutDirection) else IntOffset(
                around(focus.x, rounded.width, space.width), around(focus.y, rounded.height, space.height),
            )
            val paint = { drawImage(bitmap, dstOffset = offset, dstSize = rounded, alpha = alpha * element.alpha, colorFilter = element.colorFilter ?: element.look.colorFilter, filterQuality = element.filterQuality) }
            if (rounded.width > space.width || rounded.height > space.height) clipRect { paint() } else paint()
        }

        /** Puts the focal point in the middle, as far as the picture reaches. */
        private fun around(focus: Float, drawn: Int, space: Int): Int =
            if (drawn <= space) (space - drawn) / 2 else (space / 2f - focus * drawn).roundToInt().coerceIn(space - drawn, 0)
    }

    private inner class Empty(private val placeholder: Placeholder) : TransitionLayer {
        override val isOpaque get() = false
        override fun DrawScope.draw(alpha: Float) = with(placeholder) { draw(alpha * element.alpha, movingTime) }
    }

    private var lastSize = Size.Unspecified

    private fun playback(): Playback = element.playback ?: ownPlayback ?: Playback().also { ownPlayback = it }

    // ---- Life

    override fun onAttach() {
        val slot = ImageSlot(element.loader, coroutineScope, ::onChange)
        slot.isVisible = false
        this.slot = slot
        element.state.slot = slot
        slot.onEvent = element.onEvent
        slot.whenModelChanges = element.whenModelChanges
        slot.model = element.model
        slot.isAttached = true
        // A list can use this node again without a new measurement, and only a measurement tells the size.
        invalidateMeasurement()
        updateMoving()
    }

    override fun onDetach() {
        slot?.isAttached = false
        if (element.state.slot === slot) element.state.slot = null
        slot = null
        shown = null
        old = null
        progress = null
        isFailed = false
        fading = null; playing = null; moving = null
        layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }
        layer = null
    }

    fun update(new: ImageElement) {
        val before = element
        if (before == new) return
        element = new
        val slot = slot ?: return
        if (before.state !== new.state) { if (before.state.slot === slot) before.state.slot = null; new.state.slot = slot; new.state.follow(slot) }
        slot.onEvent = new.onEvent
        slot.whenModelChanges = new.whenModelChanges
        if (before.playback !== new.playback) { playing?.cancel(); playing = null; startPlaying() }
        if (before.contentScale != new.contentScale) slot.target = slot.target?.let { targetFor(it.width, it.height) }
        slot.loader = new.loader
        slot.model = new.model
        updateMoving()
        invalidateMeasurement()
        invalidateDraw()
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val bounds = coordinates.boundsInWindow()
        slot?.isVisible = coordinates.isAttached && bounds.width > 0 && bounds.height > 0
    }

    private fun onChange(slot: ImageSlot) {
        val image = slot.image
        val before = shown
        val hadFailed = isFailed
        isFailed = slot.state is SlotState.Failed
        if (image !== before?.image || hadFailed != isFailed) {
            val new = image?.let(::Picture)
            // A picture that was in memory needs no transition. It would only look slow.
            val isFromMemory = (slot.state as? SlotState.Showing)?.trace?.origin == Trace.Origin.Memory && before == null
            if (new != null && !isFromMemory && !isMeasuring && element.transition.duration > Duration.ZERO && lastSize.isSpecified) fade(before ?: Empty(if (hadFailed) element.error else element.placeholder))
            else { fading?.cancel(); old = null; progress = null }
            shown = new
            playing?.cancel(); playing = null
            startPlaying()
            if (!isMeasuring && new?.natural != before?.natural) invalidateMeasurement()
            invalidateDraw()
        }
        element.state.follow(slot)
        updateMoving()
    }

    private fun fade(from: TransitionLayer) {
        val animation = Animatable(0f)
        old = from
        progress = animation
        fading?.cancel()
        fading = coroutineScope.launch {
            // Reading the value in draw() repeats the drawing for each step.
            animation.animateTo(1f, tween(element.transition.duration.toInt(DurationUnit.MILLISECONDS), easing = element.transition.easing))
            old = null
            progress = null
            invalidateDraw()
        }
    }

    // ---- Things that move

    private fun startPlaying() {
        val image = shown?.image as? AnimatedImage ?: return
        val playback = playback()
        playback.attach(image)
        playing = coroutineScope.launch {
            // Somebody who switched animations off in the system sees the first frame.
            if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f && element.playback == null) return@launch
            launch { playback.state.collect { invalidateDraw() } }
            // On its own, because a UI test ends endless animations by cancelling them.
            launch {
                playback.state.collectRunning {
                    while (playback.isPlaying) withInfiniteAnimationFrameNanos { if (slot?.isVisible == true) playback.tick(it.nanoseconds) }
                }
            }
        }
    }

    private suspend fun kotlinx.coroutines.flow.StateFlow<Playback.State>.collectRunning(run: suspend () -> Unit) {
        var isRunning = false
        collect { state -> if (state.isPlaying && !isRunning) { isRunning = true; try { run() } finally { isRunning = false } } }
    }

    private fun updateMoving() {
        val isNeeded = shown == null && !isFailed && element.placeholder.isMoving && isAttached
        if (!isNeeded) { moving?.cancel(); moving = null; return }
        if (moving != null) return
        moving = coroutineScope.launch {
            var start = 0L
            while (true) withInfiniteAnimationFrameNanos {
                if (start == 0L) start = it
                movingTime = (it - start).nanoseconds
                invalidateDraw()
            }
        }
    }

    // ---- Layout

    private fun targetFor(width: Int?, height: Int?): PixelTarget? = when (element.contentScale) {
        ContentScale.None -> null
        ContentScale.Crop, ContentScale.FillBounds -> PixelTarget(width, height, Scale.Fill)
        ContentScale.FillWidth -> PixelTarget(width, if (width == null) height else null)
        ContentScale.FillHeight -> PixelTarget(if (height == null) width else null, height)
        else -> PixelTarget(width, height, Scale.Fit)
    }

    private fun natural(): Size? = shown?.natural
    private fun ratio(): Float? = natural()?.let { it.width / it.height } ?: element.expectedAspectRatio ?: element.placeholder.aspectRatio

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else null
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else null
        if (width != 0 && height != 0) {
            isMeasuring = true
            // Without a scale, every pixel of the original is drawn, so a very large target asks for all of them.
            try { slot?.target = targetFor(width, height) ?: PixelTarget(null, null) } finally { isMeasuring = false }
        }
        val size = sizeIn(constraints)
        val placeable = measurable.measure(Constraints.fixed(size.width, size.height))
        return layout(size.width, size.height) { placeable.place(0, 0) }
    }

    private fun sizeIn(c: Constraints): IntSize {
        if (c.hasFixedWidth && c.hasFixedHeight) return IntSize(c.maxWidth, c.maxHeight)
        val ratio = ratio()?.takeIf { it > 0 && it.isFinite() } ?: return IntSize(c.minWidth, c.minHeight)
        if (c.hasFixedWidth) return IntSize(c.maxWidth, c.constrainHeight((c.maxWidth / ratio).roundToInt()))
        if (c.hasFixedHeight) return IntSize(c.constrainWidth((c.maxHeight * ratio).roundToInt()), c.maxHeight)
        val natural = natural()
        var width = natural?.width ?: if (c.hasBoundedWidth) c.maxWidth.toFloat() else if (c.hasBoundedHeight) c.maxHeight * ratio else c.minWidth.toFloat()
        if (c.hasBoundedWidth) width = minOf(width, c.maxWidth.toFloat())
        if (c.hasBoundedHeight) width = minOf(width, c.maxHeight * ratio)
        return IntSize(c.constrainWidth(width.roundToInt()), c.constrainHeight((width / ratio).roundToInt()))
    }

    // Asking for these sizes must not start a load, because they are not the size of the place.
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = widthFor(height)
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = widthFor(height)
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = heightFor(width)
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) = heightFor(width)

    private fun widthFor(height: Int): Int {
        val natural = natural()?.width?.roundToInt() ?: 0
        val ratio = ratio()
        return if (height == Constraints.Infinity || ratio == null) natural else (height * ratio).roundToInt()
    }

    private fun heightFor(width: Int): Int {
        val natural = natural()?.height?.roundToInt() ?: 0
        val ratio = ratio()
        return if (width == Constraints.Infinity || ratio == null) natural else (width / ratio).roundToInt()
    }

    // ---- Drawing

    override fun ContentDrawScope.draw() {
        lastSize = size
        val look = element.look
        val outline = look.shape?.let { shape ->
            outline?.takeIf { it.first == size && it.second == look }?.third ?: shape.createOutline(size, layoutDirection, this).also { outline = Triple(size, look, it) }
        }
        if (outline == null) picture(look) else clipPath(Path().apply { addOutline(outline) }) { picture(look) }
        look.border?.let { (width, brush) ->
            // Half of the line would lie outside, so it is drawn twice as wide and cut at the shape.
            val line = outline ?: Outline.Rectangle(androidx.compose.ui.geometry.Rect(Offset.Zero, size))
            clipPath(Path().apply { addOutline(line) }) { drawOutline(line, brush, style = Stroke(width.toPx() * 2)) }
        }
        drawContent()
        if (element.debug) debugFrame()
    }

    private fun DrawScope.picture(look: Look) {
        if (look.blur > 0.dp) {
            val layer = layer ?: requireGraphicsContext().createGraphicsLayer().also { layer = it }
            val radius = look.blur.toPx()
            layer.renderEffect = BlurEffect(radius, radius, androidx.compose.ui.graphics.TileMode.Clamp)
            layer.record { layers() }
            clipRect { drawLayer(layer) }
        } else {
            layers()
        }
        look.overlay?.let { if (shown != null) drawRect(it) }
    }

    private fun DrawScope.layers() {
        val new = shown ?: Empty(if (isFailed) element.error else element.placeholder)
        val old = old
        val progress = progress?.value
        if (old == null || progress == null) with(new) { draw(1f) } else with(element.transition) { draw(progress, old, new) }
    }

    private fun DrawScope.debugFrame() {
        val colour = when {
            isFailed -> Color.Red
            else -> when (element.state.trace?.origin) {
                Trace.Origin.Memory -> Color(0xFF2E9E4F)
                Trace.Origin.Disk, Trace.Origin.Local -> Color(0xFF2F6FDE)
                Trace.Origin.Network, Trace.Origin.Revalidated -> Color(0xFFF08A24)
                else -> Color.Gray
            }
        }
        drawRect(colour, style = Stroke(3.dp.toPx()))
    }
}
