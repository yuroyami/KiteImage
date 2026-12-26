package io.github.yuroyami.kiteimage.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import io.github.yuroyami.kiteimage.ImageEvent
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.ImageRequest
import io.github.yuroyami.kiteimage.Playback
import io.github.yuroyami.kiteimage.WhenModelChanges

/**
 * Shows one picture: `KiteImage("https://example.com/cat.jpg", contentDescription = "My cat")`.
 *
 * The size of the place decides how many pixels are decoded, so a list of thumbnails stays small in memory.
 *
 * @param model an address, a file, bytes, an [ImageRequest], or a type that the loader knows. `null` means that there is
 *   no picture: the [alternative] is loaded if there is one, otherwise the [placeholder] stays.
 * @param contentDescription is read aloud by screen readers. `null` says that the picture is decoration.
 * @param expectedAspectRatio width divided by height. It reserves the place while the real shape is not known.
 * @param alternative another model, tried when [model] fails.
 * @param error stays when nothing could be loaded.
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
) {
    val element = ImageElement(
        withAlternative(model, alternative), state, alignment, contentScale, alpha, colorFilter, filterQuality, look, expectedAspectRatio,
        placeholder, error, transition, whenModelChanges, playback, onEvent, loader, LocalImageDebug.current,
    )
    Layout(modifier.described(contentDescription).then(element)) { _, constraints -> layout(constraints.minWidth, constraints.minHeight) {} }
}

/**
 * The same, with your own content over the picture in each phase, for example a spinner or a button to try again.
 * The picture itself is drawn by this function.
 */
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
    placeholder: Placeholder = LocalImageDefaults.current.placeholder,
    alternative: Any? = null,
    transition: ImageTransition = LocalImageDefaults.current.transition,
    whenModelChanges: WhenModelChanges = WhenModelChanges.StartOver,
    playback: Playback? = null,
    onEvent: ((ImageEvent) -> Unit)? = null,
    loader: ImageLoader = LocalImageLoader.current,
    content: @Composable BoxScope.(phase: ImagePhase) -> Unit,
) {
    val element = ImageElement(
        withAlternative(model, alternative), state, alignment, contentScale, 1f, null, FilterQuality.Low, look, expectedAspectRatio,
        placeholder, placeholder, transition, whenModelChanges, playback, onEvent, loader, LocalImageDebug.current,
    )
    Box(modifier.described(contentDescription).then(element), Alignment.Center) { content(state.phase) }
}

private fun withAlternative(model: Any?, alternative: Any?): Any? =
    if (alternative == null) model else ImageRequest(model) { alternatives(alternative) }

private fun Modifier.described(text: String?): Modifier = if (text == null) this else semantics { contentDescription = text; role = Role.Image }
