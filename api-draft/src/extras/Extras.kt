package io.github.yuroyami.kiteimage.extras

import io.github.yuroyami.kitecanvas.vector.RasterSurface
import io.github.yuroyami.kiteimage.ByteSource
import io.github.yuroyami.kiteimage.DecodeScope
import io.github.yuroyami.kiteimage.DecodeSpec
import io.github.yuroyami.kiteimage.Decoded
import io.github.yuroyami.kiteimage.FrameReader
import io.github.yuroyami.kiteimage.ImageEngine
import io.github.yuroyami.kiteimage.ImageError
import io.github.yuroyami.kiteimage.ImageFormat
import io.github.yuroyami.kiteimage.ImageInfo
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.ImageLoaderBuilder
import io.github.yuroyami.kiteimage.ImageRequestBuilder
import io.github.yuroyami.kiteimage.ImageSource
import io.github.yuroyami.kiteimage.KiteImageDsl
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.PixelScope
import io.github.yuroyami.kiteimage.PixelSize
import io.github.yuroyami.kiteimage.RegionReader
import io.github.yuroyami.kiteimage.Support
import kotlin.time.Duration

// kiteimage-draw: pictures that are drawn by code, and transforms that draw.

/** A picture that your code draws, at the size that is needed. Runs in the background, and the result is cached under [key]. */
public class DrawnImage(override val key: String, public val draw: RasterSurface.() -> Unit) : ImageSource.Custom {
    override suspend fun open(): ByteSource = TODO()
}

/** The output of a transform as a surface of KiteCanvas, for shapes, gradients, text outlines and pictures. */
public val PixelScope.surface: RasterSurface get() = TODO()

// kiteimage-export: files out of pictures.

public suspend fun LoadedImage.encode(format: ImageFormat, quality: Int = 85): ByteArray = TODO()

/** Makes a smaller file, for example for an upload. */
public suspend fun ImageLoader.transcode(model: Any?, block: TranscodeOptions.() -> Unit): ByteArray = TODO()

@KiteImageDsl
public interface TranscodeOptions {
    public fun maxSize(width: Int, height: Int)
    /** Finds the quality that fits. */
    public var maxBytes: Long?
    public var quality: Int
    public var format: ImageFormat?
    public var metadata: KeepMetadata
}

public enum class KeepMetadata { All, OrientationOnly, Nothing }

// kiteimage-codecs: ImageKodec behind the interface that every engine has.

public object ImageKodecEngine : ImageEngine {
    override val name: String get() = "ImageKodec"
    override fun support(info: ImageInfo): Support = TODO()
    override suspend fun decode(source: ByteSource, info: ImageInfo, spec: DecodeSpec, scope: DecodeScope): Decoded = TODO()
    override fun openFrames(source: ByteSource, info: ImageInfo, size: PixelSize): FrameReader? = TODO()
    override fun openRegions(source: ByteSource, info: ImageInfo): RegionReader? = TODO()
}

// kiteimage-svg, kiteimage-pdf, kiteimage-video

public fun ImageLoaderBuilder.svg(): Unit = TODO()
public fun ImageRequestBuilder.svg(block: SvgOptions.() -> Unit): Unit = TODO()

@KiteImageDsl
public interface SvgOptions {
    /** What `currentColor` means. */
    public var color: Int?
    public fun css(rules: String)
}

public fun ImageSource.page(index: Int): ImageSource = TODO()
public fun ImageSource.frame(at: Duration): ImageSource = TODO()
public fun ImageSource.coverArt(): ImageSource = TODO()

// kiteimage-test

public interface FakeImageLoader : ImageLoader {
    /** What was asked for, in order. */
    public val requests: List<Any?>
    /** Moves the clock of animations, transitions and delays. */
    public fun advanceBy(time: Duration)
}

public fun FakeImageLoader(block: FakeImageLoaderBuilder.() -> Unit): FakeImageLoader = TODO()

@KiteImageDsl
public interface FakeImageLoaderBuilder {
    public fun on(url: String): Answer
    public fun on(which: (ImageSource) -> Boolean): Answer
    public val otherwise: Answer
    public fun solid(argb: Long, width: Int, height: Int): LoadedImage
    public fun pending(): LoadedImage

    public interface Answer {
        public infix fun returns(image: LoadedImage)
        public infix fun fails(error: ImageError)
    }
}
