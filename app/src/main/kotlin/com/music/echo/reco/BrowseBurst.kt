package iad1tya.echo.music.reco

/**
 * Row 1905 (owner 2026-12-21, «Las 5, en ese orden» and «Sí, con esos números»: «1. Probar canciones no es lo mismo que “no me
 * gusta”»). In his log 100 of 112 songs ended in a skip, most at 2–6 s: he was trying songs out, and every one of those skips
 * taught what lasts as a full «no». Research on music sessions (Spotify MSSD, arXiv 1901.09851: a skip looks like the skips before
 * it in the same session; arXiv 2406.04488: «skips may not always be negative») treats a run of quick skips as browsing, and the
 * song he stops at as his choice.
 *
 * The owner's numbers: a skip of less than [TRY_MS] is a «try»; from the [FROM_SKIP]-th try in a row he is browsing. A try while
 * browsing teaches what lasts (the on-phone model, his taste per output and by sound, the long-term skip log) at half weight
 * ([keepsHalf]: every second one, so the stores keep their format) and never the 30-day ban; what lasts only this queue (the artist
 * moving down now, the style run of row 1672) is unchanged. The song he then hears for [STOP_HEARD_MS] (or to its end) after a
 * burst counts double. Memory only, the player thread only; nothing stored, ids never logged.
 */
object BrowseBurst {
    const val TRY_MS = 10_000L
    const val FROM_SKIP = 3
    const val STOP_HEARD_MS = SongChainMemory.MIN_HEARD_MS

    enum class Kind { NORMAL, BURST_SKIP, STOP }

    /** Pure: a skip by the user before [TRY_MS]. */
    fun isTry(userSkip: Boolean, heardMs: Long): Boolean = userSkip && heardMs in 0L until TRY_MS

    /** Pure: the kind of a song that ended, from the tries in a row before it ([streakBefore]). */
    fun kindOf(streakBefore: Int, userSkip: Boolean, natural: Boolean, heardMs: Long): Kind = when {
        isTry(userSkip, heardMs) && streakBefore >= FROM_SKIP - 1 -> Kind.BURST_SKIP
        (natural || heardMs >= STOP_HEARD_MS) && streakBefore >= FROM_SKIP -> Kind.STOP
        else -> Kind.NORMAL
    }

    /** Pure: the tries in a row after that song: one more after a try, none after a song heard for [TRY_MS] or to its end. */
    fun next(streakBefore: Int, userSkip: Boolean, natural: Boolean, heardMs: Long, neutral: Boolean): Int = when {
        isTry(userSkip, heardMs) -> streakBefore + 1
        // A song he left for another list, or went back from, before hearing it says nothing either way.
        neutral || (!natural && !userSkip) -> if (heardMs >= STOP_HEARD_MS) 0 else streakBefore
        else -> 0
    }

    /** Pure: half weight for stores that count — the burst's first try is kept, the next not, and so on. */
    fun keepsHalf(streakBefore: Int): Boolean = streakBefore % 2 == 0

    /** Half weight for the model's step, double for the stop song. */
    fun weightOf(kind: Kind): Double = when (kind) {
        Kind.BURST_SKIP -> 0.5
        Kind.STOP -> 2.0
        Kind.NORMAL -> 1.0
    }

    /**
     * The tries in a row, per song change. Read by every learner of the same change in any order: once a song is counted,
     * [streakBefore] of that song still answers what it was before it.
     */
    class Tracker {
        private var streak = 0
        private var lastId: String? = null
        private var lastBefore = 0
        private var lastKind = Kind.NORMAL

        fun streakBefore(endedId: String?): Int = if (endedId != null && endedId == lastId) lastBefore else streak

        /** The kind [onEnded] gave [endedId], when it was the last song counted; else null. */
        fun countedKind(endedId: String?): Kind? = if (endedId != null && endedId == lastId) lastKind else null

        /** A song change that was not counted (nothing ended, or the history paused, casting, a guest): the next same id counts again. */
        fun forget() {
            lastId = null
        }

        /** Counts the song [endedId] that ended (once; a second call for the same song changes nothing) and returns its kind. */
        fun onEnded(endedId: String, userSkip: Boolean, natural: Boolean, heardMs: Long, neutral: Boolean): Kind {
            val before = streakBefore(endedId)
            if (endedId != lastId) {
                lastId = endedId
                lastBefore = before
                streak = next(before, userSkip, natural, heardMs, neutral)
                lastKind = if (neutral) Kind.NORMAL else kindOf(before, userSkip, natural, heardMs)
            }
            return lastKind
        }
    }
}
