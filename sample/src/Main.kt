package io.github.yuroyami.kiteimage.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.singleWindowApplication
import io.github.yuroyami.kiteimage.Blur
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.ImageRequest
import io.github.yuroyami.kiteimage.WhenModelChanges
import io.github.yuroyami.kiteimage.compose.ImagePhase
import io.github.yuroyami.kiteimage.compose.KiteImage
import io.github.yuroyami.kiteimage.compose.LocalImageDebug
import io.github.yuroyami.kiteimage.compose.Look
import io.github.yuroyami.kiteimage.compose.Placeholder
import io.github.yuroyami.kiteimage.compose.PreloadImages
import io.github.yuroyami.kiteimage.compose.rememberImageState
import io.github.yuroyami.kiteimage.compose.rememberPlayback
import java.io.File

/** A photo of picsum.photos, a free service with sample photos. */
data class Photo(val id: Int, val width: Int, val height: Int) {
    val small get() = "https://picsum.photos/id/$id/${width / 4}/${height / 4}"
    val large get() = "https://picsum.photos/id/$id/$width/$height"
}

private val photos = (10..69).map { Photo(it, 1600, listOf(1000, 1600, 2000, 1200)[it % 4]) }
private val samples = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "test-images") }.firstOrNull { it.exists() } ?: File("test-images")

fun main() {
    ImageLoader.configure { store { appName = "kiteimage-sample" } }
    singleWindowApplication(state = WindowState(size = DpSize(1100.dp, 800.dp)), title = "KiteImage") { App() }
}

@Composable
fun App(start: Int = 0) {
    MaterialTheme {
        var tab by remember { mutableStateOf(start) }
        var isDebug by remember { mutableStateOf(false) }
        Surface {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    for ((index, title) in listOf("Photos", "Animations", "Looks", "Errors").withIndex()) TextButton({ tab = index }) { Text(title) }
                    Checkbox(isDebug, { isDebug = it })
                    Text("Show where each picture came from")
                }
                CompositionLocalProvider(LocalImageDebug provides isDebug) {
                    when (tab) { 0 -> Photos(); 1 -> Animations(); 2 -> Looks(); else -> Errors() }
                }
            }
        }
    }
}

@Composable
private fun Photos() {
    var opened by remember { mutableStateOf<Photo?>(null) }
    val list = rememberLazyStaggeredGridState()
    PreloadImages(list, photos) { it.small }
    Box {
        LazyVerticalStaggeredGrid(StaggeredGridCells.Adaptive(220.dp), state = list, contentPadding = PaddingValues(8.dp), verticalItemSpacing = 8.dp, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(photos, key = { it.id }) { photo ->
                KiteImage(
                    photo.small, "Photo ${photo.id}", Modifier.fillMaxWidth().clickable { opened = photo },
                    contentScale = ContentScale.FillWidth, expectedAspectRatio = photo.width.toFloat() / photo.height,
                    placeholder = Placeholder.Shimmer, look = Look { shape = RoundedCornerShape(12.dp) },
                )
            }
        }
        // The small picture stays until the large one is there.
        opened?.let { photo ->
            KiteImage(
                ImageRequest(photo.large) { preview(photo.small) }, "Photo ${photo.id}",
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.85f)).clickable { opened = null }.padding(24.dp),
                whenModelChanges = WhenModelChanges.KeepOld,
            )
        }
    }
}

@Composable
private fun Animations() {
    val playback = rememberPlayback()
    val position by playback.state.collectAsState()
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (name in listOf("anim.gif", "anim.webp", "anim.png")) KiteImage(File(samples, name), name, Modifier.size(200.dp, 150.dp), playback = playback)
        }
        Text("GIF, WebP and PNG. Frame ${position.frame + 1}")
        Button({ playback.isPlaying = !playback.isPlaying }) { Text(if (position.isPlaying) "Stop" else "Play") }
    }
}

@Composable
private fun Looks() {
    val photo = photos[12].small
    Row(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp)) {
        KiteImage(photo, null, Modifier.size(180.dp), contentScale = ContentScale.Crop, look = Look { shape = CircleShape; border(4.dp, Color(0xFF2F6FDE)) })
        KiteImage(photo, null, Modifier.size(180.dp), contentScale = ContentScale.Crop, look = Look { shape = RoundedCornerShape(24.dp); blur = 8.dp })
        KiteImage(ImageRequest(photo) { transform(Blur(12)) }, null, Modifier.size(180.dp), contentScale = ContentScale.Crop)
        KiteImage(File(samples, "o6.jpg"), "Turned by its EXIF tag", Modifier.size(180.dp))
        KiteImage(File(samples, "still.avif"), "AVIF", Modifier.size(180.dp))
    }
}

@Composable
private fun Errors() {
    Row(Modifier.padding(16.dp), Arrangement.spacedBy(16.dp)) {
        for (model in listOf("https://picsum.photos/id/99999/400", "https://nowhere.invalid/a.png", File("missing.png"))) {
            val state = rememberImageState()
            KiteImage(model, null, Modifier.size(280.dp).background(Color(0x11000000), RoundedCornerShape(12.dp)), state) { phase ->
                when (phase) {
                    is ImagePhase.Loading -> LinearProgressIndicator({ phase.progress ?: 0f })
                    is ImagePhase.Failed -> Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(phase.error.message.orEmpty(), style = MaterialTheme.typography.bodySmall)
                        Button(phase.retry) { Text("Try again") }
                    }
                    else -> Unit
                }
            }
        }
        KiteImage("https://nowhere.invalid/b.png", null, Modifier.size(280.dp), alternative = File(samples, "photo.heic"), contentScale = ContentScale.Crop)
    }
}
