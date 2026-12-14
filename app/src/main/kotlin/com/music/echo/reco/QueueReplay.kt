package iad1tya.echo.music.reco

/**
 * Test bench for the smart queue's ordering: replays the listening memory
 * ([iad1tya.echo.music.db.entities.PlayOutcomeEntity]) against a scoring function and measures whether the
 * songs the user kept would have been ranked above the ones he skipped. Pure, no I/O.
 */
object QueueReplay {
    data class Listen(
        val songId: String,
        val artistName: String?,
        val listenedMs: Long,
        val durationMs: Long,
        val queuePicked: Boolean,
    )

    /** How much of the song played, 0..1; null when the duration is unknown. */
    fun completion(listen: Listen): Double? =
        if (listen.durationMs <= 0) null else (listen.listenedMs.toDouble() / listen.durationMs).coerceIn(0.0, 1.0)

    /**
     * Of every (kept, skipped) pair, the share where [score] puts the kept song higher; a tie counts half.
     * A listen is skipped when its completion is below [skipPivot]. Null when there is no such pair.
     * 0.5 is what a random order gets.
     */
    fun pairwiseAccuracy(listens: List<Listen>, skipPivot: Double, score: (Listen) -> Double): Double? {
        val kept = ArrayList<Double>()
        val skipped = ArrayList<Double>()
        for (l in listens) {
            val c = completion(l) ?: continue
            if (c < skipPivot) skipped.add(score(l)) else kept.add(score(l))
        }
        if (kept.isEmpty() || skipped.isEmpty()) return null
        skipped.sort()
        var wins = 0.0
        for (k in kept) {
            val below = lowerBound(skipped, k)
            val notAbove = upperBound(skipped, k)
            wins += below + (notAbove - below) * 0.5
        }
        return wins / (kept.size.toDouble() * skipped.size)
    }

    private fun lowerBound(sorted: List<Double>, x: Double): Int {
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid] < x) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private fun upperBound(sorted: List<Double>, x: Double): Int {
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid] <= x) lo = mid + 1 else hi = mid
        }
        return lo
    }
}
