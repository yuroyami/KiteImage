package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.ImageError
import io.github.yuroyami.kiteimage.ImageEvent
import io.github.yuroyami.kiteimage.NotNeededException
import io.github.yuroyami.kiteimage.Priority
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What happens to running work when the last waiter leaves. */
internal enum class Abandon { Stop, StopSoon, Finish }

/** Somebody who waits for a flight. */
internal class Waiter(@Volatile var priority: Priority) : Urgency {
    override fun now(): Priority = priority
}

/** Running work that several requests share. It belongs to the loader, so no caller can break it for the others. */
internal class Flight<T>(val key: String, private val lock: SynchronizedObject) : Urgency {
    val waiters = mutableListOf<Urgency>()
    val result = CompletableDeferred<Result<T>>()
    val progress = MutableStateFlow<ImageEvent.Progress?>(null)
    lateinit var job: Job
    var joined = 0

    /** Changed by the work itself, for example when most of a download is done. */
    @Volatile
    var whenAbandoned: Abandon = Abandon.Stop

    val isNeeded: Boolean get() = synchronized(lock) { waiters.isNotEmpty() }

    /** The highest priority among the waiters. */
    override fun now(): Priority = synchronized(lock) { waiters.minOfOrNull { it.now() } } ?: Priority.Idle
}

internal class Landing<T>(val value: T, val sharedWith: Int)

internal class Flights<T>(private val scope: CoroutineScope, private val graceMillis: Long = 250) {
    private val lock = SynchronizedObject()
    private val running = HashMap<String, Flight<T>>()

    val count: Int get() = synchronized(lock) { running.size }

    fun isRunning(key: String): Boolean = synchronized(lock) { key in running }

    /**
     * Waits for the work with this [key], and starts it when nobody has. Failures reach everybody who waits. The call
     * ends with a [CancellationException] only when the caller itself is cancelled.
     */
    suspend fun join(key: String, waiter: Urgency, onProgress: ((ImageEvent.Progress) -> Unit)? = null, work: suspend (Flight<T>) -> T): Landing<T> {
        while (true) {
            currentCoroutineContext().ensureActive()
            var isNew = false
            val flight = synchronized(lock) {
                val flight = running[key] ?: Flight<T>(key, lock).also { isNew = true; running[key] = it; it.job = launch(it, work) }
                flight.waiters += waiter
                flight.joined++
                flight
            }
            if (isNew) flight.job.start()
            val watcher = onProgress?.let { report -> scope.launch { flight.progress.collect { it?.let(report) } } }
            val result = try {
                flight.result.await()
            } finally {
                watcher?.cancel()
                leave(flight, waiter)
            }
            result.fold(
                onSuccess = { return Landing(it, flight.joined - 1) },
                // The work stopped because nobody waited, right before this caller came. It starts again.
                onFailure = { if (it !is NotNeededException) throw it },
            )
        }
    }

    // Lazy, because the lock must not be held when the work starts.
    private fun launch(flight: Flight<T>, work: suspend (Flight<T>) -> T): Job = scope.launch(start = CoroutineStart.LAZY) {
        val result = try {
            Result.success(work(flight))
        } catch (e: CancellationException) {
            // A timeout inside of a hook is an error. Only the end of this job is a cancellation.
            Result.failure(if (isActive) ImageError.Aborted(e) else NotNeededException())
        } catch (e: NotNeededException) {
            Result.failure(e)
        } catch (e: ImageError) {
            Result.failure(e)
        } catch (e: Throwable) {
            Result.failure(ImageError.Failed(e))
        }
        remove(flight)
        flight.result.complete(result)
    }.also { job ->
        // Also when the job ends before its first line.
        job.invokeOnCompletion { remove(flight); flight.result.complete(Result.failure(NotNeededException())) }
    }

    private fun remove(flight: Flight<T>): Unit = synchronized(lock) { if (running[flight.key] === flight) running.remove(flight.key) }

    private fun leave(flight: Flight<T>, waiter: Urgency) {
        val abandoned = synchronized(lock) { flight.waiters.remove(waiter); flight.waiters.isEmpty() && !flight.result.isCompleted }
        if (!abandoned) return
        when (flight.whenAbandoned) {
            Abandon.Finish -> Unit
            Abandon.Stop -> stopIfUnused(flight)
            Abandon.StopSoon -> scope.launch {
                delay(graceMillis)
                if (flight.whenAbandoned != Abandon.Finish) stopIfUnused(flight)
            }
        }
    }

    private fun stopIfUnused(flight: Flight<T>) {
        val stop = synchronized(lock) {
            flight.waiters.isEmpty().also { if (it && running[flight.key] === flight) running.remove(flight.key) }
        }
        if (stop) flight.job.cancel()
    }
}
