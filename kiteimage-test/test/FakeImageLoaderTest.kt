package io.github.yuroyami.kiteimage.test

import io.github.yuroyami.kiteimage.ImageError
import io.github.yuroyami.kiteimage.ImageEvent
import io.github.yuroyami.kiteimage.MemoryAnswer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class FakeImageLoaderTest {
    @Test fun each_rule_gives_its_answer() = runTest {
        val loader = FakeImageLoader {
            on("cat") returns solid(0xFF3366FF, 40, 30)
            on("slow").staysLoading()
            otherwise fails ImageError.NetworkDisabled()
        }
        assertEquals(40, loader.image("cat").width)
        assertIs<MemoryAnswer.Ready>(loader.peek("cat"))
        assertIs<ImageError.NetworkDisabled>(loader.execute("dog").error)
        val events = mutableListOf<ImageEvent>()
        assertTrue(loader.enqueue("slow") { events += it }.isActive)
        assertTrue(events.isEmpty())
        assertEquals(listOf<Any?>("cat", "dog", "slow"), loader.requests)
    }
}
