package io.github.yuroyami.kiteimage.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.yuroyami.kiteimage.ImageError
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.ImageSlot
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.Playback
import io.github.yuroyami.kiteimage.SlotState
import io.github.yuroyami.kiteimage.Trace

/** The loader of everything below it. */
public val LocalImageLoader: ProvidableCompositionLocal<ImageLoader> = staticCompositionLocalOf { ImageLoader.default }

/** Defaults for a theme, or for a part of the app. */
@Immutable
public class ImageDefaults(
    public val placeholder: Placeholder = Placeholder.None,
    /** `null` keeps the placeholder. */
    public val error: Placeholder? = null,
    public val look: Look = Look.None,
    public val transition: ImageTransition = ImageTransition.Crossfade(),
)

public val LocalImageDefaults: ProvidableCompositionLocal<ImageDefaults> = staticCompositionLocalOf { ImageDefaults() }

/** Draws a frame around each picture: green from memory, blue from disk or from this device, orange from the network, red for an error. */
public val LocalImageDebug: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { false }

/** What a picture does right now, and the way to control it from outside. */
@Stable
public class ImageState internal constructor() {
    internal var slot: ImageSlot? = null
    private val retry: () -> Unit = { reload() }
    private val loading = ImagePhase.Loading()

    public var phase: ImagePhase by mutableStateOf(ImagePhase.Waiting)
        private set

    /** What is on the screen, also a preview, or the old picture while a new one loads. */
    public var image: LoadedImage? by mutableStateOf(null)
        private set

    /** Where the picture came from, and why. */
    public var trace: Trace? by mutableStateOf(null)
        private set

    /** Loads again, and keeps the picture until the new one is there. */
    public fun reload() { slot?.reload() }

    internal fun follow(slot: ImageSlot) {
        image = slot.image
        when (val state = slot.state) {
            SlotState.Waiting -> phase = ImagePhase.Waiting
            is SlotState.Loading -> {
                loading.progress = state.total?.takeIf { it > 0 }?.let { (state.received.toFloat() / it).coerceIn(0f, 1f) }
                loading.preview = slot.image
                phase = loading
            }
            is SlotState.Showing -> slot.image?.let { shown ->
                trace = state.trace
                if ((phase as? ImagePhase.Showing)?.image !== shown) phase = ImagePhase.Showing(shown)
            }
            is SlotState.Failed -> if ((phase as? ImagePhase.Failed)?.error !== state.error) phase = ImagePhase.Failed(state.error, retry)
        }
    }
}

@Composable
public fun rememberImageState(): ImageState = remember { ImageState() }

/** Where a picture is on its way to the screen. */
@Stable
public sealed interface ImagePhase {
    /** There is no model, or the size is not known yet. */
    public data object Waiting : ImagePhase

    /** Both values are snapshot state. Read them while drawing, and only the drawing is repeated. */
    @Stable
    public class Loading internal constructor() : ImagePhase {
        /** From 0 to 1. `null` when the server does not tell the size. */
        public var progress: Float? by mutableStateOf(null)
            internal set
        public var preview: LoadedImage? by mutableStateOf(null)
            internal set
    }

    public class Showing(public val image: LoadedImage) : ImagePhase
    public class Failed(public val error: ImageError, public val retry: () -> Unit) : ImagePhase
}

/** The position in an animation. Give the same one to several images, and they move in step. */
@Composable
public fun rememberPlayback(isPlaying: Boolean = true): Playback = remember { Playback(isPlaying) }
