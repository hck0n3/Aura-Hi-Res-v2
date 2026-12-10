package com.music.innertube

import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Registry row 1057 (owner 2026-12-09: «alguna canciones tardan 5 segundos en iniciar»). PipePipe waits up to its own
 * 5 s loading timeout for YouTube before it gives up («YouTube requests timed out»), and only then did BraveNewPipe start,
 * from scratch. [race] runs the primary extractor and, when it has not answered after [hedgeAfterMs], starts the fallback
 * next to it: the first non-empty answer wins and the other one is cancelled (interrupted). A primary that answers in
 * time, or a hedge that [mayHedge] refuses, behaves exactly as the sequential chain did.
 *
 * Pure JVM, no Android: unit-testable with fake extractors.
 */
class ExtractorHedge(private val executor: ExecutorService) {

    /**
     * [fromFallback]: the fallback's answer won the race. [fallbackRan]: the fallback was started here, so the caller
     * must not run it a second time when both came back empty.
     */
    class Outcome<T>(val streams: List<T>, val fromFallback: Boolean, val fallbackRan: Boolean)

    fun <T> race(
        hedgeAfterMs: Long,
        mayHedge: () -> Boolean,
        primary: () -> List<T>,
        fallback: (lost: () -> Boolean) -> List<T>,
    ): Outcome<T> {
        val done = ExecutorCompletionService<List<T>>(executor)
        val first = done.submit(Callable { primary() })
        var second: Future<List<T>>? = null
        val fallbackLost = AtomicBoolean(false)
        try {
            if (done.poll(hedgeAfterMs, TimeUnit.MILLISECONDS) != null || !mayHedge()) {
                return Outcome(first.resultOrEmpty(), fromFallback = false, fallbackRan = false)
            }
            second = done.submit(Callable { fallback { fallbackLost.get() } })
            repeat(2) {
                val finished = done.take()
                val streams = finished.resultOrEmpty()
                if (streams.isNotEmpty()) return Outcome(streams, fromFallback = finished === second, fallbackRan = true)
            }
            return Outcome(emptyList(), fromFallback = false, fallbackRan = true)
        } finally {
            // The loser (or both, when the waiting thread itself was interrupted) stops here instead of running on.
            second?.let {
                if (!it.isDone) {
                    fallbackLost.set(true)
                    it.cancel(true)
                }
            }
            if (!first.isDone) first.cancel(true)
        }
    }

    private fun <T> Future<List<T>>.resultOrEmpty(): List<T> =
        try {
            get()
        } catch (e: ExecutionException) {
            emptyList()
        }
}
