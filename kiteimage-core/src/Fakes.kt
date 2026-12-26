package io.github.yuroyami.kiteimage.fakes

import io.github.yuroyami.kiteimage.ImageError
import io.github.yuroyami.kiteimage.ImageEvent
import io.github.yuroyami.kiteimage.ImageRequest
import io.github.yuroyami.kiteimage.ImageResult
import io.github.yuroyami.kiteimage.InternalKiteImageApi
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.MemoryMiss
import io.github.yuroyami.kiteimage.Trace

/** Makes results without a load, for the artifact `kiteimage-test`. */
@InternalKiteImageApi
public object Fakes {
    private fun trace(origin: Trace.Origin, miss: MemoryMiss?) = Trace("fake", origin, miss, emptyList(), null, 0.0, null)

    public fun success(model: Any?, image: LoadedImage): ImageResult = ImageResult(ImageRequest(model), image, null, false, trace(Trace.Origin.Memory, null), emptyMap())
    public fun failure(model: Any?, error: ImageError): ImageResult = ImageResult(ImageRequest(model), null, error, false, trace(Trace.Origin.None, MemoryMiss.NotThere), emptyMap())
    public fun event(result: ImageResult): ImageEvent =
        result.image?.let { ImageEvent.Success(it, false, result.trace) } ?: ImageEvent.Failure(result.error!!, null, result.trace)
}
