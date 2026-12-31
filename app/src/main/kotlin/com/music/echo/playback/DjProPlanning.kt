package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjHandover
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Row 2370 («DJ Pro»), one mix: the song [outId] leaves at [leaveMs] of it, when a phrase ends, and [inId], let in on its way at
 * [inStartMs], takes off right there with a strong part ([takeoffMs]). [ratio]: how fast the new one plays, null = their beats do
 * not meet. Times in ms, media time of each song.
 */
internal class DjProPlan(
    val outId: String,
    val inId: String,
    val startMs: Double,
    val fadeMs: Double,
    val inStartMs: Double,
    val leaveMs: Double,
    val takeoffMs: Double,
    val ratio: Double?,
    val bpmOut: Double,
    val bpmIn: Double,
    val handover: DjHandover,
)

/** Row 2370: the pure decisions of «DJ Pro», the same numbers as in Aura for PC (`crates/player/src/dj/plan.rs`, `pro`). */
internal object DjProPlanning {
    /** Two songs without a beat in common are together for less long. */
    private const val APART_BEFORE_MS = 8_000.0
    private const val APART_AFTER_MS = 4_000.0
    private const val APART_BAR_MS = 2_000.0

    /** A new song goes on for at least this long after it was let in. */
    private const val PLAY_MS = 45_000.0

    /** The very end of a file is never mixed over: some stop a moment short of it. */
    private const val END_HEADROOM_MS = 250.0

    /** A song shorter than this is not measured: too little of it would be left. */
    const val MIN_SONG_MS = 120_000L

    /** Later than this after the planned moment, the mix is not the planned one any more. */
    const val LATE_MS = 1_500.0

    /** The new song goes back to its own tempo over this long. */
    const val EASE_MS = 30_000L

    /** The bars of a mix, before and after the new song takes off: two dance tracks are blended for longer than two sung songs. */
    private fun bars(bpm: Double, club: Boolean): Pair<Double, Double> = when {
        club -> 10.0 to 6.0
        bpm > 110.0 -> 8.0 to 4.0
        else -> 5.0 to 3.0
    }

    /**
     * The mix from [out] ([durationMs] long, at [nowMs]) into [inc] ([nextMs] long, 0 = unknown), or null when too little is known
     * of either or there is no time for it any more. [club]: both are electronic. [matchable]: the new one's tempo may be changed.
     */
    fun plan(
        outId: String,
        inId: String,
        nowMs: Double,
        durationMs: Double,
        nextMs: Double,
        out: DjTrackFactsStore.Facts,
        inc: DjTrackFactsStore.Facts,
        club: Boolean,
        matchable: Boolean,
    ): DjProPlan? {
        if (out.solidZ < 0L || inc.takeA < 0L) return null
        val end = min(durationMs - max(0L, out.relTailMs), durationMs - END_HEADROOM_MS)
        val solid = durationMs - out.solidZ
        val takeoff = inc.takeA.toDouble()
        val ratio = if (matchable) DjBeatPlanning.stretchRatio(out.exitBpmZ, inc.takeBpmA) else null
        val leave: Double
        val before: Double
        val after: Double
        val bar: Double
        if (ratio != null) {
            bar = 240_000.0 / out.exitBpmZ
            val (b, a) = bars(out.exitBpmZ, club)
            before = b * bar
            after = a * bar
            // The last phrase that ends with the music still whole and room for the rest of the mix.
            val phrase = durationMs - out.exitZ
            val late = phrase - min(end - after, solid + 100.0)
            leave = phrase - max(0.0, ceil(late / (4.0 * bar) - 1e-3)) * 4.0 * bar
        } else {
            bar = APART_BAR_MS
            before = APART_BEFORE_MS
            after = APART_AFTER_MS
            leave = min(end - after, solid)
        }
        val start = leave - before
        val fade = before + after
        val inStart = takeoff - before * (ratio ?: 1.0)
        // Never what the user has just jumped to, nor half of a song.
        if (start < durationMs / 2.0 || nowMs > start + 50.0 || inStart <= 0.0) return null
        if (nextMs > 0.0 && nextMs - takeoff < PLAY_MS + fade) return null
        return DjProPlan(
            outId, inId, start, fade, inStart, leave, takeoff, ratio, out.exitBpmZ, inc.takeBpmA,
            DjHandover(at = (before / fade).toFloat(), bar = (bar / fade).toFloat(), blend = club),
        )
    }

    /** How long after each step back to the song's own tempo the next one comes, from a stretch of [ratio]. */
    fun easeStepMs(ratio: Double): Long =
        EASE_MS / ceil(abs(ratio - 1.0) / DjBeatPlanning.EASE_STEP).toLong().coerceAtLeast(1L)
}
