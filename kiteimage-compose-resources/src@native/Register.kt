@file:OptIn(ExperimentalStdlibApi::class)
@file:Suppress("DEPRECATION")

package io.github.yuroyami.kiteimage.compose.resources

import io.github.yuroyami.kiteimage.KiteImageModules
import kotlin.native.EagerInitialization

@EagerInitialization
private val registered: Unit = KiteImageModules.register("compose-resources", ComposeResourcesModule())
