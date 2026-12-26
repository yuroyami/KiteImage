@file:OptIn(ExperimentalStdlibApi::class)
@file:Suppress("DEPRECATION")

package io.github.yuroyami.kiteimage.heic

import io.github.yuroyami.kiteimage.KiteImageModules
import kotlin.native.EagerInitialization

@EagerInitialization
private val registered: Unit = KiteImageModules.register("heic", HeicModule())
