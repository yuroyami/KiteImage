package io.github.yuroyami.kiteimage.internal

import io.github.yuroyami.kiteimage.Priority
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine

/** Asked each time when a place is free, so a priority can change while the work waits. */
internal fun interface Urgency { fun now(): Priority }

/**
 * Lets work in by cost and not by count. The most urgent goes first. Among equals the newest goes first, because in a
 * fast scroll the newest request is the visible one. Waiting work moves up one level for every [aging].
 */
internal class Gate(
    private val capacity: Long,
    private val perHost: Int = Int.MAX_VALUE,
    private val maxRunning: Int = Int.MAX_VALUE,
    private val aging: Duration = 2.seconds,
    private val time: TimeSource = TimeSource.Monotonic,
) {
    private val epoch = time.markNow()

    private inner class Ticket(val cost: Long, val host: String?, val urgency: Urgency, val number: Long) {
        val since: Duration = epoch.elapsedNow()
        lateinit var turn: CancellableContinuation<Unit>
    }

    private val lock = SynchronizedObject()
    private val queue = mutableListOf<Ticket>()
    private val hosts = HashMap<String, Int>()
    private var used = 0L
    private var running = 0
    private var counter = 0L

    suspend fun <T> pass(cost: Long, host: String?, urgency: Urgency, work: suspend () -> T): T {
        val ticket = synchronized(lock) { Ticket(cost, host, urgency, counter++) }
        suspendCancellableCoroutine { turn ->
            ticket.turn = turn
            synchronized(lock) { queue += ticket }
            turn.invokeOnCancellation {
                val waited = synchronized(lock) { queue.remove(ticket) }
                if (waited) admit()
            }
            admit()
        }
        try {
            return work()
        } finally {
            leave(ticket)
        }
    }

    private fun leave(ticket: Ticket) {
        synchronized(lock) {
            used -= ticket.cost
            running--
            ticket.host?.let { host -> hosts[host] = hosts.getValue(host) - 1; if (hosts[host] == 0) hosts.remove(host) }
        }
        admit()
    }

    private fun admit() {
        while (true) {
            val next = synchronized(lock) { takeNext() } ?: return
            next.turn.resume(Unit) { _, _, _ -> leave(next) }
        }
    }

    private fun takeNext(): Ticket? {
        if (running >= maxRunning) return null
        val now = epoch.elapsedNow()
        val best = queue
            .filter { it.host == null || (hosts[it.host] ?: 0) < perHost }
            .minWithOrNull(compareBy<Ticket> { it.urgency.now().ordinal - ((now - it.since) / aging).toInt() }.thenByDescending { it.number })
            ?: return null
        // Work that is larger than the whole budget runs alone. Nothing overtakes the best one, or it would starve.
        if (used > 0 && used + best.cost > capacity) return null
        queue.remove(best)
        used += best.cost
        running++
        best.host?.let { hosts[it] = (hosts[it] ?: 0) + 1 }
        return best
    }
}
