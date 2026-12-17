package iad1tya.echo.music.playback.audio

import kotlin.math.log10

/**
 * Row 1586 (owner, 2.0.76-beta5, «punto medio»): tells a MASTERED FADE-OUT of full-energy music (the chorus repeating
 * while the level slides down steadily) from a soft farewell (piano or reverb decay, a solo voice, a ballad ending), which
 * row 208 protects. Only the fade-out lets the automatic mix start earlier and last longer (CrossfadePlanning).
 *
 * Fed by [SilenceDetectorAudioProcessor] with one ~100 ms block at a time (its mean square, 0..1 of full scale): ten
 * blocks make a one-second segment, whose level is the mean of its blocks in dB. A fade-out episode starts when, over
 * the last [HISTORY] segments:
 *  - the music was at its normal level a few seconds ago (one of the older five segments within [FULL_BAND_DB] of the
 *    song's own reference, a slow average of its loud segments) — a soft section that was already quiet never counts;
 *  - it has fallen since then, steadily: at least [MIN_FALL_DB] over the last four seconds, at least [STEADY_STEPS] of
 *    those four one-second steps falling by [MIN_STEP_FALL_DB] or more, none rising by more than [MAX_STEP_RISE_DB] and
 *    none falling by more than [MAX_STEP_FALL_DB] (a sudden drop to a quiet verse or an abrupt stop is not a fade);
 *  - it is now clearly below the song's level ([MIN_DEPTH_DB]) and still audible ([AUDIBLE_FLOOR_DB]);
 *  - the music still has beats in it: at least [MIN_RISES] blocks over the last four seconds rose by [RISE_DB] or more
 *    against the block before. A fade keeps the rhythm (it scales every block alike); a decaying chord has none.
 * The episode ends (and may start again later) when the level climbs back [RECOVER_DB] over its lowest point: that was
 * a dip, not the end. Every number here is a design choice, not a measurement [NO VERIFICADO on real songs].
 *
 * Audio thread writes, main thread reads [fadingOut]. Ten segment updates per ten seconds of audio, a log10 per block:
 * nothing per frame beyond the caller's multiply-add.
 */
class FadeOutTracker {

    @Volatile
    var fadingOut: Boolean = false
        private set

    private var refDb = Float.NaN
    private var refSegments = 0
    private var prevBlockDb = Float.NaN
    private var segSum = 0f
    private var segBlocks = 0
    private var segRises = 0
    private val segDb = FloatArray(HISTORY)
    private val segRise = IntArray(HISTORY)
    private var segCount = 0
    private var episodeMinDb = 0f

    /** One ~100 ms block of mean-square level. True only on the block that starts a fade-out episode. */
    fun onBlock(meanSquare: Float): Boolean {
        val db = if (meanSquare > 1e-12f) 10f * log10(meanSquare) else SILENT_DB
        if (!prevBlockDb.isNaN() && db - prevBlockDb >= RISE_DB) segRises++
        prevBlockDb = db
        segSum += db
        segBlocks++
        if (segBlocks < BLOCKS_PER_SEGMENT) return false
        val s = segSum / segBlocks
        val rises = segRises
        segSum = 0f
        segBlocks = 0
        segRises = 0
        return onSegment(s, rises)
    }

    private fun onSegment(s: Float, rises: Int): Boolean {
        System.arraycopy(segDb, 1, segDb, 0, HISTORY - 1)
        System.arraycopy(segRise, 1, segRise, 0, HISTORY - 1)
        segDb[HISTORY - 1] = s
        segRise[HISTORY - 1] = rises
        if (segCount < HISTORY) segCount++
        if (s >= AUDIBLE_FLOOR_DB) {
            if (refDb.isNaN()) {
                refDb = s
                refSegments = 1
            } else if (s >= refDb - REF_BAND_DB) {
                refDb += (s - refDb) * REF_EMA
                refSegments++
            }
        }
        if (fadingOut) {
            if (s < episodeMinDb) episodeMinDb = s
            if (s - episodeMinDb >= RECOVER_DB) fadingOut = false
            // Review of row 1586: a fade keeps falling; a level that settles (a quiet coda after a decrescendo) is a
            // soft ending, which row 208 keeps whole.
            if (segDb[HISTORY - 1 - FALL_SEGMENTS] - s < MIN_FALL_DB) fadingOut = false
            return false
        }
        if (!looksLikeFadeOut()) return false
        fadingOut = true
        episodeMinDb = s
        return true
    }

    private fun looksLikeFadeOut(): Boolean {
        if (segCount < HISTORY || refSegments < MIN_REF_SEGMENTS) return false
        val ref = refDb
        val now = segDb[HISTORY - 1]
        if (now < AUDIBLE_FLOOR_DB || now > ref - MIN_DEPTH_DB) return false
        var fullBefore = false
        for (i in 0..HISTORY - 1 - FALL_SEGMENTS) if (segDb[i] >= ref - FULL_BAND_DB) fullBefore = true
        if (!fullBefore) return false
        val fallStart = HISTORY - 1 - FALL_SEGMENTS
        if (segDb[fallStart] - now < MIN_FALL_DB) return false
        var steady = 0
        var rises = 0
        for (i in fallStart + 1 until HISTORY) {
            val step = segDb[i] - segDb[i - 1]
            if (step > MAX_STEP_RISE_DB || -step > MAX_STEP_FALL_DB) return false
            if (-step >= MIN_STEP_FALL_DB) steady++
            rises += segRise[i]
        }
        return steady >= STEADY_STEPS && rises >= MIN_RISES
    }

    /** A seek or flush: the history and the episode go, the song's reference level stays. */
    fun clearEpisode() {
        fadingOut = false
        prevBlockDb = Float.NaN
        segSum = 0f
        segBlocks = 0
        segRises = 0
        segCount = 0
    }

    /** A new song: everything goes, its reference included. */
    fun reset() {
        clearEpisode()
        refDb = Float.NaN
        refSegments = 0
    }

    companion object {
        /** A block is 1/[BLOCKS_PER_SECOND] s of audio. */
        const val BLOCKS_PER_SECOND = 10
        const val BLOCKS_PER_SEGMENT = 10
        const val HISTORY = 9
        const val FALL_SEGMENTS = 4
        const val SILENT_DB = -120f
        const val AUDIBLE_FLOOR_DB = -60f
        const val REF_BAND_DB = 6f
        const val REF_EMA = 0.1f
        const val MIN_REF_SEGMENTS = 10
        const val FULL_BAND_DB = 3f
        const val MIN_DEPTH_DB = 6f
        const val MIN_FALL_DB = 3f
        const val MIN_STEP_FALL_DB = 0.5f
        const val STEADY_STEPS = 3
        const val MAX_STEP_RISE_DB = 1f
        const val MAX_STEP_FALL_DB = 12f
        const val RISE_DB = 1.5f
        const val MIN_RISES = 4
        const val RECOVER_DB = 4f
    }
}
