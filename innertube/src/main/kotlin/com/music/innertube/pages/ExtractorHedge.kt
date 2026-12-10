package com.music.innertube

import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Registry row 1057 (owner 2026-12-09: «alguna canciones tardan 5 segundos en iniciar»). PipePipe waits up to its own
 * 5 s loading timeout for YouTube before it gives up («YouTube requests timed out»), and only then did BraveNewPipe start,
 * from scratch. [race] runs the primary extractor and, when it has not answered after [hedgeAfterMs], starts the fallback
 * next to it: the first non-empty answer wins. A losing fallback is cancelled (interrupted); a losing primary is NEVER
 * interrupted, only marked lost: PipePipe runs the app's on-device cipher decoder on its own thread, and an interrupt
 * there disables that decoder for every concurrent extraction (review of row 1057). PipePipe's own 5 s loading timeout
 * bounds it. A primary that answers in time, or a hedge that [mayHedge] refuses, behaves exactly as the sequential chain
 * did.
 *
 * Pure JVM, no Android: unit-testable with fake extractors.
 */
class ExtractorHedge(private val executor: ExecutorService) {

    // Primaries that lost a race and still run (review 2 of row 1057). Row 983's «a dropped extraction blocks new ones»
    // watches the extraction's job, which ends when the fallback wins while the losing primary runs on.
    private val lostPrimaries = AtomicInteger(0)

    /** True while a primary that lost a race is still running: the caller does not start another race on top of it. */
    fun hasLostPrimaryRunning(): Boolean = lostPrimaries.get() > 0

    /**
     * [fromFallback]: the fallback's answer won the race. [fallbackRan]: the fallback was started here, so the caller
     * must not run it a second time when both came back empty. [primaryFailedFirst]: after the hedge started, the primary
     * came back empty before the fallback answered (it failed, it was not silent).
     */
    class Outcome<T>(
        val streams: List<T>,
        val fromFallback: Boolean,
        val fallbackRan: Boolean,
        val primaryFailedFirst: Boolean = false,
    )

    fun <T> race(
        hedgeAfterMs: Long,
        mayHedge: () -> Boolean,
        primary: (lost: () -> Boolean) -> List<T>,
        fallback: (lost: () -> Boolean) -> List<T>,
    ): Outcome<T> {
        val done = ExecutorCompletionService<List<T>>(executor)
        val primaryState = AtomicInteger(PRIMARY_RUNNING)
        val first = done.submit(Callable {
            try {
                primary { primaryState.get() == PRIMARY_LOST }
            } finally {
                if (!primaryState.compareAndSet(PRIMARY_RUNNING, PRIMARY_ENDED)) lostPrimaries.decrementAndGet()
            }
        })
        var second: Future<List<T>>? = null
        val fallbackLost = AtomicBoolean(false)
        try {
            if (done.poll(hedgeAfterMs, TimeUnit.MILLISECONDS) != null || !mayHedge()) {
                return Outcome(first.resultOrEmpty(), fromFallback = false, fallbackRan = false)
            }
            second = done.submit(Callable { fallback { fallbackLost.get() } })
            var primaryFailedFirst = false
            repeat(2) {
                val finished = done.take()
                val streams = finished.resultOrEmpty()
                if (streams.isNotEmpty()) {
                    return Outcome(streams, fromFallback = finished === second, fallbackRan = true, primaryFailedFirst = primaryFailedFirst)
                }
                if (finished === first) primaryFailedFirst = true
            }
            return Outcome(emptyList(), fromFallback = false, fallbackRan = true, primaryFailedFirst = primaryFailedFirst)
        } finally {
            // The losing fallback (or both, when the waiting thread itself was interrupted) is stopped here; the primary is
            // only marked lost and finishes on its own.
            second?.let {
                if (!it.isDone) {
                    fallbackLost.set(true)
                    it.cancel(true)
                }
            }
            // Count first, then undo if the primary already ended: the count never dips below the real number of
            // lost primaries still running, so the hedge gate never opens on top of one.
            lostPrimaries.incrementAndGet()
            if (!primaryState.compareAndSet(PRIMARY_RUNNING, PRIMARY_LOST)) lostPrimaries.decrementAndGet()
        }
    }

    private companion object {
        const val PRIMARY_RUNNING = 0
        const val PRIMARY_ENDED = 1
        const val PRIMARY_LOST = 2
    }

    private fun <T> Future<List<T>>.resultOrEmpty(): List<T> =
        try {
            get()
        } catch (e: ExecutionException) {
            emptyList()
        }
}

/**
 * Registry row 1057 review: when to hedge, learned from THIS device. ~1.7 s is a whole healthy PipePipe extraction on a
 * phone, «y más en la TV» (row 983), and no TV figure is documented (row 937 leaves «cuánto tarda la extracción en ese SoC»
 * [NO VERIFICADO]), so a fixed 1.7 s would hedge most songs on a slow device: double network and BraveNewPipe's n-decoding on
 * a weak CPU. [delayMs] is 1.5× the median of the last [size] successful primary extractions, never below [floorMs] and
 * never above [capMs]; [floorMs] while there is no history. O(1) memory, no timer: read once per extraction.
 */
class AdaptiveHedgeDelay(private val floorMs: Long, private val capMs: Long, private val size: Int) {
    private val recent = LongArray(size)
    private var count = 0
    private var next = 0

    @Synchronized
    fun recordSuccess(durationMs: Long) {
        recent[next] = durationMs
        next = (next + 1) % size
        if (count < size) count++
    }

    @Synchronized
    fun delayMs(): Long {
        if (count == 0) return floorMs
        val sorted = recent.copyOf(count).also { it.sort() }
        return (sorted[count / 2] * 3 / 2).coerceIn(floorMs, capMs)
    }
}
