package iad1tya.echo.music.viewmodels

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Semaphore

/**
 * Owner 2026-12-03: «que sean lo más rápido posible» without the artist page flooding YouTube Music. [permits] searches at a time for
 * all of the artist page's matching together, in two lines: a waiting [foreground] search (a list the user is looking at) always goes
 * before a waiting [background] one (the page's shelves and preloads), and a background search never takes a free permit while a
 * foreground one waits. Both lines are [Semaphore]s over the same permits, so the code that takes a `Semaphore` keeps working unchanged.
 * Pure, for JVM tests.
 */
class ListSearchGate(private val permits: Int) {

    private val lock = Any()
    private var free = permits
    private val high = ArrayDeque<CompletableDeferred<Unit>>()
    private val low = ArrayDeque<CompletableDeferred<Unit>>()

    val foreground: Semaphore = Line(isHigh = true)
    val background: Semaphore = Line(isHigh = false)

    private inner class Line(private val isHigh: Boolean) : Semaphore {
        override val availablePermits: Int
            get() = synchronized(lock) { if (isHigh || high.isEmpty()) free else 0 }

        override suspend fun acquire() = take(isHigh)

        override fun tryAcquire(): Boolean = synchronized(lock) {
            if (free > 0 && (isHigh || high.isEmpty())) {
                free--
                true
            } else {
                false
            }
        }

        override fun release() = give()
    }

    private suspend fun take(isHigh: Boolean) {
        val waiter = synchronized(lock) {
            if (free > 0 && (isHigh || high.isEmpty())) {
                free--
                return
            }
            CompletableDeferred<Unit>().also { (if (isHigh) high else low).addLast(it) }
        }
        try {
            waiter.await()
        } catch (cancelled: CancellationException) {
            // Still queued: just leave the queue. Already handed a permit (the release won the race): pass it on.
            val granted = synchronized(lock) { !high.remove(waiter) && !low.remove(waiter) }
            if (granted) give()
            throw cancelled
        }
    }

    private fun give() {
        val next = synchronized(lock) {
            (high.removeFirstOrNull() ?: low.removeFirstOrNull()).also { if (it == null) free = minOf(free + 1, permits) }
        }
        next?.complete(Unit)
    }
}
