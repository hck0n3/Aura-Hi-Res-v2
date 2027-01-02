package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjBeatAnalysis
import iad1tya.echo.music.playback.audio.DjRhythm
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln

/**
 * Row 1474 («Transición DJ» profesional, punto 4, beat matching): the pure decisions, kept apart for unit tests.
 * All times in ms. «Media» times are positions inside a song; «real» times are wall-clock. The outgoing song plays at
 * 1.0 (its media time is real time); the incoming one plays at the stretch [BeatPlan.ratio], so [BeatPlan.ratio] media
 * ms of it pass per real ms. The pitch is never changed (media3's Sonic keeps it).
 */
internal object DjBeatPlanning {
    /** Alone, the incoming song is stretched by at most this share (row 2396: ±15 %; row 2338: 10, was 8). */
    const val MAX_STRETCH = 0.15

    /**
     * Row 2397 (owner 2027-01-01: «que Aura le baje o le suba la velocidad a las canciones mientras está haciendo la transición para que
     * todo quede check, como hacen los DJ»): when both songs can be moved, tempos up to this many times apart are matched. The mix starts
     * at the tempo of the old song and ends at that of the new one: each is at most about 17 % off when both are heard, as they change hands,
     * and neither when it is alone.
     */
    const val RIDE_MOST = 1.35

    /** Nearer than this only the new one is moved, as always. */
    const val RIDE_FROM = 1.045

    /** The tempo goes from one to the other in steps of about this share: each is a drain of media3's chain (row 1483). */
    private const val RIDE_STEP = 0.025

    /** Whether the tempo of a mix goes from one song's to the other's, for a new song that starts at [ratio]. */
    fun rides(ratio: Double): Boolean = abs(ln(ratio)) > ln(RIDE_FROM)

    /**
     * How fast the old song goes at the share [p] of the mix, for one where the songs change hands at [changeAt]; the new one goes [ratio]
     * times as fast, which at the end is its own speed.
     */
    fun rideSpeed(ratio: Double, p: Double, changeAt: Double): Double {
        fun part(from: Double, to: Double) = ((p - from) / (to - from)).coerceIn(0.0, 1.0).let { it * it * (3.0 - 2.0 * it) }
        val steps = ceil(abs(ln(ratio)) / RIDE_STEP).coerceAtLeast(1.0)
        val way = kotlin.math.round((part(0.05, changeAt) + part(changeAt, 0.93)) / 2.0 * steps) / steps
        return exp(-ln(ratio) * way)
    }

    /** Closer than this to 1.0 is played at 1.0: no stretch to hear, nothing to ease back. */
    const val MIN_STRETCH = 0.002

    /**
     * The first phase check runs this long after the incoming song starts (both players settled), while it is still quiet; row
     * 2338 (was one check at 1.5 s): then again, [PHASE_CHECKS] in all, each [PHASE_AGAIN_MS] after the last correction is over
     * (it is heard, and read, once the audio track has played what it held).
     */
    const val PHASE_CHECK_MS = 1_000L
    const val PHASE_CHECKS = 4
    const val PHASE_AGAIN_MS = 1_200L

    /** Under this phase error nothing is corrected (inaudible as a flam). */
    const val PHASE_OK_MS = 8.0

    /** Row 2345: once both songs are heard, only over this: each correction drains the chain twice, which can tick. */
    const val PHASE_STAY_MS = 15.0

    /** Row 2345: the middle one of this many readings, as in Aura for PC: a single one is off by several ms. */
    const val PHASE_READINGS = 5
    const val PHASE_READING_GAP_MS = 40L

    /** The correction speeds the incoming up or down by at most this share for [NUDGE_MAX_MS] at most. */
    const val NUDGE_SHARE = 0.03
    const val NUDGE_MAX_MS = 2_000L

    /** Row 2338: and by this one at the first check, when the incoming song is hardly heard yet: up to 240 ms are pulled in. */
    const val NUDGE_QUIET_SHARE = 0.06

    /** Row 2405: how long the incoming song plays unheard to be put on the beat, when it is looked at, and how much its speed moves. */
    const val LEAD_MS = 2_000L
    const val LEAD_CHECK_MS = 700L
    const val SILENT_SHARE = 0.35
    const val LEAD_LEAST_MS = 300L

    /** Row 2405: further than this from where it should be, the new song is moved there first. */
    const val LEAD_OFF_MS = 250L

    const val NUDGE_QUIET_MAX_MS = 4_000L

    /**
     * After the blend the tempo goes back to 1.0 in steps of at most this share, one every [EASE_STEP_MS]. Row 1483:
     * few, larger steps — each speed change is a drain of media3's chain, which can tick.
     */
    const val EASE_STEP = 0.02f
    const val EASE_STEP_MS = 1_000L

    /**
     * Row 1483: the way back starts once the outgoing song is this quiet (player volume) or gone — its beat no longer
     * heard against the incoming one, while the blend may still be finishing.
     */
    const val EASE_START_OUT_VOLUME = 0.1f

    /**
     * The stretch that brings [bpmIn] to [bpmOut] (the incoming read at its own tempo, half or double — a beat grid
     * read at half tempo is the same grid every other beat), or null when none is within [MAX_STRETCH] ([RIDE_MOST] when both can be
     * moved, [both]) or either tempo is unknown. 1.0 when the two already match.
     */
    fun stretchRatio(bpmOut: Double, bpmIn: Double, both: Boolean = false): Double? {
        if (bpmOut <= 0.0 || bpmIn <= 0.0) return null
        var best: Double? = null
        for (m in doubleArrayOf(1.0, 2.0, 0.5)) {
            val r = bpmOut / (bpmIn * m)
            val near = abs(r - 1.0) <= MAX_STRETCH || both && abs(ln(r)) <= ln(RIDE_MOST)
            if (near && (best == null || abs(ln(r)) < abs(ln(best)))) best = r
        }
        return best?.let { if (abs(it - 1.0) < MIN_STRETCH) 1.0 else it }
    }

    /**
     * How far (ms, ± half an [alignPeriodMs]) to move the moment the incoming song starts, planned at outgoing media
     * time [t0Ms], so that its grid point [inAnchorMs] (or the first one after its start [inStartMs], every
     * [inPeriodMs] media ms) lands on an outgoing one ([outAnchorMs] + k · [alignPeriodMs]).
     */
    fun triggerShiftMs(
        t0Ms: Double,
        outAnchorMs: Double,
        alignPeriodMs: Double,
        inStartMs: Double,
        inAnchorMs: Double,
        inPeriodMs: Double,
        ratio: Double,
    ): Double {
        if (alignPeriodMs <= 0.0 || inPeriodMs <= 0.0 || ratio <= 0.0) return 0.0
        val k = ceil((inStartMs - inAnchorMs) / inPeriodMs)
        val firstIn = inAnchorMs + k * inPeriodMs
        val landsAt = t0Ms + (firstIn - inStartMs) / ratio
        return wrap(outAnchorMs - landsAt, alignPeriodMs)
    }

    /**
     * The incoming song's beat ahead (+) or behind (−) the outgoing one's, in real ms, from both positions read at the
     * same instant. Both grids are compared on the finer of their two beat periods ([outBeatMs] real, [inBeatMediaMs]
     * media / [ratio] real).
     */
    fun phaseErrorMs(
        outPosMs: Double,
        outAnchorMs: Double,
        outBeatMs: Double,
        inPosMs: Double,
        inAnchorMs: Double,
        inBeatMediaMs: Double,
        ratio: Double,
    ): Double {
        val fine = minOf(outBeatMs, inBeatMediaMs / ratio)
        if (fine <= 0.0) return 0.0
        val outPhase = mod(outPosMs - outAnchorMs, fine)
        val inPhase = mod((inPosMs - inAnchorMs) / ratio, fine)
        return wrap(inPhase - outPhase, fine)
    }

    /**
     * The correction for a phase error [errorMs]: the speed factor on top of the stretch and how long it lasts, or null
     * when none is needed. An incoming song ahead slows down a little, one behind speeds up: (factor − 1) · duration
     * = −error. [quiet]: the incoming song is hardly heard yet (row 2338).
     */
    fun nudge(errorMs: Double, quiet: Boolean = false, okMs: Double = PHASE_OK_MS): Pair<Double, Long>? {
        if (abs(errorMs) < okMs) return null
        val most = if (quiet) NUDGE_QUIET_SHARE else NUDGE_SHARE
        val durationMs = (abs(errorMs) / most).coerceAtMost((if (quiet) NUDGE_QUIET_MAX_MS else NUDGE_MAX_MS).toDouble())
        val share = -errorMs / durationMs
        if (abs(share) > most + 1e-9) return null // too far off to pull in during the blend
        return Pair(1.0 + share, durationMs.toLong())
    }

    /** Row 2405: the same while the incoming song is not heard at all: quickly, as no one hears its speed. */
    fun silentNudge(errorMs: Double, leadMs: Long): Pair<Double, Long>? {
        // What is changed now is heard once the audio track has played what it holds. The rest, if any, goes as always.
        val most = leadMs - LEAD_CHECK_MS - (PHASE_READINGS - 1) * PHASE_READING_GAP_MS - ManualDjTransition.SINK_LATENCY_MS
        if (abs(errorMs) < PHASE_OK_MS || most < LEAD_LEAST_MS) return null
        return Pair(1.0 - (if (errorMs > 0) SILENT_SHARE else -SILENT_SHARE), (abs(errorMs) / SILENT_SHARE).toLong().coerceAtMost(most))
    }

    /**
     * Row 2405: where the incoming song starts to play, in its own ms, to be heard from [inStartMs] on after [LEAD_MS] in silence.
     * A song without that much before it is heard from the first bar (of [barMs]) that leaves it.
     */
    fun silentStartMs(inStartMs: Double, ratio: Double, barMs: Double): Double {
        val at = inStartMs - LEAD_MS * ratio
        return if (at >= 0.0) at else at + ceil(-at / barMs) * barMs
    }

    /** The next tempo on the way back from [speed] to 1.0 (1.0 itself once within one step). */
    fun easeStep(speed: Float): Float =
        when {
            abs(speed - 1f) <= EASE_STEP -> 1f
            speed > 1f -> speed - EASE_STEP
            else -> speed + EASE_STEP
        }

    /**
     * A tail measure's last grid point (a downbeat when [beat] has its bar), in ms before the end of the stream: the
     * measure's [hops] hops of [hopMs] end [endAfterLastHopMs] before it.
     */
    fun lastBeatBeforeEndMs(beat: DjBeatAnalysis.Beat, hops: Int, hopMs: Double, endAfterLastHopMs: Double): Double {
        val hopsMs = hops * hopMs
        if (beat.bent) return hopsMs + endAfterLastHopMs - beat.firstBeatMs // row 2393: its beat is told there, and no further
        val step = 60_000.0 / beat.bpm * (if (beat.bar) 4 else 1)
        val last = beat.firstBeatMs + floor((hopsMs - beat.firstBeatMs) / step) * step
        return hopsMs + endAfterLastHopMs - last
    }

    /**
     * Owner 2026-12-21 («Pareja + frases»): DJs bring a song in at the start of a phrase, not just of a bar. Pop, urban and dance
     * music runs in phrases of [PHRASE_BARS] bars, and a song's last downbeat of music ([lastGridPointAtOrBefore]) opens its final one, so the
     * outgoing phrases start every [PHRASE_BARS] bars counted back from it; the incoming song's first downbeat after its start
     * opens its first phrase. [NO VERIFICADO on real songs: a song that ends mid-phrase or has an odd-length intro is not
     * placed on its phrase — it is still placed on the bar, as before.]
     */
    const val PHRASE_BARS = 8

    /** At most this many bars earlier than the bar-aligned start (half a phrase): a phrase further away keeps the bar alignment. */
    const val PHRASE_MAX_EARLY_BARS = 4

    /**
     * How much earlier (ms, ≥ 0) than the bar-aligned start ([shiftMs] from [triggerShiftMs], same arguments) the incoming song
     * starts so its first downbeat lands on an outgoing phrase start, or 0: already on one, more than [PHRASE_MAX_EARLY_BARS]
     * bars away, a bar unknown ([barMs] ≤ 0), or the whole move earlier than the trigger planned before the alignment
     * (bar and phrase together) more than [roomMs] — the room the caller has to stretch the blend to the song's end, so
     * starting earlier never cuts its ending (rows 208, 1618). Never later: a later start would.
     */
    fun phraseEarlyMs(
        t0Ms: Double,
        outAnchorMs: Double,
        barMs: Double,
        inStartMs: Double,
        inAnchorMs: Double,
        inBarMediaMs: Double,
        ratio: Double,
        shiftMs: Double,
        roomMs: Long,
    ): Long {
        if (barMs <= 0.0 || inBarMediaMs <= 0.0 || ratio <= 0.0 || roomMs <= 0L) return 0L
        val k = ceil((inStartMs - inAnchorMs) / inBarMediaMs)
        val firstIn = inAnchorMs + k * inBarMediaMs
        val landsAt = t0Ms + shiftMs + (firstIn - inStartMs) / ratio
        val barsBeforeEnd = kotlin.math.round((outAnchorMs - landsAt) / barMs).toLong()
        if (barsBeforeEnd <= 0L) return 0L
        val extraBars = Math.floorMod(-barsBeforeEnd, PHRASE_BARS.toLong())
        if (extraBars == 0L || extraBars > PHRASE_MAX_EARLY_BARS) return 0L
        val earlyMs = extraBars * barMs
        val totalEarly = earlyMs - minOf(shiftMs, 0.0)
        if (totalEarly > roomMs) return 0L
        return kotlin.math.round(earlyMs).toLong()
    }

    /**
     * Owner 2026-12-21 (review): the last point of a grid ([anchorMs] + k · [periodMs]) at or before [limitMs], or -1 when the
     * grid or the limit is not usable. The outgoing anchor of a tail measure is the grid's last point before the end of the
     * STREAM, which can sit in a silent or quiet tail; its phrases are counted from the last downbeat of the music instead.
     */
    fun lastGridPointAtOrBefore(anchorMs: Double, periodMs: Double, limitMs: Double): Double {
        if (periodMs <= 0.0 || limitMs <= 0.0) return -1.0
        val p = anchorMs - ceil((anchorMs - limitMs) / periodMs) * periodMs
        return if (p < 0.0) -1.0 else p
    }

    /** Row 2338: the beats around some place of a song, in its own ms; the anchor is the first of a bar when [bar]. Row 2425: [figure], what its drums draw from there on ([DjRhythm.figure]), "" when not known. */
    class Pulse(val anchorMs: Double, val beatMs: Double, val bar: Boolean, val figure: String = "")

    /** How far from the ends of a song the beats measured there are trusted, when the two do not say it keeps one tempo all along. */
    const val NEAR_START_MS = 35_000.0
    const val NEAR_END_MS = 65_000.0

    /** Row 2393: the same for a song that speeds up and slows down. */
    const val NEAR_BENT_MS = 16_000.0

    /**
     * Row 2338: the beats of a song at [atMs], anywhere in it, from what was measured at its two ends ([durationMs] 0 = unknown),
     * or null. A song whose ends agree on the tempo, with a whole number of beats between them, has the same beat in between.
     */
    fun pulse(f: DjTrackFactsStore.Facts, durationMs: Long, atMs: Double): Pulse? {
        val found = beatAt(f, durationMs, atMs) ?: return null
        // Row 2425: the drums «DJ Pro» heard, of the end of the song that is closer, told from this anchor on.
        val ends = listOfNotNull(
            if (f.takesA.isNotEmpty() && f.takeA >= 0L && f.takeBpmA > 0.0) Pulse(f.takeA.toDouble(), 60_000.0 / f.takeBpmA, true, f.takesA) else null,
            if (f.leavesZ.isNotEmpty() && durationMs > 0L && f.exitBpmZ > 0.0) Pulse((durationMs - f.exitZ).toDouble(), 60_000.0 / f.exitBpmZ, true, f.leavesZ) else null,
        )
        val drums = ends.minByOrNull { abs(it.anchorMs - atMs) } ?: return found
        val beats = (found.anchorMs - drums.anchorMs) / drums.beatMs
        if (abs(drums.beatMs / found.beatMs - 1.0) >= 0.01 || abs(beats - kotlin.math.round(beats)) >= 0.2) return found
        return Pulse(found.anchorMs, found.beatMs, found.bar, DjRhythm.turned(drums.figure, kotlin.math.round(beats).toInt()))
    }

    /**
     * Row 2425: [out] and [inc], the new one played at [ratio], with the drums of one on those of the other: the anchor of the new one
     * is moved on to where its bar begins as that of the old one does. As they are when their drums do not say, or when their bars are
     * known for sure: not [halves] ([DjRhythm.byHalves]).
     */
    fun onDrums(out: Pulse, inc: Pulse, ratio: Double, halves: Boolean): Pair<Pulse, Pulse> {
        if (abs(inc.beatMs / (out.beatMs * ratio) - 1.0) >= 0.01 || !halves && out.bar && inc.bar) return out to inc
        val turn = DjRhythm.turn(out.figure, inc.figure, out.bar && inc.bar) ?: return out to inc
        return Pulse(out.anchorMs, out.beatMs, true, out.figure) to Pulse(inc.anchorMs + turn * inc.beatMs, inc.beatMs, true, DjRhythm.turned(inc.figure, turn))
    }

    private fun beatAt(f: DjTrackFactsStore.Facts, durationMs: Long, atMs: Double): Pulse? {
        val a = if (f.bpmA > 0.0 && f.beatA >= 0L) Pulse(f.beatA.toDouble(), 60_000.0 / f.bpmA, f.barA == 1) else null
        val z = if (durationMs > 0L && f.bpmZ > 0.0 && f.beatZ >= 0L && TailSilenceHintStore.durationMatches(f.durationMs, durationMs)) {
            Pulse((durationMs - f.beatZ).toDouble(), 60_000.0 / f.bpmZ, f.barZ == 1)
        } else {
            null
        }
        if (a != null && z != null && f.bentA == 0 && f.bentZ == 0) {
            // Each end counts them on its own: a song that wanders in between seldom says so twice.
            val whole = kotlin.math.round((z.anchorMs - a.anchorMs) / a.beatMs)
            fun agrees(beatMs: Double) = abs((z.anchorMs - a.anchorMs) / beatMs - whole) < 0.25
            if (whole >= 1.0 && agrees(a.beatMs) && agrees(z.beatMs)) {
                return Pulse(a.anchorMs, (z.anchorMs - a.anchorMs) / whole, a.bar && z.bar && whole % 4.0 == 0.0)
            }
        }
        // Row 2371: or around the strong part «DJ Pro» found.
        val strong = if (f.takeA >= 0L && f.takeBpmA > 0.0) Pulse(f.takeA.toDouble(), 60_000.0 / f.takeBpmA, true) else null
        fun Pulse.close(bent: Int) = bent == 0 || abs(atMs - anchorMs) <= NEAR_BENT_MS
        return a?.takeIf { atMs <= NEAR_START_MS && it.close(f.bentA) } ?: z?.takeIf { atMs >= durationMs - NEAR_END_MS && it.close(f.bentZ) }
            ?: strong?.takeIf { abs(atMs - it.anchorMs) <= NEAR_START_MS && it.close(f.takeBent) }
    }

    /**
     * Row 2338: a change by hand put on the beat. The old song is at [outAtMs] and the new one, stretched by [ratio], at
     * [inAtMs]: how much further on (its own ms, from 0 to a bar, or a beat when a bar is not known on both sides or is more than
     * [mostMs]) it has to be for their beats to fall together.
     */
    fun skipToBeatMs(out: Pulse, outAtMs: Double, inc: Pulse, inAtMs: Double, ratio: Double, mostMs: Double): Double {
        val sameOctave = abs(inc.beatMs / (out.beatMs * ratio) - 1.0) < 0.01
        val onBeat = inc.anchorMs + (outAtMs - out.anchorMs) * ratio
        val bar = 4 * inc.beatMs
        val byBar = if (sameOctave && out.bar && inc.bar) mod(onBeat - inAtMs, bar) else Double.MAX_VALUE
        return if (byBar <= mostMs) byBar else mod(onBeat - inAtMs, inc.beatMs)
    }

    /** Row 2338: what is known of how late a player starts to sound, [known], after one that was [errorMs] off the beat. */
    fun learnLag(known: Double, errorMs: Double): Double =
        if (abs(errorMs) > LAG_MAX_MS) known else (known - errorMs / 2).coerceIn(-LAG_MAX_MS, LAG_MAX_MS)

    const val LAG_MAX_MS = 200.0

    /** [x] into (−[period]/2, [period]/2]. */
    fun wrap(x: Double, period: Double): Double {
        var y = mod(x, period)
        if (y > period / 2) y -= period
        return y
    }

    private fun mod(x: Double, period: Double): Double = x - floor(x / period) * period
}

/**
 * Row 1474: one planned beat-matched blend (decided at [scheduleCrossfade], applied when the incoming player is prepared
 * and checked when it starts). Outgoing grid: a beat at media [outAnchorMs], one every [outBeatMs]; incoming grid: a beat
 * at media [inAnchorMs], one every [inBeatMediaMs]; they are aligned on [alignPeriodMs] (a bar when both know theirs).
 */
internal class BeatPlan(
    val outId: String,
    val inId: String,
    val ratio: Double,
    val bpmOut: Double,
    val bpmIn: Double,
    val outAnchorMs: Double,
    val outBeatMs: Double,
    var inStartMs: Long,
    val inAnchorMs: Double,
    val inBeatMediaMs: Double,
    val alignPeriodMs: Double,
    val shiftMs: Long,
    /** Owner 2026-12-21: how much earlier than [shiftMs] alone it starts, to land on an outgoing phrase (0 = on the bar only). */
    val phraseEarlyMs: Long = 0L,
    /** Row 2338: a change by hand, put on the beat when the new song sounded. */
    val manual: Boolean = false,
    /** Row 2370: of a mix of «DJ Pro». */
    val pro: Boolean = false,
    /** Row 2397: the tempo of the mix goes from the old song's to the new one's. */
    val ride: Boolean = false,
    /** Row 2405: how long the new song plays unheard first, and where in the old one it is to be heard. */
    val leadMs: Long = 0L,
    val outStartMs: Double = 0.0,
)
