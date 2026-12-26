package io.github.yuroyami.kiteimage.heic

import io.github.yuroyami.imagekodec.heic.ImageKodecHeic
import io.github.yuroyami.kiteimage.ImageLoaderBuilder
import io.github.yuroyami.kiteimage.InternalKiteImageApi
import io.github.yuroyami.kiteimage.KiteImageModule

/** Lets [ImageKodecEngine][io.github.yuroyami.kiteimage.codecs.ImageKodecEngine] read HEIC, the format of iPhone photos. */
@InternalKiteImageApi
public class HeicModule : KiteImageModule {
    override fun ImageLoaderBuilder.install() { ImageKodecHeic.install() }
}

/** Reads HEIC in a loader that does not look for modules by itself, because `discover` is false. */
public fun ImageLoaderBuilder.heic() {
    ImageKodecHeic.install()
    decoders { add(io.github.yuroyami.kiteimage.codecs.ImageKodecEngine) }
}
