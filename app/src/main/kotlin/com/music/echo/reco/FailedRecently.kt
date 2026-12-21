package iad1tya.echo.music.reco

import java.util.concurrent.ConcurrentHashMap

/**
 * Owner 2026-12-20 (registro29, «Reintentar si falla»): the keys whose lookup failed, each left alone for [retryMs] and then asked
 * again — not for the rest of the app session. In memory only; thread-safe.
 */
class FailedRecently(private val retryMs: Long, private val now: () -> Long = System::currentTimeMillis) {
    private val failedAt = ConcurrentHashMap<String, Long>()

    fun add(key: String): Boolean {
        failedAt[key] = now()
        return true
    }

    /** True while [key] failed less than [retryMs] ago. */
    operator fun contains(key: String): Boolean {
        val at = failedAt[key] ?: return false
        if (now() - at < retryMs) return true
        failedAt.remove(key, at)
        return false
    }

    fun clear() = failedAt.clear()

    companion object {
        /** How long a failed related-artists lookup waits before it is asked again. */
        const val RELATED_RETRY_MS = 5 * 60_000L
    }
}

/**
 * Owner 2026-12-20 (registro29, «Medir por qué Aura no encuentra parecidos»): where each seed artist's similar-artists lookup stands.
 * Counts only, never a name (AGENTS.md rule 4).
 */
data class RelatedLookupStatus(val answered: Int, val empty: Int, val failed: Int, val asking: Int, val unasked: Int) {
    override fun toString() = "$answered/$empty/$failed/$asking/$unasked"

    companion object {
        /** [stored] is the stored answer of a key (null = none; blank = answered with nothing). */
        fun of(keys: Collection<String>, stored: (String) -> String?, failed: FailedRecently, inFlight: Set<String>): RelatedLookupStatus {
            var answered = 0; var empty = 0; var failedN = 0; var asking = 0; var unasked = 0
            keys.distinct().forEach { k ->
                val v = stored(k)
                when {
                    v != null && v.isNotBlank() -> answered++
                    v != null -> empty++
                    k in inFlight -> asking++
                    k in failed -> failedN++
                    else -> unasked++
                }
            }
            return RelatedLookupStatus(answered, empty, failedN, asking, unasked)
        }
    }
}
