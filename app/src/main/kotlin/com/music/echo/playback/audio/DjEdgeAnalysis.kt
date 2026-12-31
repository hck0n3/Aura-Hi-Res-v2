package iad1tya.echo.music.playback.audio

import kotlin.math.log10
import kotlin.math.pow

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

    /** Row 1473: «loud» for a hard ending is within this of the body. */
    const val HARD_LOUD_BELOW_BODY_DB = 6f

    /** Row 1473: a hard ending goes from loud to under body − [TAIL_BELOW_BODY_DB] within this many hops (600 ms). */
    const val HARD_DROP_HOPS = 60

    /** Row 1473: the stretch (1 s) before the last loud hop that must still be music at full strength. */
    const val HARD_WINDOW_HOPS = 100

    /** Row 1473: in that stretch, the share of hops within [HARD_BODY_BAND_DB] of the body. */
    const val HARD_WINDOW_SHARE = 0.8f
    const val HARD_BODY_BAND_DB = 12f

    /**
     * Row 1473 (punto 5): 1 when the song ends ABRUPTLY — still at full strength in its last second of music and then
     * under body − [TAIL_BELOW_BODY_DB] within [HARD_DROP_HOPS] (a cut or a final hit, not a fade-out or a ringing
     * chord) — 0 when it does not, -1 when the body cannot be told.
     */
    fun hardEnding(levelsDb: FloatArray, n: Int, histogram: IntArray = IntArray(BINS)): Int {
        val body = bodyDb(levelsDb, n, histogram) ?: return -1
        var lastLoud = -1
        for (i in n - 1 downTo 0) {
            if (levelsDb[i] >= body - HARD_LOUD_BELOW_BODY_DB) {
                lastLoud = i
                break
            }
        }
        if (lastLoud < HARD_WINDOW_HOPS) return 0
        var lastAudible = lastLoud
        for (i in n - 1 downTo lastLoud) {
            if (levelsDb[i] > body - TAIL_BELOW_BODY_DB) {
                lastAudible = i
                break
            }
        }
        if (lastAudible - lastLoud > HARD_DROP_HOPS) return 0
        var full = 0
        for (i in lastLoud - HARD_WINDOW_HOPS + 1..lastLoud) {
            if (levelsDb[i] >= body - HARD_BODY_BAND_DB) full++
        }
        return if (full >= HARD_WINDOW_HOPS * HARD_WINDOW_SHARE) 1 else 0
    }

    private const val SECOND_HOPS = 100
    private const val FALLS_LEAST_SECS = 5
    private const val FALLS_BLOCK_SECS = 3
    private const val FALLS_BACK_DB = 1.5
    private const val FALLS_DEPTH_DB = 12f
    private const val FALLS_HALF_WAY_DB = 3.0

    /**
     * Row 2392: the hop at which the music was last whole, when it goes down from there to its end and for long enough to be
     * missed; -1 = it does not. A quiet farewell that holds its level, or comes back, is not one (row 208). As in Aura for PC (`facts.rs`).
     */
    fun fallsHop(levelsDb: FloatArray, n: Int, histogram: IntArray = IntArray(BINS)): Int {
        val body = bodyDb(levelsDb, n, histogram) ?: return -1
        fun db(from: Int, hops: Int): Double {
            var power = 0.0
            for (i in from until from + hops) power += Math.pow(10.0, levelsDb[i] / 10.0)
            return 10.0 * kotlin.math.log10(power / hops)
        }
        val seconds = DoubleArray(n / SECOND_HOPS) { db(it * SECOND_HOPS, SECOND_HOPS) }
        val whole = seconds.indexOfLast { it >= body - HARD_LOUD_BELOW_BODY_DB } + 1
        val end = seconds.indexOfLast { it > body - TAIL_BELOW_BODY_DB } + 1
        if (whole == 0 || end < whole + FALLS_LEAST_SECS) return -1
        val blocks = DoubleArray((end - whole) / FALLS_BLOCK_SECS) { db((whole + it * FALLS_BLOCK_SECS) * SECOND_HOPS, FALLS_BLOCK_SECS * SECOND_HOPS) }
        var lowest = Double.MAX_VALUE
        for (level in blocks) {
            if (level > lowest + FALLS_BACK_DB) return -1
            lowest = minOf(lowest, level)
        }
        // All along, and not only as the last chord of a quiet farewell dies away.
        val onItsWay = blocks.size == 1 || blocks[blocks.size / 2] <= blocks[0] - FALLS_HALF_WAY_DB
        return if (onItsWay && lowest <= body - FALLS_DEPTH_DB) whole * SECOND_HOPS else -1
    }

    private const val LOUD_BLOCK = 50 // half a second
    private const val LOUD_SOFT_BLOCKS = 16
    private const val LOUD_FULL_BLOCKS = 8
    private const val LOUD_PEAK_BLOCKS = 4

    /** Row 2363: [loudStartHop] needs this many hops of a song's start to say that it has none. */
    const val LOUD_WHOLE_HOPS = 3_000

    /**
     * Row 2363: the hop at which a start that was soft all along becomes the full song, and stays so for four seconds — 5 dB over
     * all that came before it and 3 over its loudest two seconds — or -1. [levelsDb] from the song's first hop. Off the audio thread.
     */
    fun loudStartHop(levelsDb: FloatArray): Int {
        val blocks = levelsDb.size / LOUD_BLOCK
        fun db(from: Int, to: Int): Double {
            var sum = 0.0
            for (i in from * LOUD_BLOCK until to * LOUD_BLOCK) sum += 10.0.pow(levelsDb[i] / 10.0)
            return 10 * log10(sum / ((to - from) * LOUD_BLOCK))
        }
        val first = (0 until blocks).firstOrNull { db(it, it + 1) > SILENCE_DB } ?: return -1
        var best = -1
        var most = 0.0
        for (b in first + LOUD_SOFT_BLOCKS..blocks - LOUD_FULL_BLOCKS) {
            val full = db(b, b + LOUD_FULL_BLOCKS)
            val rise = full - db(first, b)
            if (rise < 5.0 || rise <= most) continue
            if ((first..b - LOUD_PEAK_BLOCKS).any { db(it, it + LOUD_PEAK_BLOCKS) > full - 3.0 }) continue
            best = b * LOUD_BLOCK
            most = rise
        }
        return best
    }

    private fun bin(db: Float): Int = (db - FLOOR_DB).toInt().coerceIn(0, BINS - 1)
}
