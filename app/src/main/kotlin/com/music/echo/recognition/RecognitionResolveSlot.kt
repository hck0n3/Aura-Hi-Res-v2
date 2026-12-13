package iad1tya.echo.music.recognition

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

/**
 * The resolve of the recognition on screen, shared (review 2026-12-13, rows 1125/1126): a Play tap while the
 * pre-resolve runs awaits that same search instead of starting a second ladder, and an answer already given for this
 * recognition ([key]) is reused — a found song and a «not found» alike. Only a failure (network) is searched again.
 * A new [key] cancels the search of the previous one. Not thread-safe: call it from one thread (the window's main
 * thread).
 */
internal class RecognitionResolveSlot<T> {
    private var key: String? = null
    private var pending: Deferred<Result<T>>? = null

    suspend fun resolve(key: String, scope: CoroutineScope, search: suspend () -> Result<T>): Result<T> {
        val current = pending?.takeIf { this.key == key && !it.isCancelled }
        val reuse = current != null && (!current.isCompleted || current.await().isSuccess)
        val job = if (reuse) {
            current
        } else {
            if (this.key != key) pending?.cancel()
            scope.async { search() }.also {
                pending = it
                this.key = key
            }
        }
        return job.await()
    }
}
