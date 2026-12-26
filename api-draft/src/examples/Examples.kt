@file:Suppress("unused", "UNUSED_VARIABLE", "UNUSED_PARAMETER")

package examples

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kitecanvas.vector.KiteColor
import io.github.yuroyami.kitecanvas.vector.KitePath
import io.github.yuroyami.kitecanvas.vector.Paint
import io.github.yuroyami.kiteimage.*
import io.github.yuroyami.kiteimage.compose.*
import io.github.yuroyami.kiteimage.extras.*
import io.github.yuroyami.kiteimage.zoom.*
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private class User(val name: String, val avatarUrl: String?)
private class BookCover(val id: Int, val path: String)
private class Photo(val url: String, val mirrorUrl: String, val title: String, val width: Int, val height: Int)
private interface Library { suspend fun read(path: String): ByteArray }

// ---- 1, 13.1
@Composable private fun Smallest(user: User) {
    KiteImage(user.avatarUrl, contentDescription = user.name, Modifier.size(48.dp))
}

// ---- 5.2
private val Page = ImageOption(name = "page", default = 0, affects = Affects.Pixels)

// ---- 5.5
private fun models(library: Library) = ImageLoader {
    source<User> { user -> user.avatarUrl }
    source<BookCover> { cover -> ImageSource.Bytes(key = "cover/${cover.id}") { library.read(cover.path) } }
}

// ---- 5.11
private suspend fun requests(loader: ImageLoader, mirrorUrl: String, bundledCat: ByteArray, token: String, userId: String) {
    val request = ImageRequest("https://images.example.com/cat.jpg") {
        preview("https://images.example.com/cat-small.jpg")
        alternatives(mirrorUrl, bundledCat)
        size(400, 300)
        transform(Blur(radius = 20))
        header("Authorization", token, sensitive = true)
        cacheRule(CacheRule.AtLeast(1.days))
        account(userId)
        this[Page] = 2
    }
    val square = request.copy { size(200, 200) }

    loader.load(request).collect { event ->
        when (event) {
            is ImageEvent.Progress -> println("${event.received} of ${event.total}")
            is ImageEvent.Preview -> show(event.image)
            is ImageEvent.Success -> show(event.image)
            is ImageEvent.Failure -> println(event.error)
        }
    }
    val result = loader.execute(square)
    println(result.trace)
    val answer = when (val there = loader.peek(request)) {
        is MemoryAnswer.Ready -> there.image
        is MemoryAnswer.Preview -> there.image
        MemoryAnswer.None -> null
    }
    loader.prefetch(request, to = CacheLevel.Disk)
    loader.download(request).readBytes()
    loader.clear(userId)
    loader.memory.sizes(request)
    loader.store?.pin(request)
    loader.store?.remove { it.host == "old.example.com" }
}
private fun show(image: LoadedImage) = Unit

// ---- 6, 7, 8, 9, 18: settings
private fun settings(ourHosts: Set<String>, myCipher: StoreCipher) = ImageLoader {
    memory { windows = 3f; maxBytes = 64.MB }
    store { maxBytes = 500.MB; derived = DerivedCopies.Auto; wrap(myCipher) }
    network { onMetered = Metered.PreviewOnly; publicHostsOnly = true }
    cacheRule("cdn.example.com", CacheRule.Forever)
    cacheRule("api.example.com", CacheRule.AtLeast(1.hours))
    responsive("images.example.com") { url, size -> "$url?w=${size.widthStep}&q=80" }
    ignoreQuery(*SignedUrls.S3)
    decoders { prefer(ImageKodecEngine, ImageFormat.WebP) }
    memorySafe { source -> source.host !in ourHosts }
    svg()
    discover = false
}

// ---- 10.3
@Composable private fun Animation(url: String, button: @Composable (onClick: () -> Unit) -> Unit) {
    val playback = rememberPlayback()
    KiteImage(url, "Fireworks", playback = playback)
    IconButton(onClick = { playback.isPlaying = !playback.isPlaying }) { button { } }
}

// ---- 11.1
@Composable private fun Looks(user: User) {
    KiteImage(
        user.avatarUrl, user.name,
        look = Look {
            shape = CircleShape
            border(2.dp, Color.White)
            focus = FocalPoint(0.5f, 0.3f)
            blur = 0.dp
            overlay(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
            colorFilter = ColorFilter.tint(Color.White)
        },
    )
}

// ---- 11.2
private class Watermark(private val logo: PixelBuffer) : ImageTransform() {
    override val key = "watermark/3"
    override fun PixelScope.transform() {
        surface.drawPixels(logo, left = width - logo.width - 16, top = height - logo.height - 16, alpha = 0.6)
    }
}

// ---- 11.3
private suspend fun colours(loader: ImageLoader, request: ImageRequest) {
    val result = loader.execute(request.analyze(Palette))
    val colors = result[Palette]
    println(colors?.dominant)
    val hash: ByteArray? = loader.execute(request.analyze(ThumbHash))[ThumbHash]
}

// ---- 11.4
@Composable private fun Initials(user: User, letters: KitePath) {
    val blue = Paint.Solid(KiteColor(0.13, 0.38, 0.75))
    val white = Paint.Solid(KiteColor(1.0, 1.0, 1.0))
    val circle = KitePath.Builder().apply { arc(48.0, 48.0, 48.0, 0.0, 360.0); close() }.build()
    val initials = DrawnImage(key = "initials/AB/blue") {
        fill(circle, blue)
        fill(letters, white)
    }
    KiteImage(user.avatarUrl, user.name, alternative = initials)
}

// ---- 11.5
private class Finished(val image: LoadedImage)
private suspend fun files(loader: ImageLoader, result: Finished, pickedPhoto: ByteArray) {
    val jpeg: ByteArray = result.image.encode(ImageFormat.Jpeg, quality = 85)
    val upload = loader.transcode(pickedPhoto) {
        maxSize(2048, 2048)
        maxBytes = 1.MB
        format = ImageFormat.WebP
        metadata = KeepMetadata.OrientationOnly
    }
}

// ---- 12
private fun documents(invoice: String, clip: String, song: String): List<ImageSource> = listOf(
    ImageSource.Url(invoice).page(0),
    ImageSource.Url(clip).frame(at = 3.seconds),
    ImageSource.File(song).coverArt(),
)
private fun icon(url: String, primary: Color) = ImageRequest(url) {
    svg { color = primary.toArgb(); css(".accent { fill: #fc0 }") }
}

// ---- 13.1
private class Theme(val photoLook: Look)
@Composable private fun Everything(photo: Photo, BrokenImage: ImageVector, theme: Theme) {
    val photoState = rememberImageState()
    KiteImage(
        model = photo.url,
        contentDescription = photo.title,
        modifier = Modifier.fillMaxWidth(),
        state = photoState,
        contentScale = ContentScale.Crop,
        look = theme.photoLook,
        expectedAspectRatio = photo.width / photo.height.toFloat(),
        placeholder = Placeholder.Shimmer,
        alternative = photo.mirrorUrl,
        error = Placeholder.Icon(BrokenImage),
        transition = ImageTransition.Crossfade(),
    )
    photoState.reload()
}
@Composable private fun AppTheme(broken: ImageVector, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalImageDefaults provides ImageDefaults(Placeholder.Shimmer, Placeholder.Icon(broken))) { content() }
}

// ---- 13.4
@Composable private fun Phases(photo: Photo) {
    KiteImage(photo.url, photo.title) { phase ->
        when (phase) {
            is ImagePhase.Loading -> CircularProgressIndicator({ phase.progress ?: 0f })
            is ImagePhase.Failed -> TextButton(onClick = phase.retry) { Text("Try again") }
            else -> Unit
        }
    }
}

// ---- 13.5
@Composable private fun State(url: String) {
    val state = rememberImageState()
    KiteImage(url, "Map", state = state)
    when (val phase = state.phase) {
        ImagePhase.Waiting -> Unit
        is ImagePhase.Loading -> println("${phase.progress} ${phase.preview}")
        is ImagePhase.Showing -> println(phase.image.info.format)
        is ImagePhase.Failed -> phase.retry()
    }
    println("${state.image?.width} ${state.trace?.origin}")
    state.reload()
}

// ---- 13.7
@Composable private fun Transitions(url: String) {
    KiteImage(url, null, transition = ImageTransition.Crossfade(200.milliseconds, FastOutSlowInEasing))
    KiteImage(url, null, transition = ImageTransition { progress, old, new -> if (progress < 0.5f) old?.invoke(this) else new() })
}

// ---- 13.8, 13.11
@Composable private fun Lists(photos: List<Photo>) {
    val listState = rememberLazyListState()
    PreloadImages(listState, photos, ahead = 12) { it.url }
    rememberKiteImagePainter(photos.first().url, IntSize(200, 200))
}

// ---- 15
@Composable private fun Zoom(scan: Photo) {
    ZoomableKiteImage(
        model = scan.url,
        contentDescription = "Floor plan",
        state = rememberZoomState(maxZoom = 8f),
    )
}

// ---- 16
@Composable private fun Debug(App: @Composable () -> Unit) {
    CompositionLocalProvider(LocalImageDebug provides ImageDebug.Overlay) { App() }
}

// ---- 17
private suspend fun tests() {
    val loader = FakeImageLoader {
        on("https://example.com/a.jpg") returns solid(0xFFFF0000, 100, 50)
        on { it.host == "slow.example.com" } returns pending()
        otherwise fails ImageError.Offline()
    }
    loader.awaitIdle()
    loader.advanceBy(500.milliseconds)
}
