@file:JvmName("KiteImageBlocking")

package io.github.yuroyami.kiteimage

import kotlinx.coroutines.runBlocking

/** For Java and for scripts. It blocks the thread, so do not call it on the main thread. */
public fun ImageLoader.executeBlocking(model: Any?): ImageResult = runBlocking { execute(model) }
