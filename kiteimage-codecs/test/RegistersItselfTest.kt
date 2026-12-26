package io.github.yuroyami.kiteimage.codecs

import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.ImageRequest
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.test.runTest

class RegistersItselfTest {
    @Test fun a_loader_uses_the_module_without_setup() = runTest {
        // `memorySafe` allows nothing but this module.
        val loader = ImageLoader { store { off() }; memorySafe() }
        val result = loader.execute(ImageRequest(Base64.decode("R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7")))
        assertNotNull(result.image, result.error.toString())
        assertEquals("ImageKodec", result.trace.decoder)
    }
}
