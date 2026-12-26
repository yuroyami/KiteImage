package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.CacheRule
import io.github.yuroyami.kiteimage.HttpHeaders
import kotlin.time.Duration.Companion.days

/** What HTTP says about a stored answer. All times are in milliseconds since 1970. */
internal data class Freshness(
    val freshUntil: Long,
    val etag: String? = null,
    val lastModified: String? = null,
    /** The server must be asked before the picture is shown. */
    val askFirst: Boolean = false,
    /** The picture must not go to the disk. */
    val neverStore: Boolean = false,
) {
    fun isFresh(now: Long) = now < freshUntil
    val validators: List<Pair<String, String>>
        get() = listOfNotNull(etag?.let { "If-None-Match" to it }, lastModified?.let { "If-Modified-Since" to it })
}

/** The rules of RFC 9111 for a private cache, changed by [rule]. */
internal fun freshnessOf(headers: HttpHeaders, rule: CacheRule, now: Long): Freshness {
    val directives = headers.getAll("Cache-Control").flatMap { it.split(',') }.associate {
        it.substringBefore('=').trim().lowercase() to it.substringAfter('=', "").trim().trim('"')
    }
    val etag = headers["ETag"]?.trim()?.ifEmpty { null }
    val lastModified = headers["Last-Modified"]?.trim()?.ifEmpty { null }
    val noCache = "no-cache" in directives || headers["Vary"]?.trim() == "*"
    val expires = headers["Expires"]
    val lifetime: Long = when {
        noCache -> 0
        "max-age" in directives -> (directives.getValue("max-age").toLongOrNull() ?: 0).coerceIn(0, 100L * 365 * 86_400) * 1000
        // Measured against the clock of the server, so a wrong clock on the device does not matter. "0" and "-1" mean the past.
        expires != null -> parseHttpDate(expires)?.let { it - (headers["Date"]?.let(::parseHttpDate) ?: now) }?.coerceAtLeast(0) ?: 0
        etag != null || lastModified != null -> 0
        else -> 1.days.inWholeMilliseconds
    }
    val age = (headers["Age"]?.trim()?.toLongOrNull() ?: 0).coerceAtLeast(0) * 1000
    val byServer = now + (lifetime - age).coerceAtLeast(0)
    val noStore = "no-store" in directives
    return when (rule) {
        CacheRule.Http -> Freshness(byServer, etag, lastModified, noCache || ("must-revalidate" in directives && lifetime == 0L), noStore)
        is CacheRule.AtLeast -> Freshness(maxOf(byServer, now + rule.time.inWholeMilliseconds), etag, lastModified, false, noStore)
        is CacheRule.Fixed -> Freshness(now + rule.time.inWholeMilliseconds, etag, lastModified)
        CacheRule.Forever -> Freshness(Long.MAX_VALUE, etag, lastModified)
    }
}

/** The three date formats of HTTP. `null` for everything else. */
internal fun parseHttpDate(text: String): Long? {
    // "Sun, 06 Nov 1994 08:49:37 GMT", "Sunday, 06-Nov-94 08:49:37 GMT" and "Sun Nov  6 08:49:37 1994".
    val parts = text.trim().split(' ', '-', ',').filter { it.isNotEmpty() }
    if (parts.size < 5) return null
    val old = parts[1].firstOrNull()?.isLetter() == true
    val day = (if (old) parts[2] else parts[1]).toIntOrNull() ?: return null
    val month = MONTHS.indexOf((if (old) parts[1] else parts[2]).lowercase().take(3)) + 1
    val clock = (if (old) parts[3] else parts[4]).split(':').map { it.toIntOrNull() ?: return null }
    var year = (if (old) parts[4] else parts[3]).toIntOrNull() ?: return null
    if (year < 70) year += 2000 else if (year < 100) year += 1900
    if (month == 0 || day !in 1..31 || clock.size != 3 || clock[0] !in 0..23 || clock[1] !in 0..59 || clock[2] !in 0..60) return null
    return (daysSince1970(year, month, day) * 86_400 + clock[0] * 3600L + clock[1] * 60 + clock[2]) * 1000
}

private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

private fun daysSince1970(year: Int, month: Int, day: Int): Long {
    val y = if (month <= 2) year - 1L else year.toLong()
    val era = y.floorDiv(400L)
    val yearOfEra = y - era * 400
    val dayOfYear = (153 * (month + (if (month > 2) -3 else 9)) + 2) / 5 + day - 1
    return era * 146_097 + yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear - 719_468
}
