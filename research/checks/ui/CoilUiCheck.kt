@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class, coil3.annotation.ExperimentalCoilApi::class)

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size as GeoSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import coil3.ColorImage
import coil3.Extras
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.decode.DataSource
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.crossfade
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

private val Token = Extras.Key(default = "none")

private fun request(data: String, block: ImageRequest.Builder.() -> Unit = {}) =
    ImageRequest.Builder(PlatformContext.INSTANCE).data(data).apply(block).build()

class CoilUiCheck {
    @get:Rule val rule = createComposeRule()

    /** B1: an item with its own size, whose load was cancelled by scrolling, and which comes back. */
    private fun listItem(explicitSize: Boolean): Pair<Int, String> {
        val starts = CopyOnWriteArrayList<String>()
        var cancelled = 0
        var finished = 0
        val gate = CompletableDeferred<Unit>()
        val loader = ImageLoader.Builder(PlatformContext.INSTANCE)
            .memoryCache(null).diskCache(null)
            .components {
                add(coil3.intercept.Interceptor { chain ->
                    starts += chain.request.data.toString()
                    try { gate.await() } catch (e: kotlinx.coroutines.CancellationException) { cancelled++; throw e }
                    finished++
                    SuccessResult(ColorImage(0xFFFF0000.toInt(), 100, 100), chain.request, DataSource.MEMORY)
                })
            }.build()
        val list = LazyListState()
        rule.setContent {
            LazyColumn(Modifier.size(200.dp), state = list) {
                items((0 until 60).toList()) { index ->
                    Box(Modifier.fillMaxWidth().height(100.dp)) {
                        if (index == 0) {
                            AsyncImage(
                                model = request("first") { if (explicitSize) size(100, 100) },
                                contentDescription = null, imageLoader = loader, modifier = Modifier.size(100.dp).testTag("first"),
                            )
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        val before = starts.size
        rule.runOnIdle { runBlocking { list.scrollToItem(4) } }
        rule.waitForIdle()
        rule.runOnIdle { runBlocking { list.scrollToItem(0) } }
        rule.waitForIdle()
        val after = starts.size
        gate.complete(Unit)                       // the network answers now
        repeat(10) { rule.mainClock.advanceTimeBy(100); Thread.sleep(30); rule.waitForIdle() }
        val shot = rule.onNodeWithTag("first").captureToImage().toPixelMap()
        val red = (0 until shot.width).count { shot[it, shot.height / 2].red > 0.9f && shot[it, shot.height / 2].green < 0.1f }
        return before to "starts before scrolling: $before, cancelled: $cancelled, starts after coming back: $after, finished: $finished, red pixels in the middle row: $red of ${shot.width}"
    }

    @Test fun b1_explicit_size() = println("RESULT B1 with .size(100, 100): " + listItem(true).second)
    @Test fun b1_normal() = println("RESULT B1 without a size (control): " + listItem(false).second)

    /** B2: the first request fails with an old token, the app then passes a request with a new token. */
    @Test fun b2_new_token_is_ignored() {
        val tokens = CopyOnWriteArrayList<String>()
        val loader = ImageLoader.Builder(PlatformContext.INSTANCE).components {
            add(coil3.intercept.Interceptor { chain ->
                val token = chain.request.extras[Token] ?: "none"
                tokens += token
                if (token == "new") SuccessResult(ColorImage(0xFF00FF00.toInt(), 100, 100), chain.request, DataSource.NETWORK)
                else ErrorResult(null, chain.request, IllegalStateException("401"))
            })
        }.build()
        var token by mutableStateOf("old")
        rule.setContent {
            AsyncImage(
                model = request("photo") { extras[Token] = token },
                contentDescription = null, imageLoader = loader, modifier = Modifier.size(100.dp),
            )
        }
        rule.waitForIdle()
        token = "new"
        rule.waitForIdle()
        println("RESULT B2: tokens that reached the loader: $tokens")
    }

    /** B4: crossfade, a colour as placeholder, only the width is given, inside a vertical list. */
    private fun fadeHeight(placeholder: Painter?, crossfade: Boolean): String {
        val gate = CompletableDeferred<Unit>()
        val loader = ImageLoader.Builder(PlatformContext.INSTANCE).crossfade(crossfade).components {
            add(coil3.intercept.Interceptor { chain ->
                gate.await()
                SuccessResult(ColorImage(0xFFFF0000.toInt(), 1080, 607), chain.request, DataSource.NETWORK)
            })
        }.build()
        var state = "?"
        rule.setContent {
            LazyColumn(Modifier.size(300.dp, 600.dp)) {
                item {
                    AsyncImage(
                        model = "photo", contentDescription = null, imageLoader = loader,
                        modifier = Modifier.fillMaxWidth().testTag("image"), placeholder = placeholder,
                        onSuccess = { state = "success" }, onLoading = { state = "loading" }, onError = { state = "error ${it.result.throwable}" },
                    )
                }
            }
        }
        rule.waitForIdle()
        gate.complete(Unit)
        repeat(20) { rule.mainClock.advanceTimeBy(100); Thread.sleep(40); rule.waitForIdle() }
        val b = rule.onNodeWithTag("image").getUnclippedBoundsInRoot()
        return "state $state, height ${(b.bottom - b.top)} for a width of ${(b.right - b.left)} (right would be 168.6 dp)"
    }

    @Test fun b4_colour_placeholder_with_fade() = println("RESULT B4 ColorPainter + crossfade: " + fadeHeight(ColorPainter(Color.Gray), true))
    @Test fun b4_control_without_fade() = println("RESULT B4 ColorPainter, no crossfade (control): " + fadeHeight(ColorPainter(Color.Gray), false))
    @Test fun b4_control_without_placeholder() = println("RESULT B4 crossfade, no placeholder (control): " + fadeHeight(null, true))

    /** B5: a square placeholder that is larger than the picture. */
    @Test fun b5_large_square_placeholder() = println("RESULT B5 2000 x 2000 placeholder + crossfade: " + fadeHeight(object : Painter() {
        override val intrinsicSize = GeoSize(2000f, 2000f)
        override fun DrawScope.onDraw() = drawRect(Color.Gray)
    }, true))

    /** B16: a reload that fails. */
    @Test fun b16_failed_reload() {
        var fail = false
        val loader = ImageLoader.Builder(PlatformContext.INSTANCE).components {
            add(coil3.intercept.Interceptor { chain ->
                if (fail) ErrorResult(null, chain.request, IllegalStateException("offline"))
                else SuccessResult(ColorImage(0xFF00FF00.toInt(), 100, 100), chain.request, DataSource.NETWORK)
            })
        }.build()
        lateinit var painter: AsyncImagePainter
        rule.setContent {
            painter = rememberAsyncImagePainter(request("photo") { size(100, 100) }, loader)
            androidx.compose.foundation.Image(painter, null, Modifier.size(100.dp))
        }
        rule.waitForIdle()
        val first = painter.state.value
        fail = true
        rule.runOnIdle { painter.restart() }
        rule.waitForIdle()
        println("RESULT B16: before ${first::class.simpleName} with painter ${first.painter != null}, after a failed restart ${painter.state.value::class.simpleName} with painter ${painter.state.value.painter != null}")
    }
}
