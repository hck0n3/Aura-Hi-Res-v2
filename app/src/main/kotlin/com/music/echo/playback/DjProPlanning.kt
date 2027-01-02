package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjLive
import iad1tya.echo.music.playback.audio.DjRhythm
import iad1tya.echo.music.playback.audio.DjSections
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * Row 2370 («DJ Pro»), one mix: the song [outId] leaves at [leaveMs] of it, when a phrase ends, and [inId], let in on its way at
 * [inStartMs], takes off right there with a strong part ([takeoffMs]). [ratio]: how fast the new one plays, null = their beats do
 * not meet. [live]: how it is played (row 2391), [brief]: as one of two that are together only for a moment (row 2413). Times in ms, media time of each song.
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
    val live: DjLive,
    val brief: Boolean = false,
)

/** Row 2370: the pure decisions of «DJ Pro», the same numbers as in Aura for PC (`crates/player/src/dj/plan.rs`, `pro`). */
internal object DjProPlanning {
    /** What is left of a mix, in bars before and after the songs change hands, for somebody who jumped near the end of the song. */
    private val SHORTER = listOf(4.0 to 4.0, 3.0 to 2.5, 2.0 to 1.0)

    /** The same for two songs without a beat in common, in bars of [APART_BAR_MS]. */
    private val APART = listOf(6.0 to 6.0, 4.0 to 4.0, 3.0 to 2.5, 2.0 to 1.0, 1.5 to 0.75)

    /** Row 2413: the longest of those between two songs that are together only for a moment. */
    private val APART_BRIEF = 3.25 to 3.25
    const val APART_BAR_MS = 2_000.0

    /** Bars in a phrase, and how far from a whole number of bars two ends of a song may be to be counted as one. */
    private const val PHRASE = 4.0
    private const val NEAR_BARS = 0.06

    /** Where a song comes in when nobody has found its strong part, and at most this much of it is left out. */
    private const val ENTER_MS = 30_000.0
    private const val ENTER_SHARE = 0.25

    /**
     * Row 2400 (owner 2027-01-01: «que en el modo DJ pro la canción finalice 20 segundos antes»): about this much of the end of the
     * old song is not played: the mix is over by then, give or take half a phrase. Whoever jumped later than that gets one all the same.
     */
    private const val LEAVE_MS = 20_000.0

    /** Nearer than this, there is no time left to get a mix ready. */
    const val READY_MS = 3_000.0

    /** Row 2409: the least a change by hand lasts: as long as any other mix, or the new song would come in almost at once. */
    const val MIN_MANUAL_MS = 24_000f

    /** Row 2413: the same between two songs that are together only for a moment. */
    const val MIN_MANUAL_BRIEF_MS = 13_000f

    /** Where in one the songs change hands, as in the longest mix ([APART]). */
    private const val MANUAL_AT = 0.5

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

    /** The new song goes back to its own tempo over this many bars. */
    private const val EASE_BARS = 8.0

    /** How a change by hand is played, [fadeMs] long. */
    fun manual(fadeMs: Double): DjLive = (fadeMs / APART_BAR_MS).let { DjLive(MANUAL_AT * it, (1.0 - MANUAL_AT) * it) }

    /** Row 2412: how often the echo of the old song comes back: every three quarters of its beat ([beatMs], 0 = unknown), or of that of the mix. In its media ms. */
    fun echoMs(barMs: Double, beatMs: Double): Double = 0.75 * when {
        beatMs <= 0.0 -> barMs / 4.0
        60_000.0 / beatMs > DjSections.FASTEST -> 2.0 * beatMs
        else -> beatMs
    }

    /** Where in a song [lengthMs] long (0 = unknown) that nobody has measured it is let in. */
    fun enterMs(lengthMs: Double): Double = if (lengthMs > 0.0) min(ENTER_MS, lengthMs * ENTER_SHARE) else ENTER_MS

    /** Where a song changed to by hand starts, the mix [fadeMs] long, or null: at its beginning. */
    fun manualEnterMs(inc: DjTrackFactsStore.Facts?, lengthMs: Double, fadeMs: Double): Double? {
        if (lengthMs < MANUAL_FROM_MS) return null
        val before = MANUAL_AT * fadeMs
        val takeoff = inc?.takeA?.takeIf { it >= 0L }?.let { later(it.toDouble(), before, LATER_MS) }
        return if (takeoff != null && lengthMs - takeoff >= PLAY_MS) takeoff - before else enterMs(lengthMs)
    }

    /**
     * Row 2419: where a song takes off when [beforeMs] of it are to be heard until then: at [takeoffMs], or, when that comes too soon
     * for it, as many phrases later as it takes.
     */
    private fun later(takeoffMs: Double, beforeMs: Double, phraseMs: Double): Double =
        takeoffMs + max(0.0, ceil((beforeMs - takeoffMs) / phraseMs + 1e-3)) * phraseMs

    /** The phrase of a song without a beat: it has none to wait for. */
    private const val LATER_MS = 1_000.0

    /**
     * The mix from [out] ([durationMs] long, at [nowMs]) into [inc] ([nextMs] long, 0 = unknown), or null when there is no longer
     * time for any or the new song is too short. What was not measured is made up for: the new song comes in around its second 30
     * and the old one leaves near its end; with little left of the old one, the mix is as short as it takes. [matchable]: the
     * new one's tempo may be changed; [both]: the old one's too (row 2397); [brief]: they are together only for a moment (row 2413);
     * [oneDrum]: both are merengue; [halves]: see [DjRhythm.byHalves] (row 2425).
     */
    fun plan(
        outId: String,
        inId: String,
        nowMs: Double,
        durationMs: Double,
        nextMs: Double,
        out: DjTrackFactsStore.Facts,
        inc: DjTrackFactsStore.Facts,
        matchable: Boolean,
        both: Boolean = false,
        brief: Boolean = false,
        oneDrum: Boolean = false,
        halves: Boolean = false,
    ): DjProPlan? {
        val end = min(durationMs - max(0L, out.relTailMs), durationMs - END_HEADROOM_MS)
        val solid = if (out.solidZ >= 0L) durationMs - out.solidZ else if (out.fallsZ > 0L) durationMs - out.fallsZ else end
        fun lasts(takeoff: Double, fade: Double) = nextMs <= 0.0 || nextMs - takeoff >= PLAY_MS + fade
        // Never half of a song.
        fun fits(leave: Double, before: Double, inStart: Double) =
            leave - before >= durationMs / 2.0 && nowMs <= leave - before - READY_MS && inStart > 0.0
        fun made(live: DjLive, bar: Double, leave: Double, takeoff: Double, ratio: Double?, bpmOut: Double, bpmIn: Double): DjProPlan {
            val before = live.before * bar
            return DjProPlan(outId, inId, leave - before, live.bars * bar, takeoff - before * (ratio ?: 1.0), leave, takeoff, ratio, bpmOut, bpmIn, live, brief)
        }

        val counted = counted(out, durationMs).second?.let { it to PHRASE }
            ?: DjBeatPlanning.pulse(out, durationMs.toLong(), durationMs)?.let { slow(it) to 1.0 }
        val enter = if (counted == null) null else enter(inc, nextMs, counted.first, both, oneDrum, halves)
        val ratio = if (counted == null || enter == null) null
            else DjBeatPlanning.stretchRatio(60_000.0 / counted.first.beatMs, 60_000.0 / enter.beatMs, both)?.takeIf { matchable || it == 1.0 }
        val bar = counted?.let { 4.0 * it.first.beatMs } ?: APART_BAR_MS
        val full = if (brief) DjLive.brief(bar) else DjLive.of(bar)
        val most = if (brief) APART_BRIEF else APART.first()
        val lengths = listOf(full.before to full.after) + SHORTER.filter { it.first < full.before }
        if (counted != null && enter != null && ratio != null) {
            val (x, phrase) = counted
            for ((before, after) in lengths) {
                val live = DjLive(before, after)
                val takeoff = enter.takeoffMs(before * bar * ratio)
                if (!lasts(takeoff, live.bars * bar)) continue
                // At the end of a phrase while the music is still whole, or later when that has gone by.
                val whole = min(end - after * bar, solid - after * bar + 100.0)
                for (latest in listOf(null, whole, end - after * bar)) for (grain in listOf(phrase, 1.0)) {
                    val leave = onGrid(latest ?: min(whole, durationMs - LEAVE_MS - after * bar + grain * bar / 2.0), x.anchorMs, grain * bar)
                    if (!fits(leave, before * bar, takeoff - before * bar * ratio)) continue
                    return made(live, bar, leave, takeoff, ratio, 60_000.0 / x.beatMs, 60_000.0 / enter.beatMs)
                }
            }
        }
        // No beat in common: the old song still leaves when a phrase of it ends.
        val own = if (counted == null) emptyList() else lengths.map { Triple(it, bar, counted.second * bar) }
        for ((length, barMs, phraseMs) in own + (listOf(most) + APART.filter { it.first < most.first }).map { Triple(it, APART_BAR_MS, 0.0) }) {
            val before = length.first * barMs
            val after = length.second * barMs
            val takeoff = inc.takeA.takeIf { it >= 0L }?.let { later(it.toDouble(), before, LATER_MS) }?.takeIf { lasts(it, before + after) } ?: (enterMs(nextMs) + before)
            if (!lasts(takeoff, before + after)) continue
            val whole = min(end - after, solid - after)
            val leave = listOf(min(whole, durationMs - LEAVE_MS - after + phraseMs / 2.0), whole, end - after)
                .map { if (phraseMs > 0.0 && counted != null) onGrid(it, counted.first.anchorMs, phraseMs) else it }
                .firstOrNull { fits(it, before, takeoff - before) } ?: continue
            return made(DjLive(length.first, length.second, apart = true), barMs, leave, takeoff, null, counted?.let { 60_000.0 / it.first.beatMs } ?: 0.0, inc.takeBpmA)
        }
        return null
    }

    /** The last point of a grid of [periodMs] through [anchorMs] at or before [ms]. */
    private fun onGrid(ms: Double, anchorMs: Double, periodMs: Double): Double = anchorMs + floor((ms - anchorMs) / periodMs + 1e-3) * periodMs

    /** A fast song is counted at half its beat, as where «DJ Pro» measures it. */
    private fun slow(p: DjBeatPlanning.Pulse): DjBeatPlanning.Pulse =
        if (60_000.0 / p.beatMs > DjSections.FASTEST) DjBeatPlanning.Pulse(p.anchorMs, 2.0 * p.beatMs, p.bar) else p

    /**
     * Row 2391: the bars of the two ends of a song as «DJ Pro» counted them ([DjSections]), on the first of a phrase each, put together
     * when it keeps one tempo all along: then its phrases are those of its start. [durationMs]: 0 = unknown.
     */
    internal fun counted(f: DjTrackFactsStore.Facts, durationMs: Double): Pair<DjBeatPlanning.Pulse?, DjBeatPlanning.Pulse?> {
        val a = if (f.takeA >= 0L && f.takeBpmA > 0.0) DjBeatPlanning.Pulse(f.takeA.toDouble(), 60_000.0 / f.takeBpmA, true, f.takesA) else null
        val b = if (durationMs > 0.0 && f.solidZ >= 0L && f.exitBpmZ > 0.0) DjBeatPlanning.Pulse(durationMs - f.exitZ, 60_000.0 / f.exitBpmZ, true, f.leavesZ) else null
        if (b == null) return a to a?.takeIf { f.solidZ >= 0L && f.keptZ == 1 }
        val bar = 4.0 * b.beatMs
        if (a == null) {
            if (f.takeA < 0L || f.keptA != 1) return null to b
            return DjBeatPlanning.Pulse(b.anchorMs - round((b.anchorMs - f.takeA) / bar) * bar, b.beatMs, true, b.figure) to b
        }
        val bars = (b.anchorMs - a.anchorMs) / (2.0 * (a.beatMs + b.beatMs))
        if (abs(bars - round(bars)) > NEAR_BARS) return a to b
        return a to DjBeatPlanning.Pulse(b.anchorMs - round(bars).mod(PHRASE) * bar, b.beatMs, true, b.figure)
    }

    /** Row 2425: no merengue has beats this long: it was counted at half its speed ([DjSections]). */
    private const val HALVED_MS = 600.0

    /** The beat of the new song, and where it takes off when the mix has let [beforeMs] of it be heard. */
    private class Enter(val beatMs: Double, val takeoffMs: (Double) -> Double)

    /** Row 2425: its drums on those of the old one, [out]. */
    private fun enter(f: DjTrackFactsStore.Facts, lengthMs: Double, out: DjBeatPlanning.Pulse, both: Boolean, oneDrum: Boolean, halves: Boolean): Enter? {
        val y = counted(f, f.durationMs.toDouble()).first
        if (y != null && (lengthMs <= 0.0 || lengthMs - y.anchorMs >= PLAY_MS)) {
            val ratio = DjBeatPlanning.stretchRatio(60_000.0 / out.beatMs, 60_000.0 / y.beatMs, both)
            val turn = if (!halves || ratio == null || abs(y.beatMs / (out.beatMs * ratio) - 1.0) >= 0.01) null
                else DjRhythm.turnBy(out.figure, y.figure, if (oneDrum && min(out.beatMs, y.beatMs) > HALVED_MS) 1 else 2)
            val at = y.anchorMs + (turn ?: 0) * y.beatMs
            return Enter(y.beatMs) { later(at, it, 4.0 * PHRASE * y.beatMs) }
        }
        val at = enterMs(lengthMs)
        val near = DjBeatPlanning.pulse(f, lengthMs.toLong(), at)?.let(::slow) ?: return null
        val bar = 4.0 * near.beatMs
        return Enter(near.beatMs) { near.anchorMs + round((at + it - near.anchorMs) / bar) * bar }
    }

    /** How long after each step back to the song's own tempo the next one comes, from a stretch of [ratio], for bars of [barMs]. */
    fun easeStepMs(ratio: Double, barMs: Double): Long =
        (EASE_BARS * barMs).toLong() / ceil(abs(ratio - 1.0) / DjBeatPlanning.EASE_STEP).toLong().coerceAtLeast(1L)
}
