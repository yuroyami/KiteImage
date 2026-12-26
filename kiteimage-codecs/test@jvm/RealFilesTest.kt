package io.github.yuroyami.kiteimage.codecs

import io.github.yuroyami.kiteimage.AnimatedImage
import io.github.yuroyami.kiteimage.ImageError
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.ImageRequest
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.RasterImage
import io.github.yuroyami.kiteimage.executeBlocking
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class RealFilesTest {
    // The engine registers itself, so nothing is set up here.
    private val loader = ImageLoader { store { off() } }
    private val folder = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "test-images") }.first { it.exists() }

    private fun load(name: String, block: io.github.yuroyami.kiteimage.ImageRequestBuilder.() -> Unit = {}) =
        loader.executeBlocking(ImageRequest(File(folder, name)) { size(64, 64); block() })

    @Test fun every_format_loads() {
        for (name in listOf("o6.jpg", "p3.png", "cmyk.jpg", "stripes.png", "thin.png", "o6.webp", "fmt.bmp", "fmt.jp2", "fmt.tiff", "anim.gif", "anim.webp", "still.avif")) {
            val result = load(name)
            assertNotNull(result.image, "$name: ${result.error}")
            assertEquals("ImageKodec", result.trace.decoder)
        }
    }

    @Test fun a_turned_photo_is_upright() = runBlocking {
        suspend fun pixels(image: LoadedImage?) = (image as RasterImage).toPixels()
        val upright = pixels(load("upright.png").image)
        for (name in listOf("o6.jpg", "o6.webp")) {
            val turned = pixels(load(name).image)
            assertEquals(48 to 64, turned.width to turned.height)
            var sum = 0L
            for (y in 0 until 64) for (x in 0 until 48) for (shift in listOf(0, 8, 16)) sum += abs((upright.argbAt(x, y) shr shift and 0xFF) - (turned.argbAt(x, y) shr shift and 0xFF))
            assertTrue(sum / (64.0 * 48 * 3) < 12, "$name: mean difference ${sum / (64.0 * 48 * 3)}")
        }
    }

    @Test fun a_cut_file_is_an_error_unless_it_is_allowed() {
        assertIs<ImageError.Corrupt>(load("half.jpg").error)
        assertIs<ImageError.Corrupt>(load("half.png").error)
        assertNotNull(load("half.jpg") { allowPartial() }.image)
    }

    @Test fun an_animation_plays_or_stands_still() {
        for (name in listOf("anim.gif", "anim.webp")) assertEquals(5, assertIs<AnimatedImage>(load(name).image, name).frameCount)
        val playing = assertIs<AnimatedImage>(load("anim.png").image)
        assertEquals(5, playing.frameCount)
        assertEquals(1000, playing.duration.inWholeMilliseconds)
        assertIs<RasterImage>(load("anim.png") { animated(false) }.image)
        val small = ImageLoader { store { off() }; memory { maxAnimationBytes = 4000L * playing.frameCount } }
        val shrunk = assertIs<AnimatedImage>(small.executeBlocking(ImageRequest(File(folder, "anim.png")) { size(64, 64) }).image)
        assertTrue(shrunk.byteSize <= 4000L * playing.frameCount && shrunk.width < playing.width, "${shrunk.width}")
    }
}
