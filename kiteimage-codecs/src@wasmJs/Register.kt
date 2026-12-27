@file:OptIn(ExperimentalStdlibApi::class)
@file:Suppress("DEPRECATION")

package io.github.yuroyami.kiteimage.codecs

import io.github.yuroyami.kiteimage.KiteImageModules

@EagerInitialization
private val registered: Unit = KiteImageModules.register("codecs", CodecsModule())
