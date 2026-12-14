package iad1tya.echo.music.reco

import kotlin.math.pow

/**
 * What the infinite queue leans towards, chosen by the user in the queue: artists he already listens to,
 * artists new to him, or no preference. The no-repeat rule is untouched: «familiar» means unheard songs of
 * known artists, never a song already played.
 */
enum class QueueMode(val pref: String) {
    FAMILIAR("familiar"),
    BLEND("blend"),
    DISCOVER("discover"),
    ;

    companion object {
        fun fromPref(value: String?): QueueMode = entries.firstOrNull { it.pref == value } ?: BLEND

        /** What the taste profile says of a candidate's artist. */
        enum class Kind { KNOWN, NEW, REJECTED }

        /**
         * [items] as [mode] wants them, order kept. [kindOf] is null when nobody can tell (no artist, no
         * profile), which never counts against a candidate; an artist the user rejected fits neither
         * «familiar» nor «discover». What does not fit is dropped only when at least [minSurvivors]
         * candidates remain; otherwise it is kept behind them, so a mode can never empty a batch.
         */
        fun <T> select(items: List<T>, mode: QueueMode, minSurvivors: Int, kindOf: (T) -> Kind?): List<T> {
            if (mode == BLEND) return items
            val wanted = if (mode == FAMILIAR) Kind.KNOWN else Kind.NEW
            val (fits, others) = items.partition { kindOf(it).let { kind -> kind == null || kind == wanted } }
            return if (fits.size >= minSurvivors) fits else fits + others
        }

        /** Same weight a play loses per [OUTCOME_HALF_LIFE_DAYS] in [AffinityEngine]. */
        const val OUTCOME_HALF_LIFE_DAYS = 30.0

        /** Same completion below which [AffinityEngine] reads a play as a skip. */
        const val OUTCOME_SKIP_PIVOT = 0.30

        /** Listens an artist needs before his score counts in full: fewer are pulled towards zero. */
        const val OUTCOME_PRIOR = 2.0

        /** How many of the newest listens are read, like [AffinityEngine]'s own event window. */
        const val OUTCOME_ROWS = 3000

        /** Ranks an artist moves at a score of 1: the size of the «Menos de esto» push, in the other direction. */
        const val OUTCOME_RANKS = 6.0

        data class Outcome(val artistName: String?, val atMs: Long, val listenedMs: Long, val durationMs: Long)

        /**
         * How the songs the QUEUE picked of each artist fared (lowercase artist name -> about -0.43..+1):
         * positive when the user let them play, negative when he left them early. Recent listens weigh
         * more; an artist with few listens stays near zero.
         */
        fun artistOutcomes(listens: List<Outcome>, nowMs: Long): Map<String, Double> {
            val sum = HashMap<String, Double>()
            val weight = HashMap<String, Double>()
            for (l in listens) {
                val artist = l.artistName?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: continue
                if (l.durationMs <= 0) continue
                val completion = (l.listenedMs.toDouble() / l.durationMs).coerceIn(0.0, 1.0)
                val quality = (completion - OUTCOME_SKIP_PIVOT) / (1.0 - OUTCOME_SKIP_PIVOT)
                val ageDays = (nowMs - l.atMs).coerceAtLeast(0L) / 86_400_000.0
                val w = 0.5.pow(ageDays / OUTCOME_HALF_LIFE_DAYS)
                sum.merge(artist, quality * w, Double::plus)
                weight.merge(artist, w, Double::plus)
            }
            return sum.mapValues { (artist, s) -> s / (weight.getValue(artist) + OUTCOME_PRIOR) }
        }
    }
}
