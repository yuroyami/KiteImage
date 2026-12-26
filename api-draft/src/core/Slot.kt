package io.github.yuroyami.kiteimage

/**
 * The behaviour of one place that shows an image: when to load, what to draw, when to let go. It knows no UI.
 * Compose, Android Views and UIKit are thin shells around it, and your own toolkit can be one too.
 */
public interface ImageSlot {
    public var model: Any?
    /** In pixels. `null` until the place has been measured. */
    public var size: PixelSize?
    public var isAttached: Boolean
    public var isVisible: Boolean

    /** What to draw now. */
    public val image: LoadedImage?
    public val state: SlotState
    public fun reload()
    public fun clear()
}

public sealed interface SlotState {
    public data object Empty : SlotState
    public class Loading(public val received: Long, public val total: Long?) : SlotState
    public class Showing(public val isStale: Boolean, public val trace: Trace) : SlotState
    public class Failed(public val error: ImageError) : SlotState
}

/** Makes a slot for a toolkit of your own. [onChange] is called when something new has to be drawn. */
public fun ImageLoader.slot(onChange: () -> Unit): ImageSlot = TODO()
