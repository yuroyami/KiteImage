package io.github.yuroyami.kiteimage.heic

import io.github.yuroyami.kiteimage.ImageFormat
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.ImageRequest
import io.github.yuroyami.kiteimage.executeBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class HeicTest {
    @Test fun an_iphone_photo_loads_without_any_setup() {
        val file = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "test-images/photo.heic") }.first { it.exists() }
        val result = ImageLoader { store { off() } }.executeBlocking(ImageRequest(file) { size(48, 48) })
        val image = result.image ?: throw result.error!!
        assertEquals(48 to 32, image.width to image.height)
        assertEquals(ImageFormat.Heic, image.info.format)
    }
}
