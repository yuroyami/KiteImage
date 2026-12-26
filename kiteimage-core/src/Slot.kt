package io.github.yuroyami.kiteimage

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What happens to the old picture when a place gets another model. */
public enum class WhenModelChanges { StartOver, KeepOld }

public sealed interface SlotState {
    /** There is no model, or the size is not known yet. */
    public data object Waiting : SlotState
    public class Loading(public val received: Long, public val total: Long?) : SlotState
    public class Showing(public val isStale: Boolean, public val trace: Trace) : SlotState
    public class Failed(public val error: ImageError) : SlotState
}

/**
 * The behaviour of one place that shows a picture: when to load, what to draw, when to let go. It knows no UI. A module
 * for a toolkit is a thin shell around it, and your own toolkit can be one too.
 *
 * Use it from the thread of [scope]. [onChange] is called there when something new has to be drawn.
 */
public class ImageSlot(loader: ImageLoader, private val scope: CoroutineScope, private val onChange: (ImageSlot) -> Unit) {
    private var handle: LoadHandle? = null
    private var waiting: Job? = null
    private var releasing: Job? = null
    private var loadedFor: PixelSize? = null
    private var number = 0

    /** What to draw now. */
    public var image: LoadedImage? = null
        private set

    /** Whether [image] is only a preview of the picture. */
    public var isPreview: Boolean = false
        private set

    /** Whether [image] belongs to the model before this one. */
    public var isOld: Boolean = false
        private set
    public var state: SlotState = SlotState.Waiting
        private set
    public var whenModelChanges: WhenModelChanges = WhenModelChanges.StartOver
    public var onEvent: ((ImageEvent) -> Unit)? = null

    public var loader: ImageLoader = loader
        set(value) { if (field !== value) { field = value; changeModel() } }

    /** An equal model does not load again. */
    public var model: Any? = null
        set(value) { if (field != value) { field = value; changeModel() } }

    /** In pixels. `null` until the place has been measured. A side of `null` is open. */
    public var target: PixelTarget? = null
        set(value) {
            val old = field
            if (old == value) return
            field = value
            when {
                value == null -> Unit
                loadedFor == null && handle == null -> start()
                old?.scale != value.scale || grew(value) -> {
                    // A window that is dragged larger gives many sizes in a row.
                    waiting?.cancel()
                    waiting = scope.launch { delay(100.milliseconds); start() }
                }
            }
        }

    /** False lets the picture go. The pixels stay in the memory cache for a while. */
    public var isAttached: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (value) start() else { stop(); image = null; isPreview = false; isOld = false; loadedFor = null; state = SlotState.Waiting }
        }

    /** A picture that nobody sees goes last, and it is given back after a few seconds. */
    public var isVisible: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            handle?.priority = if (value) Priority.High else Priority.Soon
            releasing?.cancel()
            if (value) {
                if (image == null && handle == null) start()
            } else {
                releasing = scope.launch {
                    delay(5.seconds)
                    if (state is SlotState.Showing) { stop(); image = null; loadedFor = null }
                }
            }
        }

    /** Loads again, and keeps the picture until the new one is there. */
    public fun reload() { start(refresh = true) }

    private fun grew(new: PixelTarget): Boolean {
        val had = loadedFor ?: return true
        return (new.width ?: 0) > had.width * 1.3f || (new.height ?: 0) > had.height * 1.3f
    }

    private fun changeModel() {
        stop()
        loadedFor = null
        isOld = image != null
        isPreview = false
        if (!isAttached) return
        state = SlotState.Waiting
        start()
        // Nothing was in memory. A picture in memory has taken the place already, without an empty frame.
        if (isOld && (whenModelChanges == WhenModelChanges.StartOver || model == null)) { image = null; isOld = false }
        onChange(this)
    }

    private fun stop() {
        number++
        handle?.cancel()
        handle = null
        waiting?.cancel()
        waiting = null
    }

    private fun start(refresh: Boolean = false) {
        val model = model
        if (!isAttached) return
        val request = model as? ImageRequest ?: ImageRequest(model, emptyMap())
        if (model == null) return
        val target = target
        val hasSize = Options.Size in request.options
        if (target == null && !hasSize) return
        stop()
        val mine = number
        loadedFor = target?.let { PixelSize(it.width ?: Int.MAX_VALUE, it.height ?: Int.MAX_VALUE) } ?: PixelSize(Int.MAX_VALUE, Int.MAX_VALUE)
        if (state !is SlotState.Showing) state = SlotState.Loading(0, null)
        val options = buildMap {
            putAll(request.options)
            if (!hasSize) put(Options.Size, SizeSpec.Fixed(target!!))
            if (Options.Urgency !in request.options) put(Options.Urgency, if (isVisible) Priority.High else Priority.Soon)
            if (refresh) put(Options.Refresh, true)
        }
        val sized = ImageRequest(request.model, options)
        // The first frame can show a preview, even before the coroutine starts.
        if (!refresh && (image == null || isOld)) (loader.peek(sized) as? MemoryAnswer.Preview)?.let { image = it.image; isPreview = true; isOld = false }
        val running = loader.enqueue(sized, scope.coroutineContext) { event -> if (mine == number) handle(event) }
        if (mine == number && running.isActive) handle = running
    }

    private fun handle(event: ImageEvent) {
        when (event) {
            is ImageEvent.Progress -> state = SlotState.Loading(event.received, event.total).takeIf { state !is SlotState.Showing } ?: state
            is ImageEvent.Preview -> if (image == null || isOld || isPreview) { image = event.image; isPreview = true; isOld = false }
            is ImageEvent.Success -> { image = event.image; isPreview = false; isOld = false; state = SlotState.Showing(event.isStale, event.trace) }
            is ImageEvent.Failure -> {
                // A failed refresh keeps the good picture.
                if (image == null || isPreview || isOld || state !is SlotState.Showing) {
                    state = SlotState.Failed(event.error)
                    if (isOld) { image = null; isOld = false }
                }
            }
        }
        onEvent?.invoke(event)
        onChange(this)
    }
}
