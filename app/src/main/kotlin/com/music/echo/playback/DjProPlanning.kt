package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjHandover
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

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
    /** Two songs without a beat in common are together for less long: the first of these there is time for, before and after. */
    private val APART_MS = listOf(8_000.0 to 4_000.0, 6_000.0 to 3_000.0, 4_000.0 to 2_000.0, 3_000.0 to 1_500.0)
    private const val APART_BAR_MS = 2_000.0

    /** What is left of [bars] for somebody who jumped near the end of the song. */
    private val SHORTER_BARS = listOf(8.0 to 4.0, 5.0 to 3.0, 4.0 to 2.0, 2.0 to 1.0)

    /** Where a song comes in when nobody has found its strong part, and at most this much of it is left out. */
    private const val ENTER_MS = 30_000.0
    private const val ENTER_SHARE = 0.25

    /** Nearer than this, there is no time left to get a mix ready. */
    const val READY_MS = 3_000.0

    /** Where in a change by hand the songs change hands, and how long the bass takes to: whoever asks for a song wants it soon. */
    val MANUAL = DjHandover(at = 0.4f, bar = 0.2f, blend = false)

    /** A song asked for that is shorter than this starts at its beginning. */
    private const val MANUAL_FROM_MS = 60_000.0

    /** A new song goes on for at least this long after it was let in. */
    private const val PLAY_MS = 45_000.0

    /** The very end of a file is never mixed over: some stop a moment short of it. */
    private const val END_HEADROOM_MS = 250.0

    /** A song shorter than this is not measured: too little of it would be left. */
    const val MIN_SONG_MS = 120_000L

    /** Longer than this it is a session or a podcast, heard whole. */
    const val MAX_SONG_MS = 1_200_000L

    /** Later than this after the planned moment, the mix is not the planned one any more. */
    const val LATE_MS = 1_500.0

    /** The same when their beats did not meet anyway. */
    const val LATE_APART_MS = 5_000.0

    /** The new song goes back to its own tempo over this long. */
    const val EASE_MS = 30_000L

    /** The bars of a mix, before and after the new song takes off: two dance tracks are blended for longer than two sung songs. */
    private fun bars(bpm: Double, club: Boolean): Pair<Double, Double> = when {
        club -> 10.0 to 6.0
        bpm > 110.0 -> 8.0 to 4.0
        else -> 5.0 to 3.0
    }

    /** Where in a song [lengthMs] long (0 = unknown) that nobody has measured it is let in. */
    fun enterMs(lengthMs: Double): Double = if (lengthMs > 0.0) min(ENTER_MS, lengthMs * ENTER_SHARE) else ENTER_MS

    /** Where a song changed to by hand starts, the mix [fadeMs] long, or null: at its beginning. */
    fun manualEnterMs(inc: DjTrackFactsStore.Facts?, lengthMs: Double, fadeMs: Double): Double? {
        if (lengthMs < MANUAL_FROM_MS) return null
        val before = MANUAL.at * fadeMs
        val takeoff = inc?.takeA?.toDouble() ?: -1.0
        return if (takeoff > before && lengthMs - takeoff >= PLAY_MS) takeoff - before else enterMs(lengthMs)
    }

    /**
     * The mix from [out] ([durationMs] long, at [nowMs]) into [inc] ([nextMs] long, 0 = unknown), or null when there is no longer
     * time for any or the new song is too short. What was not measured is made up for: the new song comes in around its second 30
     * and the old one leaves near its end; with little left of the old one, the mix is as short as it takes. [club]: both are
     * electronic. [matchable]: the new one's tempo may be changed.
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
        val end = min(durationMs - max(0L, out.relTailMs), durationMs - END_HEADROOM_MS)
        val solid = if (out.solidZ >= 0L) durationMs - out.solidZ else end
        fun lasts(takeoff: Double, fade: Double) = nextMs <= 0.0 || nextMs - takeoff >= PLAY_MS + fade
        // Never half of a song.
        fun fits(leave: Double, before: Double, inStart: Double) =
            leave - before >= durationMs / 2.0 && nowMs <= leave - before - READY_MS && inStart > 0.0
        fun made(leave: Double, before: Double, after: Double, bar: Double, takeoff: Double, ratio: Double?, bpmOut: Double, bpmIn: Double): DjProPlan {
            val fade = before + after
            return DjProPlan(
                outId, inId, leave - before, fade, takeoff - before * (ratio ?: 1.0), leave, takeoff, ratio, bpmOut, bpmIn,
                DjHandover(at = (before / fade).toFloat(), bar = (bar / fade).toFloat(), blend = club),
            )
        }

        val exit = if (matchable) exit(out, durationMs) else null
        if (exit != null) {
            val (x, phrase) = exit
            val bar = 4.0 * x.beatMs
            val full = bars(60_000.0 / x.beatMs, club)
            for ((b, a) in listOf(full) + SHORTER_BARS.filter { it.first < full.first }) {
                val before = b * bar
                val after = a * bar
                val enter = enter(inc, nextMs, x.beatMs, before) ?: continue
                if (!lasts(enter.takeoffMs, before + after)) continue
                // At the end of a phrase while the music is still whole, or later when that has gone by.
                for (latest in listOf(min(end - after, solid + 100.0), end - after)) for (grain in listOf(phrase, 1.0)) {
                    // A phrase is only known up to where one was found to end; bars go on.
                    val past = ceil((x.anchorMs - latest) / (grain * bar) - 1e-3).let { if (grain > 1.0) max(0.0, it) else it }
                    val leave = x.anchorMs - past * grain * bar
                    if (!fits(leave, before, enter.takeoffMs - before * enter.ratio)) continue
                    return made(leave, before, after, bar, enter.takeoffMs, enter.ratio, 60_000.0 / x.beatMs, 60_000.0 / enter.beatMs)
                }
            }
        }
        for ((before, after) in APART_MS) {
            val takeoff = inc.takeA.toDouble().takeIf { it > before && lasts(it, before + after) } ?: (enterMs(nextMs) + before)
            if (!lasts(takeoff, before + after)) continue
            val leave = listOf(min(end - after, solid), end - after).firstOrNull { fits(it, before, takeoff - before) } ?: continue
            return made(leave, before, after, APART_BAR_MS, takeoff, null, out.exitBpmZ, inc.takeBpmA)
        }
        return null
    }

    /** The beat the old song leaves on, one that ends a phrase, and how many bars its phrases are counted in: 1 when only its beat is known. */
    private fun exit(f: DjTrackFactsStore.Facts, durationMs: Double): Pair<DjBeatPlanning.Pulse, Double>? =
        if (f.solidZ >= 0L && f.exitBpmZ > 0.0) DjBeatPlanning.Pulse(durationMs - f.exitZ, 60_000.0 / f.exitBpmZ, true) to 4.0
        else DjBeatPlanning.pulse(f, durationMs.toLong(), durationMs)?.let { it to 1.0 }

    private class Enter(val beatMs: Double, val ratio: Double, val takeoffMs: Double)

    /** How the new song meets a beat of [beatMs]: its own, how much faster it plays, and where it takes off, [beforeMs] into the mix. */
    private fun enter(f: DjTrackFactsStore.Facts, lengthMs: Double, beatMs: Double, beforeMs: Double): Enter? {
        if (f.takeA >= 0L && f.takeBpmA > 0.0) {
            val ratio = DjBeatPlanning.stretchRatio(60_000.0 / beatMs, f.takeBpmA) ?: return null
            val takeoff = f.takeA.toDouble()
            if (takeoff > beforeMs * ratio && (lengthMs <= 0.0 || lengthMs - takeoff >= PLAY_MS)) return Enter(60_000.0 / f.takeBpmA, ratio, takeoff)
        }
        val at = enterMs(lengthMs)
        val y = DjBeatPlanning.pulse(f, lengthMs.toLong(), at) ?: return null
        val ratio = DjBeatPlanning.stretchRatio(60_000.0 / beatMs, 60_000.0 / y.beatMs) ?: return null
        val bar = 4.0 * y.beatMs
        return Enter(y.beatMs, ratio, y.anchorMs + round((at + beforeMs * ratio - y.anchorMs) / bar) * bar)
    }

    /** How long after each step back to the song's own tempo the next one comes, from a stretch of [ratio]. */
    fun easeStepMs(ratio: Double): Long =
        EASE_MS / ceil(abs(ratio - 1.0) / DjBeatPlanning.EASE_STEP).toLong().coerceAtLeast(1L)
}
