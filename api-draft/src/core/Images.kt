package io.github.yuroyami.kiteimage

import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import kotlin.time.Duration

/** A finished picture. It never changes, and any number of views can show it. Libraries can add their own kinds. */
public interface LoadedImage {
    public val info: ImageInfo
    public val width: Int
    public val height: Int
    public val byteSize: Long
}

/** Pixels, in the form that the platform draws fastest. */
public interface RasterImage : LoadedImage {
    /** A copy that common code can read. */
    public suspend fun toPixels(): PixelBuffer
}

/** SVG, a page of a PDF, a drawable: sharp at every size. */
public interface VectorImage : LoadedImage

/** Frames and their times. The position is in a [Playback], not here. */
public interface AnimatedImage : LoadedImage {
    public val frameCount: Int
    public val duration: Duration
    /** As written in the file. */
    public val repeat: Repeat
}

/** Read from the header, before anything is decoded. */
public interface ImageInfo {
    public val format: ImageFormat
    /** Size of the original, after rotation. */
    public val width: Int
    public val height: Int
    public val frameCount: Int
    public val hasAlpha: Boolean
    public val bitsPerChannel: Int
    public val hasGainMap: Boolean
}

public interface ImageFormat {
    public val name: String
    public val mimeType: String

    public companion object {
        public val Jpeg: ImageFormat get() = TODO()
        public val Png: ImageFormat get() = TODO()
        public val WebP: ImageFormat get() = TODO()
        public val Gif: ImageFormat get() = TODO()
        public val Avif: ImageFormat get() = TODO()
        public val Heic: ImageFormat get() = TODO()
        public val JpegXl: ImageFormat get() = TODO()
        public val Tiff: ImageFormat get() = TODO()
        /** Finds the format from the first bytes. */
        public fun sniff(bytes: ByteArray): ImageFormat? = TODO()
    }
}

public sealed interface Repeat {
    public data object FromFile : Repeat
    public data object Forever : Repeat
    public class Times(public val count: Int) : Repeat
}

/** The position in an animation. One for each view, or one for several that move in step. */
public interface Playback {
    public var isPlaying: Boolean
    public var speed: Float
    public var repeat: Repeat
    public var onEnd: (() -> Unit)?
    public val frame: Int
    public val position: Duration
    public fun seekTo(frame: Int)
    public fun seekTo(position: Duration)
    public fun restart()
}
