package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kitecanvas.pixels.PixelBuffer
import io.github.yuroyami.kitecanvas.pixels.AlphaKind
import io.github.yuroyami.kiteimage.Affects
import io.github.yuroyami.kiteimage.ByteSource
import io.github.yuroyami.kiteimage.ImageError
import io.github.yuroyami.kiteimage.ImageFormat
import io.github.yuroyami.kiteimage.ImageInfo
import io.github.yuroyami.kiteimage.ImageRequest
import io.github.yuroyami.kiteimage.ImageSource
import io.github.yuroyami.kiteimage.LoadedImage
import io.github.yuroyami.kiteimage.MemoryBytes
import io.github.yuroyami.kiteimage.NeededSize
import io.github.yuroyami.kiteimage.Options
import io.github.yuroyami.kiteimage.PixelImage
import io.github.yuroyami.kiteimage.PixelTarget
import io.github.yuroyami.kiteimage.contentKey
import kotlin.io.encoding.Base64
import kotlin.reflect.KClass

/** One way to get a picture from a server. Most pictures have only one. */
internal class Variant(val width: Int, val url: String, val diskKey: String)

/** A request with its source and its keys worked out. */
internal class Resolved(
    val request: ImageRequest,
    val source: ImageSource?,
    /** The model was a finished picture. */
    val ready: LoadedImage?,
    /** Names the picture. */
    val picture: String,
    /** Names the picture and what is done with its pixels. */
    val group: String,
    /** From small to large. Empty for sources without a server. */
    val variants: List<Variant>,
) {
    /** The place in the memory cache of a picture that the request calls the same. */
    var twin: Resolved? = null

    /** The smallest version that is large enough. */
    fun variantFor(target: PixelTarget?): Variant {
        if (variants.size == 1) return variants[0]
        val known = request[Options.SourceSize]
        val wanted = when {
            target == null -> Int.MAX_VALUE
            known != null -> neededSize(known, target).width
            else -> target.width ?: target.height ?: Int.MAX_VALUE
        }
        return variants.firstOrNull { it.width >= wanted } ?: variants.last()
    }

    fun widthFor(target: PixelTarget?): Int = if (variants.size < 2) 0 else variantFor(target).width
}

/** An address with a scheme that only the platform knows. */
internal class PlatformSource(val address: String) : ImageSource.Custom {
    override val key: String get() = address
    override suspend fun open(): ByteSource = MemoryBytes(openPlatformAddress(address) ?: throw noSource(address))
    override fun equals(other: Any?) = other is PlatformSource && other.address == address
    override fun hashCode() = address.hashCode()
    override fun toString() = address.substringBefore('?')
}

private fun noSource(address: String) =
    ImageError.NoSource("String", "No source is known for addresses that start with \"${address.substringBefore(':').take(20)}:\".")

/** Turns models into sources and requests into keys. */
internal class Resolver(
    private val sources: List<Pair<KClass<*>, (Any) -> Any?>>,
    private val responsive: Map<String, (String, NeededSize) -> String>,
    private val ignoredQueries: Set<String>,
) {
    fun resolve(request: ImageRequest): Resolved {
        var model = request.model
        // Each step can answer with another model. The limit stops sources that answer in a circle.
        repeat(16) {
            when (val current = model) {
                null -> throw ImageError.NoSource("null", "There is no model.")
                is ImageSource -> return resolved(request, current)
                is LoadedImage -> return Resolved(request, null, current, "", "", emptyList())
                is PixelBuffer -> return Resolved(request, null, pixelImage(current), "", "", emptyList())
            }
            val own = sources.firstOrNull { it.first.isInstance(model) }
            val next = if (own != null) own.second(model) else when (val current = model) {
                is CharSequence -> fromText(current.toString())
                is ByteArray -> ImageSource.Bytes(current)
                else -> platformModel(current) ?: throw ImageError.NoSource(
                    current::class.simpleName ?: "unknown",
                    "No source is known for ${current::class.simpleName}. Add one with `source<${current::class.simpleName}> { … }`.",
                )
            }
            if (own != null && next == model) return resolvedText(request, next)
            model = next
        }
        throw ImageError.NoSource(request.model!!::class.simpleName ?: "unknown", "The sources of this model answer in a circle.")
    }

    private fun resolvedText(request: ImageRequest, model: Any?): Resolved = when (model) {
        is CharSequence -> fromText(model.toString())?.let { resolved(request, it) } ?: throw ImageError.NoSource("null", "There is no model.")
        else -> throw ImageError.NoSource(model?.let { it::class.simpleName } ?: "null", "The source answers with the same model.")
    }

    private fun fromText(text: String): ImageSource? {
        val address = text.trim()
        return when {
            address.isEmpty() -> null
            address.startsWith("http://", true) || address.startsWith("https://", true) || address.startsWith("blob:") -> ImageSource.Url(address)
            address.startsWith("//") -> ImageSource.Url("https:$address")
            address.startsWith("data:", true) -> ImageSource.Bytes("data:" + contentKey(address.encodeToByteArray())) { dataOf(address) }
            address.startsWith("file:///android_asset/") -> PlatformSource(address)
            address.startsWith("file:", true) -> ImageSource.File(percentDecoded(address.drop(5).let { if (it.startsWith("//")) "/" + it.drop(2).substringAfter('/') else it }))
            isWeb && !SCHEME.containsMatchIn(address) -> ImageSource.Url(address)
            address.startsWith("/") || Regex("^[A-Za-z]:[\\\\/]").containsMatchIn(address) || address.startsWith("\\\\") -> ImageSource.File(address)
            SCHEME.containsMatchIn(address) -> PlatformSource(address)
            else -> throw ImageError.NoSource("String", "\"${address.substringBefore('?').take(80)}\" is no complete address. It needs a scheme such as https:, or a full path.")
        }
    }

    private fun resolved(request: ImageRequest, source: ImageSource): Resolved {
        val account = request[Options.Account]
        val secrets = request[Options.Headers].filter { it.sensitive }.sortedBy { it.name.lowercase() }
        val credentials = if (account == null && secrets.isNotEmpty()) contentKey(secrets.joinToString("\n") { it.name.lowercase() + ":" + it.value }.encodeToByteArray()) else ""
        fun own(affects: Affects) = request.options.entries.filter { it.key.affects == affects }.map { "${it.key.name}=${it.value}" }.sorted().joinToString("&")
        val identity = request[Options.Key]?.let { "key:$it" } ?: when (source) {
            is ImageSource.Url -> identityOf(source.url)
            is ImageSource.Responsive -> "responsive:" + identityOf(source.widths.maxBy { it.second }.first)
            else -> source.key
        }
        val picture = listOf(accountPrefix(account), credentials, request[Options.Method]?.key ?: "", identity, own(Affects.Bytes)).joinToString("\u0001")
        val recipe = buildList {
            request[Options.Transforms].forEach { add("t:" + it.key) }
            request[Options.Engine]?.let { add("e:" + it.name) }
            if (!request[Options.Animated]) add("still")
            own(Affects.Pixels).ifEmpty { null }?.let { add(it) }
        }.joinToString("\u0001")
        val variants = when (source) {
            is ImageSource.Url -> responsive[source.host]?.let { resize ->
                WIDTHS.map { width -> Variant(width, resize(source.url, NeededSize(width, null, width)), "$picture\u0003$width") }
            } ?: listOf(Variant(Int.MAX_VALUE, source.url, picture))
            is ImageSource.Responsive -> source.widths.sortedBy { it.second }.let { all ->
                all.mapIndexed { i, (url, width) -> Variant(if (i == all.lastIndex) Int.MAX_VALUE else width, url, "$picture\u0003$width") }
            }
            else -> emptyList()
        }
        val result = Resolved(request, source, null, picture, "$picture\u0002$recipe", variants)
        request[Options.SameAs]?.let { twin ->
            val options = request.options - Options.SameAs - Options.Key - Options.Headers
            result.twin = try { resolve(ImageRequest(twin, options)) } catch (_: ImageError) { null }
        }
        return result
    }

    /** The address without its fragment and without the parts of the query that are no part of the picture. */
    private fun identityOf(url: String): String {
        val address = url.substringBefore('#')
        if (ignoredQueries.isEmpty() || '?' !in address) return address
        val kept = address.substringAfter('?').split('&').filter { it.substringBefore('=').lowercase() !in ignoredQueries }
        return address.substringBefore('?') + (if (kept.isEmpty()) "" else "?" + kept.joinToString("&"))
    }

    companion object {
        /** The widths that servers are asked for. Few steps mean that caches hit often. */
        val WIDTHS = listOf(64, 128, 192, 256, 384, 512, 768, 1024, 1536, 2048, 3072, 4096)
        private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]+:")

        fun accountPrefix(account: String?) = account?.let { "account:$it" } ?: ""
    }
}

internal fun pixelImage(pixels: PixelBuffer) =
    PixelImage(ImageInfo(ImageFormat("pixels", "image/x-pixels"), pixels.width, pixels.height, hasAlpha = pixels.alphaKind != AlphaKind.Opaque), pixels)

private fun dataOf(address: String): ByteArray {
    val head = address.substringBefore(',', "")
    val body = address.substringAfter(',', "")
    if (!head.endsWith(";base64", ignoreCase = true)) return percentBytes(body)
    val text = percentBytes(body).decodeToString().filterNot { it.isWhitespace() }.replace('-', '+').replace('_', '/')
    return try {
        Base64.withPadding(Base64.PaddingOption.PRESENT_OPTIONAL).decode(text)
    } catch (e: IllegalArgumentException) {
        throw ImageError.NoSource("String", "The data: address holds no valid Base64.")
    }
}

internal fun percentDecoded(text: String): String = percentBytes(text).decodeToString()

private fun percentBytes(text: String): ByteArray {
    val input = text.encodeToByteArray()
    val out = ByteArray(input.size)
    var length = 0
    var i = 0
    while (i < input.size) {
        val value = if (input[i] == '%'.code.toByte() && i + 2 <= input.lastIndex) input.decodeToString(i + 1, i + 3).toIntOrNull(16) else null
        out[length++] = value?.toByte() ?: input[i]
        i += if (value != null) 3 else 1
    }
    return out.copyOf(length)
}
