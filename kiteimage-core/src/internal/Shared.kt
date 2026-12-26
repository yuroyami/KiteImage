package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.ImageError
import io.github.yuroyami.kiteimage.LoaderStats
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll

/** Caches and running work. A loader and its copies have one together. */
internal class Shared(
    val scope: CoroutineScope,
    val memory: MemoryCache,
    val disk: DiskCache?,
    val network: Gate,
    val decoding: Gate,
    val now: () -> Long,
) {
    val fetches = Flights<Original>(scope)
    val renders = Flights<Rendered>(scope)
    val stats = Stats()
    private val active = MutableStateFlow(0)
    private val lock = SynchronizedObject()
    private val failures = LinkedHashMap<String, Pair<ImageError, Long>>()
    private val checks = LinkedHashMap<String, Long>()

    @Volatile
    var isClosed = false

    suspend fun <T> counted(block: suspend () -> T): T {
        active.update { it + 1 }
        try { return block() } finally { active.update { it - 1 } }
    }

    suspend fun awaitIdle() {
        while (true) {
            active.first { it == 0 }
            val jobs = scope.coroutineContext[Job]!!.children.filter { it.isActive }.toList()
            if (jobs.isEmpty()) return
            jobs.joinAll()
        }
    }

    fun failureOf(picture: String): ImageError? = synchronized(lock) { failures[picture]?.takeIf { it.second > now() }?.first }

    /** Asking again a moment later would give the same answer. */
    fun remember(picture: String, error: ImageError) {
        if (!error.isLasting) return
        synchronized(lock) {
            failures[picture] = error to now() + 60_000
            if (failures.size > 256) failures.remove(failures.keys.first())
        }
    }

    fun forget(which: (String) -> Boolean): Unit = synchronized(lock) {
        failures.keys.filter(which).forEach { failures.remove(it) }
        checks.keys.filter(which).forEach { checks.remove(it) }
    }

    /** True at most once in five minutes for each picture. */
    fun mayCheck(picture: String): Boolean = synchronized(lock) {
        val now = now()
        if ((checks[picture] ?: Long.MIN_VALUE) > now - 300_000) return false
        checks.remove(picture)
        checks[picture] = now
        if (checks.size > 1024) checks.remove(checks.keys.first())
        true
    }
}

/** What a render made, and how long each step took. */
internal class Rendered(val rendition: Rendition, val original: Original?, val steps: List<io.github.yuroyami.kiteimage.Trace.Step>)

internal class Stats : LoaderStats {
    class Counters(
        var memoryHits: Long = 0, var diskHits: Long = 0, var downloads: Long = 0, var downloadedBytes: Long = 0, var decodes: Long = 0,
        val errors: MutableMap<String, Long> = mutableMapOf(),
    )

    private val lock = SynchronizedObject()
    private val counters = Counters()

    fun add(change: Counters.() -> Unit): Unit = synchronized(lock) { counters.change() }
    override val memoryHits: Long get() = synchronized(lock) { counters.memoryHits }
    override val diskHits: Long get() = synchronized(lock) { counters.diskHits }
    override val downloads: Long get() = synchronized(lock) { counters.downloads }
    override val downloadedBytes: Long get() = synchronized(lock) { counters.downloadedBytes }
    override val decodes: Long get() = synchronized(lock) { counters.decodes }
    override val errors: Map<String, Long> get() = synchronized(lock) { counters.errors.toMap() }
}
