@file:OptIn(ExperimentalStdlibApi::class)
@file:Suppress("DEPRECATION")

package io.github.yuroyami.kiteimage.compose

import io.github.yuroyami.kiteimage.KiteImageModules

@EagerInitialization
private val registered: Unit = KiteImageModules.register("skia", SkiaModule())
