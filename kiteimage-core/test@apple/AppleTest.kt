package io.github.yuroyami.kiteimage

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSFileManager

class AppleTest {
    private val folder = generateSequence(NSFileManager.defaultManager.currentDirectoryPath) { it.substringBeforeLast('/', "").ifEmpty { null } }
        .map { "$it/test-images" }.firstOrNull { NSFileManager.defaultManager.fileExistsAtPath(it) }
    private val loader = ImageLoader { store { off() } }

    private suspend fun load(name: String, block: ImageRequestBuilder.() -> Unit = {}): LoadedImage {
        val result = loader.execute(ImageRequest(ImageSource.File("$folder/$name"), block))
        assertEquals("ImageIO", result.trace.decoder, "$name: ${result.error}")
        return assertNotNull(result.image)
    }

    @Test fun the_system_reads_common_formats() = runBlocking {
        if (folder == null) return@runBlocking
        for (name in listOf("o6.jpg", "p3.png", "cmyk.jpg", "stripes.png", "o6.webp", "photo.heic")) load(name)
        val small = load("photo.heic") { size(48, 48); exactSize() }
        assertEquals(48 to 32, small.width to small.height)
    }

    @Test fun a_turned_photo_is_upright() = runBlocking {
        if (folder == null) return@runBlocking
        val upright = (load("upright.png") as RasterImage).toPixels()
        for (name in listOf("o6.jpg", "o6.webp")) {
            val turned = (load(name) as RasterImage).toPixels()
            assertEquals(48 to 64, turned.width to turned.height)
            var sum = 0L
            for (y in 0 until 64) for (x in 0 until 48) sum += abs((upright.argbAt(x, y) and 0xFF) - (turned.argbAt(x, y) and 0xFF))
            assertTrue(sum / (64.0 * 48) < 12, "$name: mean difference ${sum / (64.0 * 48)}")
        }
    }
}
