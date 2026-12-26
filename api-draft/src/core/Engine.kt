package io.github.yuroyami.kiteimage

import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import kotlin.time.Duration

/** A decoder: that of the platform, ImageKodec, or yours. */
public interface ImageEngine {
    public val name: String
    /** Answered from the header. The most specific yes wins. */
    public fun support(info: ImageInfo): Support
    public suspend fun decode(source: ByteSource, info: ImageInfo, spec: DecodeSpec, scope: DecodeScope): Decoded
    /** Animations. `null` when this engine shows only the first frame. */
    public fun openFrames(source: ByteSource, info: ImageInfo, size: PixelSize): FrameReader? = null
    /** Zoom. `null` when this engine cannot read a part. */
    public fun openRegions(source: ByteSource, info: ImageInfo): RegionReader? = null
}

public enum class Support { No, IfNobodyElse, Still, Full }

public interface DecodeSpec {
    /** The pixels to make: scale, crop and rounding are already worked out. */
    public val target: PixelSize
    public val page: Int
    public val keepWideColours: Boolean
    public val allowPartial: Boolean
    public operator fun <T> get(option: ImageOption<T>): T
}

public interface DecodeScope {
    /** Waits until this much memory is free in the budget. */
    public suspend fun reserve(bytes: Long)
    /** False when nobody waits any more. Cheap enough to ask for every row. */
    public val isNeeded: Boolean
    /** Shows a picture that is not finished yet. */
    public fun preview(image: LoadedImage)
}

public class Decoded(public val image: LoadedImage, public val completeness: Completeness)

public sealed interface Completeness {
    public data object Whole : Completeness
    public class Cut(public val rowsMissing: Int?) : Completeness
}

public interface FrameReader : AutoCloseable {
    public val frameCount: Int
    /** The next frame, drawn into [into]. Returns how long it is shown, or `null` after the last one. */
    public suspend fun next(into: PixelBuffer): Duration?
    public fun rewind()
}

public interface RegionReader : AutoCloseable {
    public suspend fun read(left: Int, top: Int, right: Int, bottom: Int, size: PixelSize): LoadedImage
}
