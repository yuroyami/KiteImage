package io.github.yuroyami.kiteimage.compose

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteimage.ImageError
import io.github.yuroyami.kiteimage.ImageEvent
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.KiteImageDsl
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.Playback
import io.github.yuroyami.kiteimage.Trace
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** The loader of everything below it. */
public val LocalImageLoader: ProvidableCompositionLocal<ImageLoader> = staticCompositionLocalOf { ImageLoader.default }

/**
 * Shows one image.
 *
 * [model] is an address, a file, bytes, a request, or a type that the loader knows. `null` means that there is no picture: the
 * [alternative] is loaded if there is one, otherwise the [placeholder] stays.
 * [contentDescription] is read aloud by screen readers. `null` says that the image is decoration.
 */
@Composable
public fun KiteImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    state: ImageState = rememberImageState(),
    alignment: Alignment = Alignment.Center,
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = 1f,
    colorFilter: ColorFilter? = null,
    filterQuality: FilterQuality = FilterQuality.Low,
    clipToBounds: Boolean = true,
    look: Look = LocalImageDefaults.current.look,
    expectedAspectRatio: Float? = null,
    placeholder: Placeholder = LocalImageDefaults.current.placeholder,
    alternative: Any? = null,
    error: Placeholder = LocalImageDefaults.current.error ?: placeholder,
    transition: ImageTransition = LocalImageDefaults.current.transition,
    whenModelChanges: WhenModelChanges = WhenModelChanges.StartOver,
    playback: Playback? = null,
    onEvent: ((ImageEvent) -> Unit)? = null,
    loader: ImageLoader = LocalImageLoader.current,
) { TODO() }

/** The same, with your own content over the image in each phase. No subcomposition. */
@Composable
public fun KiteImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    state: ImageState = rememberImageState(),
    alignment: Alignment = Alignment.Center,
    contentScale: ContentScale = ContentScale.Fit,
    look: Look = LocalImageDefaults.current.look,
    expectedAspectRatio: Float? = null,
    alternative: Any? = null,
    transition: ImageTransition = LocalImageDefaults.current.transition,
    whenModelChanges: WhenModelChanges = WhenModelChanges.StartOver,
    playback: Playback? = null,
    onEvent: ((ImageEvent) -> Unit)? = null,
    loader: ImageLoader = LocalImageLoader.current,
    content: @Composable (phase: ImagePhase) -> Unit,
) { TODO() }

/** For places that take a [Painter]. The size must be given, because a painter does not know where it is drawn. */
@Composable
public fun rememberKiteImagePainter(
    model: Any?,
    size: IntSize,
    state: ImageState = rememberImageState(),
    contentScale: ContentScale = ContentScale.Fit,
    loader: ImageLoader = LocalImageLoader.current,
): Painter = TODO()

/** What an image does right now, and the way to control it from outside. */
@Stable
public interface ImageState {
    public val phase: ImagePhase
    /** The picture that is shown, also while a new one loads. */
    public val image: LoadedImage?
    /** Where the picture came from, and why. */
    public val trace: Trace?
    /** Loads again, and keeps the picture until the new one is there. */
    public fun reload()
}

@Composable public fun rememberImageState(): ImageState = TODO()

/**
 * The position in an animation. The same [shared] name keeps several images in step.
 * With [respectReducedMotion], only the first frame is shown to people who switched animations off in their system.
 */
@Composable public fun rememberPlayback(shared: String? = null, respectReducedMotion: Boolean = true): Playback = TODO()

public sealed interface ImagePhase {
    /** There is no model, or the size is not known yet. */
    public data object Waiting : ImagePhase
    /** Both values are snapshot state. Read them while drawing, and nothing but the drawing is repeated. */
    public interface Loading : ImagePhase {
        public val progress: Float?
        public val preview: LoadedImage?
    }
    public class Showing(public val image: LoadedImage) : ImagePhase
    public class Failed(public val error: ImageError, public val retry: () -> Unit) : ImagePhase
}

/** What is shown while there is no picture. */
public interface Placeholder {
    public companion object {
        public val None: Placeholder get() = TODO()
        public val Shimmer: Placeholder get() = TODO()
        public fun Color(color: Color): Placeholder = TODO()
        public fun Icon(icon: ImageVector, tint: Color = androidx.compose.ui.graphics.Color.Unspecified): Placeholder = TODO()
        public fun Painter(painter: Painter): Placeholder = TODO()
        /** A ThumbHash or a BlurHash that came with your data. */
        public fun ThumbHash(hash: ByteArray): Placeholder = TODO()
        public fun BlurHash(hash: String): Placeholder = TODO()
    }
}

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

/** What happens to the old picture when a different one is asked for. */
public enum class WhenModelChanges { StartOver, KeepOld }

/** How a new picture takes the place of the old one. */
public fun interface ImageTransition {
    public fun DrawScope.draw(progress: Float, old: (DrawScope.() -> Unit)?, new: DrawScope.() -> Unit)
    public val duration: Duration get() = 150.milliseconds
    public val easing: Easing get() = FastOutSlowInEasing

    public companion object {
        public val None: ImageTransition get() = TODO()
        public fun Crossfade(duration: Duration = 150.milliseconds, easing: Easing = FastOutSlowInEasing): ImageTransition = TODO()
    }
}

/** How the picture is drawn. Costs no pixels of its own, and several uses share one cached picture. */
public class Look internal constructor() {
    public fun copy(block: LookBuilder.() -> Unit): Look = TODO()
    public companion object { public val None: Look get() = TODO() }
}

public fun Look(block: LookBuilder.() -> Unit): Look = TODO()

@KiteImageDsl
public interface LookBuilder {
    public var shape: Shape
    /** The part that stays visible when the picture is cropped. */
    public var focus: FocalPoint
    public var blur: Dp
    public var colorFilter: ColorFilter?
    public fun border(width: Dp, color: Color)
    public fun border(width: Dp, brush: Brush)
    public fun overlay(brush: Brush)
}

/** A point of the picture, from 0 to 1 on both axes. */
public data class FocalPoint(public val x: Float, public val y: Float) { public companion object { public val Center: FocalPoint = FocalPoint(0.5f, 0.5f) } }

/** Loads the next items of a list into memory, in the direction of the scroll. */
@Composable public fun <T> PreloadImages(state: LazyListState, items: List<T>, ahead: Int = 8, model: (T) -> Any?): Unit = TODO()
@Composable public fun <T> PreloadImages(state: LazyGridState, items: List<T>, ahead: Int = 8, model: (T) -> Any?): Unit = TODO()
@Composable public fun <T> PreloadImages(state: LazyStaggeredGridState, items: List<T>, ahead: Int = 8, model: (T) -> Any?): Unit = TODO()
@Composable public fun <T> PreloadImages(state: PagerState, items: List<T>, ahead: Int = 2, model: (T) -> Any?): Unit = TODO()

/** The picture as an [ImageBitmap]: without a copy where the platform allows it. */
public suspend fun LoadedImage.toImageBitmap(): ImageBitmap = TODO()

/** Colours the frames of all images below: from memory, disk or network. */
public enum class ImageDebug { Off, Overlay }
public val LocalImageDebug: ProvidableCompositionLocal<ImageDebug> = staticCompositionLocalOf { ImageDebug.Off }
