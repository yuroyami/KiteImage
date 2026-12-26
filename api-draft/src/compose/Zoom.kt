package io.github.yuroyami.kiteimage.zoom

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.compose.LocalImageLoader

@Stable
public interface ZoomState {
    public val zoom: Float
    public val offset: Offset
    public suspend fun animateTo(zoom: Float, centre: Offset = Offset.Unspecified)
    public suspend fun reset()
}

@Composable public fun rememberZoomState(maxZoom: Float = 4f, minZoom: Float = 1f): ZoomState = TODO()

/** An image that can be zoomed. Large pictures are read in parts, so memory stays the same at every zoom. */
@Composable
public fun ZoomableKiteImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    state: ZoomState = rememberZoomState(),
    contentScale: ContentScale = ContentScale.Fit,
    onClick: ((Offset) -> Unit)? = null,
    onLongClick: ((Offset) -> Unit)? = null,
    loader: ImageLoader = LocalImageLoader.current,
) { TODO() }

/** The gestures alone, for any content. */
public fun Modifier.zoomable(state: ZoomState): Modifier = TODO()
