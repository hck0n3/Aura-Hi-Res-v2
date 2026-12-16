package iad1tya.echo.music.playback.audio

/**
 * Row 1470 («Transición DJ» profesional, punto 1): where a song's music really ends, from its level every
 * [DjAudioProbe.HOP_SECONDS] over its last stretch (time order, dBFS, one value per hop).
 *
 * The song's BODY is the level it holds most of the time: the [BODY_PERCENTILE] of the hops that are not silence
 * (above [SILENCE_DB]). The music ends at the last hop above body − [TAIL_BELOW_BODY_DB]: what follows is a fade-out,
 * a reverb or a noise floor at least 30 dB under the song, which the -42 dBFS silence detector misses when it sits
 * above -42 dBFS (a hissy or live ending, a long fade on a loud master). 30 dB under the body is the same distance the
 * silence detector already treats as the end on a typical master (body about -12 dBFS against -42 dBFS), so a soft
 * but audible outro (row 208, «los adioses no se cortan») stays inside the music.
 * Pure, allocation-free: the audio thread calls it once, at the end of the stream.
 */
object DjEdgeAnalysis {
    const val BODY_PERCENTILE = 0.8f
    const val TAIL_BELOW_BODY_DB = 30f
    const val SILENCE_DB = -70f
    const val FLOOR_DB = -100f

    /** Fewer audible hops than this (5 s at 10 ms) say nothing reliable about a body level. */
    const val MIN_AUDIBLE_HOPS = 500

    private const val BINS = 100 // 1 dB bins from -100 to 0 dBFS

    /** The body level (dBFS) of [levelsDb]`[0 until n]`, or null with too little audible material. */
    fun bodyDb(levelsDb: FloatArray, n: Int, histogram: IntArray = IntArray(BINS)): Float? {
        if (histogram.size < BINS) return null
        histogram.fill(0, 0, BINS)
        var audible = 0
        for (i in 0 until n) {
            val db = levelsDb[i]
            if (db <= SILENCE_DB) continue
            histogram[bin(db)]++
            audible++
        }
        if (audible < MIN_AUDIBLE_HOPS) return null
        val rank = (audible * BODY_PERCENTILE).toInt()
        var seen = 0
        for (b in 0 until BINS) {
            seen += histogram[b]
            if (seen > rank) return FLOOR_DB + b + 0.5f
        }
        return null
    }

    /**
     * Hops after the last one above body − [TAIL_BELOW_BODY_DB] (0 when the music runs to the last hop), or -1 when
     * the body cannot be told ([bodyDb] null).
     */
    fun relativeTailHops(levelsDb: FloatArray, n: Int, histogram: IntArray = IntArray(BINS)): Int {
        val body = bodyDb(levelsDb, n, histogram) ?: return -1
        val threshold = body - TAIL_BELOW_BODY_DB
        for (i in n - 1 downTo 0) {
            if (levelsDb[i] > threshold) return n - 1 - i
        }
        return -1
    }

    private fun bin(db: Float): Int = (db - FLOOR_DB).toInt().coerceIn(0, BINS - 1)
}
