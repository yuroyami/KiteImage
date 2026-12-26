package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.ImageTransform
import io.github.yuroyami.kiteimage.PixelSize
import io.github.yuroyami.kiteimage.PixelTarget
import io.github.yuroyami.kiteimage.Scale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** No picture is decoded with a longer side, unless the request asks for the original size. */
internal const val MAX_SIDE = 4096

/** What a request without a size gets. */
internal val DefaultTarget = PixelTarget(MAX_SIDE, MAX_SIDE, Scale.Fit)

/** The pixels that [target] needs from a picture of size [original]. `null` as target means the original size. */
internal fun neededSize(original: PixelSize, target: PixelTarget?): PixelSize {
    if (target == null) return original
    val byWidth = target.width?.let { it / original.width.toDouble() }
    val byHeight = target.height?.let { it / original.height.toDouble() }
    val wanted = when {
        byWidth != null && byHeight != null -> if (target.scale == Scale.Fit) min(byWidth, byHeight) else max(byWidth, byHeight)
        // An open side counts as open, or a full-width picture in a list would load at its full size.
        else -> byWidth ?: byHeight ?: 1.0
    }
    val scale = min(min(wanted, 1.0), MAX_SIDE / max(original.width, original.height).toDouble())
    return PixelSize(max(1, (original.width * scale).roundToInt()), max(1, (original.height * scale).roundToInt()))
}

internal enum class Verdict { Ready, Preview, Useless }

/**
 * Whether pixels that are there are good enough.
 *
 * @param had the size before the transforms, so that a crop does not count as too small.
 * @param isWhole nothing sharper exists.
 */
internal fun judge(had: PixelSize, isWhole: Boolean, needed: PixelSize, exact: Boolean, transforms: List<ImageTransform>): Verdict {
    // Rounding makes a difference of one pixel, which nobody sees.
    val large = had.width >= needed.width - 1 && had.height >= needed.height - 1
    val same = large && had.width <= needed.width + 1 && had.height <= needed.height + 1
    val scalable = transforms.all { it.sizeIndependent }
    return when {
        exact -> if (had == needed) Verdict.Ready else if (scalable) Verdict.Preview else Verdict.Useless
        same -> Verdict.Ready
        !scalable -> Verdict.Useless
        large || isWhole -> Verdict.Ready
        else -> Verdict.Preview
    }
}
