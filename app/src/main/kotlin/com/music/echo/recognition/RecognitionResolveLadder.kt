package iad1tya.echo.music.recognition

import kotlin.coroutines.cancellation.CancellationException

/**
 * The search ladder that turns a recognised song into something playable (rows 1125/1126), as a pure function so it can
 * be tested without the network: at most [MAX_STEPS] searches, in order.
 *
 *  - A search that fails (offline, a parse error) is skipped; the next one still runs.
 *  - A [Pick.exact] hit ends the ladder at once. A loose hit is kept and the ladder goes on looking for an exact one
 *    (an exact studio version in a later step beats «Despacito - Remix» in an earlier one); the first loose hit is the
 *    answer if no exact one turns up.
 *  - success(null) = at least one search answered and nothing agreed; failure = no search answered at all (that is a
 *    network problem, never «not found»).
 */
internal object RecognitionResolveLadder {

    const val MAX_STEPS = 4

    class Pick<T>(val item: T, val exact: Boolean)

    suspend fun <T> resolve(
        steps: List<suspend () -> Result<List<T>>>,
        pick: (List<T>) -> Pick<T>?,
    ): Result<T?> {
        var loose: T? = null
        var answered = false
        var lastError: Throwable? = null
        for (step in steps.take(MAX_STEPS)) {
            val items = step().getOrElse { error ->
                if (error is CancellationException) throw error
                lastError = error
                null
            } ?: continue
            answered = true
            val hit = pick(items) ?: continue
            if (hit.exact) return Result.success(hit.item)
            if (loose == null) loose = hit.item
        }
        return when {
            loose != null -> Result.success(loose)
            answered -> Result.success(null)
            else -> Result.failure(lastError ?: IllegalStateException("No search step ran"))
        }
    }
}
