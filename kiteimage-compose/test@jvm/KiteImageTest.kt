package io.github.yuroyami.kiteimage.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import io.github.yuroyami.kiteimage.ImageEvent
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.ImageRequest
import io.github.yuroyami.kiteimage.ImageSource
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.PixelSize
import io.github.yuroyami.kiteimage.WhenModelChanges
import io.github.yuroyami.kiteimage.Playback
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class KiteImageTest {
    @get:Rule val rule = createComposeRule()

    private val loader = ImageLoader { store { off() } }
    private val red = 0xFFE02020.toInt()
    private val blue = 0xFF2040E0.toInt()

    private fun png(width: Int, height: Int, colour: (x: Int, y: Int) -> Int): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until height) for (x in 0 until width) image.setRGB(x, y, colour(x, y))
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private fun source(key: String, colour: Int, width: Int = 200, height: Int = 100, gate: CompletableDeferred<Unit>? = null, reads: MutableList<String>? = null) =
        ImageSource.Bytes(key) { reads?.add(key); gate?.await(); png(width, height) { _, _ -> colour } }

    private fun pixel(tag: String, x: Float = 0.5f, y: Float = 0.5f): Color =
        rule.onNodeWithTag(tag).captureToImage().toPixelMap().let { it[((it.width - 1) * x).toInt(), ((it.height - 1) * y).toInt()] }

    private fun assertColour(expected: Int, actual: Color, tolerance: Float = 0.03f) {
        val e = Color(expected)
        assertTrue("expected $e, but was $actual", abs(e.red - actual.red) < tolerance && abs(e.green - actual.green) < tolerance && abs(e.blue - actual.blue) < tolerance)
    }

    private fun ImageState.awaitPicture() = rule.waitUntil(10_000) { phase is ImagePhase.Showing || phase is ImagePhase.Failed }

    @Test fun a_picture_is_drawn_and_decoded_in_the_size_of_its_place() {
        val state = ImageState()
        rule.setContent { KiteImage(source("a", red, 1000, 1000), "A red square", Modifier.size(50.dp).testTag("i"), state, loader = loader) }
        state.awaitPicture()
        rule.waitForIdle()
        assertColour(red, pixel("i"))
        assertEquals(50, state.image!!.width)
        rule.onNodeWithTag("i").assertContentDescriptionEquals("A red square")
    }

    @Test fun a_picture_in_memory_is_there_in_the_first_frame() {
        val model = source("a", red)
        runBlocking { loader.image(ImageRequest(model) { size(100, 100) }) }
        rule.mainClock.autoAdvance = false
        rule.setContent { KiteImage(model, null, Modifier.size(100.dp, 50.dp).testTag("i"), placeholder = Placeholder.Color(Color.Green), loader = loader) }
        assertColour(red, pixel("i"))
    }

    @Test fun an_open_side_follows_the_shape_of_the_picture() {
        val state = ImageState()
        rule.setContent { Column(Modifier.width(300.dp)) { KiteImage(source("a", red, 800, 400), null, Modifier.fillMaxWidth().testTag("i"), state, loader = loader) } }
        state.awaitPicture()
        rule.waitForIdle()
        val bounds = rule.onNodeWithTag("i").getUnclippedBoundsInRoot()
        assertEquals(150f, (bounds.bottom - bounds.top).value, 0.5f)
        assertEquals(300, state.image!!.width)
    }

    @Test fun the_place_is_reserved_before_the_picture_is_there() {
        rule.setContent { Column(Modifier.width(300.dp)) { KiteImage(source("a", red, gate = CompletableDeferred()), null, Modifier.fillMaxWidth().testTag("i"), expectedAspectRatio = 1.5f, loader = loader) } }
        val bounds = rule.onNodeWithTag("i").getUnclippedBoundsInRoot()
        assertEquals(200f, (bounds.bottom - bounds.top).value, 0.5f)
    }

    @Test fun a_new_lambda_or_an_equal_model_does_not_load_again() {
        val reads = CopyOnWriteArrayList<String>()
        var count by mutableStateOf(0)
        var events = 0
        val state = ImageState()
        rule.setContent { val now = count; KiteImage(source("a", red, reads = reads), null, Modifier.size(50.dp), state, onEvent = { if (it is ImageEvent.Success) events += 1 + now * 0 }, loader = loader) }
        state.awaitPicture()
        repeat(5) { count++; rule.waitForIdle() }
        assertEquals(1, reads.size)
        assertEquals(1, events)
    }

    @Test fun a_crossfade_does_not_let_the_background_shine_through() {
        var model by mutableStateOf(source("red", red, 100, 100))
        val state = ImageState()
        rule.setContent {
            Box(Modifier.background(Color.White).testTag("i")) {
                KiteImage(model, null, Modifier.size(100.dp), state, transition = ImageTransition.Crossfade(400.milliseconds), whenModelChanges = WhenModelChanges.KeepOld, loader = loader)
            }
        }
        state.awaitPicture()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        model = source("blue", blue, 100, 100)
        val seen = mutableListOf<Color>()
        val end = System.nanoTime() + 5_000_000_000
        while (System.nanoTime() < end && (seen.isEmpty() || abs(seen.last().blue - Color(blue).blue) > 0.01f)) {
            rule.mainClock.advanceTimeByFrame()
            rule.runOnIdle {}
            seen += pixel("i")
            Thread.sleep(2)
        }
        // A white background would raise the green part, which is low in both pictures.
        assertTrue(seen.joinToString { "%.2f/%.2f/%.2f".format(it.red, it.green, it.blue) }, seen.all { it.green < 0.3f })
        assertTrue("no frame between the two", seen.any { it.red in 0.3f..0.75f && it.blue in 0.25f..0.75f })
        assertColour(blue, seen.last())
    }

    @Test fun an_item_that_was_scrolled_away_while_it_loaded_comes_back() {
        val gate = CompletableDeferred<Unit>()
        val list = LazyListState()
        val state = ImageState()
        rule.setContent {
            LazyColumn(Modifier.size(100.dp), list) {
                items(50) { i -> if (i == 0) KiteImage(source("a", red, gate = gate), null, Modifier.size(100.dp).testTag("i"), state, loader = loader) else Box(Modifier.size(100.dp)) }
            }
        }
        rule.runOnIdle { runBlocking { list.scrollToItem(40) } }
        rule.waitForIdle()
        gate.complete(Unit)
        rule.runOnIdle { runBlocking { list.scrollToItem(0) } }
        state.awaitPicture()
        rule.waitForIdle()
        assertColour(red, pixel("i"))
    }

    @Test fun an_error_shows_its_content_and_can_be_retried() {
        var isBroken = true
        val state = ImageState()
        rule.setContent {
            KiteImage(ImageSource.Bytes("a") { if (isBroken) throw IllegalStateException("broken") else png(10, 10) { _, _ -> blue } }, null, Modifier.size(80.dp).testTag("i"), state, loader = loader) { phase ->
                if (phase is ImagePhase.Failed) BasicText("Try again")
            }
        }
        state.awaitPicture()
        rule.onNodeWithText("Try again").assertExists()
        isBroken = false
        rule.runOnIdle { (state.phase as ImagePhase.Failed).retry() }
        rule.waitUntil(10_000) { state.phase is ImagePhase.Showing }
        rule.waitForIdle()
        rule.onNodeWithText("Try again").assertDoesNotExist()
        assertColour(blue, pixel("i"))
    }

    @Test fun a_missing_model_keeps_the_placeholder_and_an_alternative_replaces_an_error() {
        val state = ImageState()
        rule.setContent {
            Column {
                KiteImage(null, null, Modifier.size(20.dp).testTag("none"), placeholder = Placeholder.Color(Color(blue)), loader = loader)
                KiteImage(ImageSource.Bytes("broken") { error("x") }, null, Modifier.size(20.dp).testTag("i"), state, alternative = source("a", red), loader = loader)
            }
        }
        state.awaitPicture()
        rule.waitForIdle()
        assertColour(blue, pixel("none"))
        assertColour(red, pixel("i"))
    }

    @Test fun crop_keeps_the_focus_in_view() {
        val halves = ImageSource.Bytes("halves") { png(400, 100) { x, _ -> if (x < 200) red else blue } }
        val left = ImageState()
        val right = ImageState()
        rule.setContent {
            Column {
                KiteImage(halves, null, Modifier.size(50.dp).testTag("l"), left, contentScale = ContentScale.Crop, look = Look { focus = FocalPoint(0f, 0.5f) }, loader = loader)
                KiteImage(halves, null, Modifier.size(50.dp).testTag("r"), right, contentScale = ContentScale.Crop, look = Look { focus = FocalPoint(1f, 0.5f) }, loader = loader)
            }
        }
        left.awaitPicture(); right.awaitPicture()
        rule.waitForIdle()
        assertColour(red, pixel("l", 0.9f)); assertColour(blue, pixel("r", 0.1f))
        assertEquals(PixelSize(200, 50), left.image!!.let { PixelSize(it.width, it.height) })
    }

    @Test fun a_place_that_grows_gets_a_sharper_picture_without_an_empty_frame() {
        var size by mutableStateOf(40.dp)
        val state = ImageState()
        val shown = CopyOnWriteArrayList<LoadedImage?>()
        rule.setContent { KiteImage(source("a", red, 1000, 1000), null, Modifier.size(size).testTag("i"), state, loader = loader); shown += state.image }
        state.awaitPicture()
        size = 300.dp
        rule.waitUntil(10_000) { state.image?.width == 300 }
        assertTrue(shown.dropWhile { it == null }.none { it == null })
    }

    @Test fun an_animation_shows_the_frame_of_its_playback() {
        val folder = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "test-images") }.first { it.exists() }
        val state = ImageState()
        val playback = Playback()
        rule.setContent { KiteImage(File(folder, "anim.gif"), null, Modifier.size(80.dp, 60.dp).testTag("i"), state, playback = playback, loader = loader) }
        state.awaitPicture()
        rule.waitForIdle()
        fun frame() = rule.onNodeWithTag("i").captureToImage().toPixelMap().buffer.toList()
        val first = frame()
        rule.runOnIdle { playback.tick(1.seconds); playback.tick(1.seconds + 450.milliseconds) }
        rule.waitForIdle()
        assertEquals(2, playback.frame)
        assertTrue("the frame changed, but not the screen", frame() != first)
        rule.runOnIdle { playback.seekTo(0) }
        rule.waitForIdle()
        assertEquals(first, frame())
    }

    @Test fun a_painter_loads_too_and_a_picture_becomes_a_bitmap() {
        val state = ImageState()
        rule.setContent {
            androidx.compose.foundation.Image(rememberKiteImagePainter(source("a", red), androidx.compose.ui.unit.IntSize(50, 50), state, loader = loader), null, Modifier.size(50.dp).testTag("i"))
        }
        state.awaitPicture()
        rule.waitForIdle()
        assertColour(red, pixel("i"))
        assertEquals(50, runBlocking { state.image!!.toImageBitmap() }.width)
    }

    @Test fun nothing_is_loaded_for_a_place_without_a_size() {
        val reads = CopyOnWriteArrayList<String>()
        rule.setContent { KiteImage(source("a", red, reads = reads), null, Modifier.height(0.dp), loader = loader) }
        rule.waitForIdle()
        assertTrue(reads.isEmpty())
    }
}
