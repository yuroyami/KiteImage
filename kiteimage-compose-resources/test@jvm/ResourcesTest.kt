package io.github.yuroyami.kiteimage.compose.resources

import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.ImageRequest
import io.github.yuroyami.kiteimage.executeBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.InternalResourceApi
import org.jetbrains.compose.resources.ResourceItem

class ResourcesTest {
    @OptIn(InternalResourceApi::class)
    @Test fun a_drawable_loads_without_setup_and_stays_in_memory() {
        val loader = ImageLoader { store { off() } }
        val drawable = DrawableResource("drawable:photo", setOf(ResourceItem(setOf(), "photo.png", -1, -1)))
        val result = loader.executeBlocking(ImageRequest(drawable))
        assertEquals(48 to 64, (result.image ?: throw result.error!!).let { it.width to it.height })
        loader.executeBlocking(ImageRequest(drawable))
        assertEquals(1, loader.stats.memoryHits)
    }
}
