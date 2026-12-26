package io.github.yuroyami.kiteimage.compose

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import io.github.yuroyami.kiteimage.BitmapImage
import io.github.yuroyami.kiteimage.RasterImage

internal actual fun platformBitmap(image: RasterImage): ImageBitmap? = (image as? BitmapImage)?.bitmap?.asImageBitmap()
