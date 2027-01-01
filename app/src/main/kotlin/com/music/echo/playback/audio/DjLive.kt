package iad1tya.echo.music.playback.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt

/** Row 2394: what a mix of «DJ Pro» puts both songs into. The owner chose these by ear too, and no others. */
enum class DjLiveKind(val log: String) {
    /** The effect of the mix, held softly. */
    OWN("own"),

    /** Both lose their body and turn light, and it comes back with the new one. */
    AIR("air"),

    /** The effect of the mix, let go of a little more slowly by the new song. */
    SLOW("slow"),

    /** A slow turn that goes round both. */
    SWIRL("swirl");

    /** It is played by the [DjOutStyle] of the mix. */
    val byStyle: Boolean get() = this == OWN || this == SLOW

    companion object {
        /** One after the other, so that no two mixes in a row are alike. */
        fun ofTurn(turn: Int): DjLiveKind = entries[turn.mod(entries.size)]
    }
}

/**
 * Row 2391: how «DJ Pro» mixes two songs, as a DJ does live: both go into one effect little by little, the new one takes the bass and
 * the lead on the first beat of a phrase, and the old one is lost inside the effect. The owner chose this mix by ear among many
 * (2026-12-31: «Me quedo con la anterior siempre. Es la que mejor hizo este trabajo»): its numbers are not to be touched without
 * asking. The same ones as in Aura for PC (`crates/player/src/dj/live.rs`). Row 2395 (the owner, 2027-01-01, having heard it in the
 * app: «no entran graduales y eso no me gusta … que todos los efectos entren graduales y salgan graduales»): the effect comes in over
 * the whole way to the change, and the new song comes out of it over bars, not within one. Row 2407 (the owner, the same day:
 * «quisiera que fueran un poco más notables los efectos»): more of each, as heard on a phone's speaker, at the same level.
 *
 * Everything is told by `v`: the bars since the songs change hands, negative before. The two are together for [before] and [after]
 * bars. [apart]: their beats cannot meet: the new one waits without its drums, and the old one leaves without them (row 2395).
 */
data class DjLive(val before: Double, val after: Double, val apart: Boolean = false, val kind: DjLiveKind = DjLiveKind.OWN, val gentle: Boolean = false) {
    val bars: Double get() = before + after

    /** Where the share [p] of the mix is. */
    fun v(p: Double): Double = p * bars - before

    /** How far into the effect a song is, 0 to 1. Both go in together; the old one stays. */
    fun effect(v: Double, leaves: Boolean): Double {
        val way = (v + before) / before
        val into = 0.6 * between(0.0, 0.8, way) + 0.4 * between(0.2, 0.97, way)
        if (leaves) return into
        val free = (0.8 * after).coerceIn(0.4, 2.0)
        val slow = kind != DjLiveKind.OWN
        val most = if (slow) 0.6 else 0.75
        val end = min(free + if (slow) 1.1 else 0.4, after)
        return into * (1.0 - most * between(-0.15, min(if (slow) 2.1 else 1.5, after), v) - (1.0 - most) * between(min(0.6, end / 2.0), end, v))
    }

    /**
     * Row 2394: what [DjLiveKind.AIR] and [DjLiveKind.SWIRL] take from a song, in dB, as measured on 17 of them: air takes most of it
     * from the bass, for as long as the song has it. With [gentle] (one of the two is soft music, or nobody knows) less is taken: a
     * song with nearly all of it down there, a bossa or a jazz trio, would be gone for three bars.
     */
    private fun takenDb(v: Double, leaves: Boolean): Double {
        if (kind.byStyle) return 0.0
        val q = effect(v, leaves)
        if (kind == DjLiveKind.SWIRL) return (if (gentle) 2.0 else 1.4) * q * q
        val bass = if (leaves) 1.0 - between(-1.9, -0.7, bassBar(v)) else between(-0.5, 0.7, v)
        return if (gentle) 5.6 * full(q) * bass + 3.5 * q * q * (1.0 - bass) else 6.0 * full(q) * bass + 3.4 * q * q * (1.0 - bass)
    }

    /**
     * Row 2409: the bar that the old song's bass leaves by. With no beat in common it stays until the new one brings its own, or both
     * would go without for two seconds.
     */
    fun bassBar(v: Double): Double = if (apart) v - STAYS else v

    /** How much of its bass the new song has: it rises into the first beat of the phrase; with no beat to land on, over a bar. */
    fun bassIn(v: Double): Double = if (apart) between(-1.2, 0.0, v) else between(-0.25, 0.03, v)

    /** What the voices of a song step back by, in dB. */
    fun voiceDb(v: Double, leaves: Boolean): Double =
        if (leaves) -3.5 * between(0.05, 0.45, (v + before) / before) else -2.0 * (1.0 - between(-0.03, 0.03, v))

    /** The level of a song in dB, before what the two together need. */
    fun levelDb(style: DjOutStyle, v: Double, leaves: Boolean): Double {
        val way = (v + before) / before
        val more = takenDb(v, leaves)
        if (!leaves) return (if (v < 0.0) along(RISE, way) + lift(LIFT_NEW, v) else 0.0) + more
        // What the effect takes from it is given back.
        val taken = when {
            !kind.byStyle -> 0.0
            style == DjOutStyle.LOW_PASS -> 2.6
            style == DjOutStyle.WAVE -> 2.2
            style == DjOutStyle.SPACE -> 2.0
            else -> 5.8
        }
        if (v < 0.0) return taken * effect(v, true) - 2.0 * between(0.3, 1.0, way) + lift(LIFT_OLD, bassBar(v)) + more
        val share = v / after
        return along(LOST, share) + (taken - 2.0 - LOST[0]) * (1.0 - between(0.0, 0.2, share)) + lift(LIFT_OLD, bassBar(v)) + more
    }

    /** The last of the old song, and the very first moment of the new one, as a gain. */
    private fun edge(v: Double, leaves: Boolean): Double =
        (if (leaves) (after - v) / (0.12 * after) else (v + before) / 0.15).coerceIn(0.0, 1.0)

    /** The volume of a song's player at the share [p] of the mix; what goes over 1 is for its filter ([DjLiveFx]), which has a limiter. */
    fun gain(style: DjOutStyle, p: Float, leaves: Boolean): Float =
        v(p.toDouble()).let { v -> (power(min(0.0, levelDb(style, v, leaves))) * edge(v, leaves)).toFloat() }

    /**
     * The most both songs add up to. Their peaks hardly ever meet: told as a plain sum, as measured on eight pairs of songs, the whole
     * mix would sink by up to 5 dB for nothing. [outGone]: only the new one is left.
     */
    fun sum(style: DjOutStyle, p: Float, outGone: Boolean = false): Float {
        val v = v(p.toDouble())
        fun gain(leaves: Boolean) = power(levelDb(style, v, leaves)) * edge(v, leaves)
        val old = if (outGone) 0.0 else gain(true) * (1.0 - (1.0 - THIN) * between(-1.7, -0.5, bassBar(v)))
        val new = gain(false) * (THIN + (1.0 - THIN) * bassIn(v))
        return cbrt(min(old, 1.0).pow(3) + min(new, 1.0).pow(3)).toFloat()
    }

    companion object {
        /** About how long a mix lasts. */
        private const val LONG_MS = 17_000.0

        /** Of its peaks, what a song has left without its bass. */
        private const val THIN = 0.7

        /** The level of the old song from the change on, in dB, for every tenth of what is left of it. */
        private val LOST = doubleArrayOf(1.3, -0.6, -1.7, -2.9, -4.3, -5.9, -7.2, -8.5, -9.9, -10.5, -10.5)

        /** The level of the new one until the change, in dB, for every tenth of the way there. */
        private val RISE = doubleArrayOf(-17.0, -15.2, -9.8, -6.2, -4.4, -3.4, -2.4, -1.7, -1.4, -1.4, -0.4)

        /** How much later, in bars, the bass of the old song leaves when the beats do not meet. */
        private const val STAYS = 0.9

        /** What each song is lifted by around the change, in dB by bars from it, for the bass that is missing there. */
        private val LIFT_OLD = doubleArrayOf(-2.2, 0.0, -1.75, 0.8, -1.25, 2.2, -0.75, 3.5, -0.25, 2.9, 0.25, 2.1, 1.0, 1.8, 2.0, 1.5)
        private val LIFT_NEW = doubleArrayOf(-3.0, 1.8, -2.0, 2.4, -1.25, 3.2, -0.75, 2.6, -0.25, 1.3, 0.0, 0.6)

        /** For two songs whose bars last [barMs] when they are together. */
        fun of(barMs: Double): DjLive {
            val before = if (barMs <= 2_290.0) 5.0 else if (barMs <= 3_080.0) 4.0 else 3.0
            return DjLive(before, ((LONG_MS / barMs - before) * 2.0).roundToInt() / 2.0)
        }

        internal fun power(db: Double): Double = 10.0.pow(db / 20.0)

        /** How much of what an effect does is there at [q]: a little at a time, never most of it at once. */
        internal fun full(q: Double): Double = sin(PI / 2.0 * q.coerceIn(0.0, 1.0))

        internal fun between(from: Double, to: Double, x: Double): Double =
            ((x - from) / (to - from)).coerceIn(0.0, 1.0).let { it * it * (3.0 - 2.0 * it) }

        private fun along(knots: DoubleArray, share: Double): Double {
            val x = share.coerceIn(0.0, 1.0) * 10.0
            val i = x.toInt().coerceAtMost(9)
            return knots[i] + (knots[i + 1] - knots[i]) * (x - i)
        }

        /** [knots]: bar, dB, bar, dB... Called on the audio thread: nothing is allocated. */
        private fun lift(knots: DoubleArray, v: Double): Double {
            if (v < knots[0]) return knots[1]
            var i = 2
            while (i < knots.size && knots[i] <= v) i += 2
            if (i >= knots.size) return knots[knots.size - 1]
            return knots[i - 1] + (knots[i + 1] - knots[i - 1]) * (v - knots[i - 2]) / (knots[i] - knots[i - 2])
        }
    }
}

/**
 * Row 2391: what [DjLive] does to the sound of one of the two songs, in place, frame by frame. Built on the main thread, run on the
 * audio thread. The clock is the audio itself: the mix starts at [startMediaMs] of the song and a bar of it lasts [barMediaMs], so
 * the bass changes on the beat; without the stream's clock, from [aheadMs] after what is heard now ([heardMediaMs]).
 */
class DjLiveFx(
    private val live: DjLive,
    private val style: DjOutStyle,
    private val leaves: Boolean,
    private val sampleRate: Int,
    private val channels: Int,
    private val startMediaMs: Double,
    private val barMediaMs: Double,
    private val heardMediaMs: Double,
    private val aheadMs: Double,
) {
    private val barFrames = (barMediaMs * sampleRate / 1_000.0).coerceAtLeast(1.0)
    private var v = -live.before
    private var left = 0 // frames until the next turn of the knobs
    private val hall = if (live.kind.byStyle && style == DjOutStyle.SPACE) DjHall(sampleRate, channels) else null
    private val dark = live.kind.byStyle && style in DARKENS // row 2407: a phone has no sides to speak of for the curtain, and hardly a hall
    private val turns = !live.kind.byStyle // row 2394
    private val curtain = live.kind.byStyle && style == DjOutStyle.CURTAIN && channels == 2

    // Two shelves, the peak below them (or the three of an effect of row 2394), the bass, the voice, and two low-passes for the drums. Per channel and stage: x1 x2 y1 y2.
    private val coef = Array(STAGES) { doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0) }
    private val mem = DoubleArray(channels * STAGES * 4)

    // As they are now and as they are to be at the next turn: gain, dry, send, middle, sides, closed.
    private val now = DoubleArray(GAINS)
    private val step = DoubleArray(GAINS)
    private val next = DoubleArray(GAINS)
    private var started = false

    var needsPlacing = true
        private set

    fun matches(rate: Int, channelCount: Int): Boolean = rate == sampleRate && channelCount == channels

    /** Once, from the audio thread: [nowMediaMs] is the media time of the next frame, or null when the stream's clock is not known. */
    fun place(nowMediaMs: Double?) {
        needsPlacing = false
        val at = nowMediaMs?.takeIf { it - heardMediaMs in -CLOCK_BEHIND_MS..CLOCK_AHEAD_MS } ?: (heardMediaMs + aheadMs)
        v = (at - startMediaMs) / barMediaMs - live.before
    }

    /** The frame that starts at [at] of [block], channels in order. */
    fun process(block: DoubleArray, at: Int) {
        if (left == 0) turn()
        left--
        v += 1.0 / barFrames
        for (i in 0 until GAINS) now[i] += step[i]
        if (curtain) {
            val middle = (block[at] + block[at + 1]) / 2.0 * now[MIDDLE]
            val side = (block[at] - block[at + 1]) / 2.0 * now[SIDES]
            block[at] = middle + side
            block[at + 1] = middle - side
        }
        for (c in 0 until channels) {
            var x = block[at + c]
            if (dark || turns) for (s in 0..2) x = biquad(c, s, x)
            x = biquad(c, BASS, x)
            x = biquad(c, VOICE, x)
            if (live.apart) {
                val muffled = biquad(c, DRUMS + 1, biquad(c, DRUMS, x))
                x += now[CLOSED] * (muffled - x)
            }
            if (hall != null) x = x * now[DRY] + hall.process(c, (x * now[SEND]).toFloat())
            block[at + c] = x * now[GAIN]
        }
    }

    private fun turn() {
        left = TURN
        val at = v + TURN / barFrames
        val q = live.effect(at, leaves)
        if (dark) {
            val low = style == DjOutStyle.LOW_PASS
            val sway = if (style != DjOutStyle.WAVE) 0.0 else 0.8 * min(2.0 * q, 1.0) * sin(PI * at)
            val hz = when (style) {
                DjOutStyle.LOW_PASS -> 15_000.0 * (1.1 / 15.0).pow(q)
                DjOutStyle.CURTAIN -> 15_000.0 * (1.0 / 15.0).pow(q)
                DjOutStyle.SPACE -> 15_000.0 * (1.6 / 15.0).pow(q)
                else -> 14_000.0 * (11.0 / 140.0).pow(q) * 2.0.pow(sway)
            }
            val wet = DjLive.full(q) * when (style) {
                DjOutStyle.LOW_PASS -> 0.8
                DjOutStyle.CURTAIN -> 0.7
                DjOutStyle.SPACE -> 0.5
                else -> 0.6
            }
            // A shelf is half way down where the filter it stands for is all but closed.
            for (s in 0..1) shelf(coef[s], hz * 1.34, 20.0 * log10(1.0 - wet) / 2.0, high = true)
            peak(coef[2], hz * 0.8, 0.8, 20.0 * log10(1.0 - wet + wet * (if (low) 1.778 else 1.585)))
        }
        if (live.kind == DjLiveKind.AIR) DjTone.air(coef, q, live.gentle, sampleRate)
        else if (live.kind == DjLiveKind.SWIRL) DjTone.swirl(coef, q, live.gentle, at, sampleRate)
        // The bass: the old song's leaves little by little, and the new one's comes on the beat.
        if (leaves) shelf(coef[BASS], 30.0 * (230.0 / 30.0).pow(DjLive.between(-1.7, -0.5, live.bassBar(at))), -24.0 * DjLive.between(-1.9, -1.5, live.bassBar(at)), high = false)
        else shelf(coef[BASS], 190.0, -24.0 * (1.0 - live.bassIn(at)), high = false)
        peak(coef[VOICE], 1_300.0, 1.8, live.voiceDb(at, leaves))
        if (live.apart) {
            val open = if (leaves) 1.0 - DjLive.between(-0.5, 1.5, at) else DjLive.between(-1.5, 0.5, at)
            val hz = NO_DRUMS_HZ * (20_000.0 / NO_DRUMS_HZ).pow(open)
            for (s in DRUMS..DRUMS + 1) lowPass(coef[s], hz)
        }
        next[GAIN] = DjLive.power(max(0.0, live.levelDb(style, at, leaves)))
        next[DRY] = 1.0 - (if (leaves) 0.5 else 0.55) * q
        next[SEND] = q * (if (leaves) 0.85 else 0.9)
        next[MIDDLE] = 1.0 - 0.5 * q
        next[SIDES] = 1.0 + 1.3 * q
        next[CLOSED] = if (leaves) DjLive.between(-1.5, -0.75, at) else 1.0 - DjLive.between(0.75, 1.0, at)
        if (!started) next.copyInto(now)
        started = true
        for (i in 0 until GAINS) step[i] = (next[i] - now[i]) / TURN
    }

    private fun biquad(c: Int, s: Int, x: Double): Double {
        val k = coef[s]
        val m = (c * STAGES + s) * 4
        var y = k[0] * x + k[1] * mem[m] + k[2] * mem[m + 1] - k[3] * mem[m + 2] - k[4] * mem[m + 3]
        if (abs(y) < 1e-15) y = 0.0
        mem[m + 1] = mem[m]
        mem[m] = x
        mem[m + 3] = mem[m + 2]
        mem[m + 2] = y
        return y
    }

    private fun turnOf(hz: Double): Double = DjTone.turnOf(hz, sampleRate)

    private fun shelf(k: DoubleArray, hz: Double, db: Double, high: Boolean) = DjTone.shelf(k, hz, db, high, sampleRate)

    private fun peak(k: DoubleArray, hz: Double, octaves: Double, db: Double) = DjTone.peak(k, hz, octaves, db, sampleRate)

    private fun lowPass(k: DoubleArray, hz: Double) {
        val w = turnOf(hz)
        val alpha = sin(w) / sqrt(2.0)
        val a0 = 1.0 + alpha
        k[0] = (1.0 - kotlin.math.cos(w)) / 2.0 / a0
        k[1] = 2.0 * k[0]
        k[2] = k[0]
        k[3] = -2.0 * kotlin.math.cos(w) / a0
        k[4] = (1.0 - alpha) / a0
    }

    companion object {
        /** How muffled a song waits, or leaves, whose beat cannot meet the other's: heard, but not the brightest of its drums. */
        const val NO_DRUMS_HZ = 1_600.0

        private val DARKENS = setOf(DjOutStyle.LOW_PASS, DjOutStyle.WAVE, DjOutStyle.CURTAIN, DjOutStyle.SPACE)

        /** The filters are set again every this many frames. */
        private const val TURN = DjTone.TURN
        private const val STAGES = 7
        private const val BASS = 3
        private const val VOICE = 4
        private const val DRUMS = 5
        private const val GAINS = 6
        private const val GAIN = 0
        private const val DRY = 1
        private const val SEND = 2
        private const val MIDDLE = 3
        private const val SIDES = 4
        private const val CLOSED = 5

        /** How far the chain's clock may be from what the player reports (as [DjOutFx]). */
        private const val CLOCK_AHEAD_MS = 5_000.0
        private const val CLOCK_BEHIND_MS = 200.0
    }
}

/** Row 2398: the sound of «Aire» and «Remolino», the same in a mix of «DJ Pro» ([DjLiveFx]) and in a «Transición DJ» ([DjOutFx]). */
internal object DjTone {
    /** The filters are set again every this many frames. */
    const val TURN = 128
    private const val LN2 = 0.6931471805599453

    /** How much of the effect is there at [p] of a «Transición DJ»: it comes in little by little, and the song is lost inside it. */
    fun into(p: Float): Float = 0.6f * DjMixCurves.smoothstep((p - 0.1f) / 0.45f) + 0.4f * DjMixCurves.smoothstep((p - 0.25f) / 0.45f)

    /** Thinned out from the bass up, in the first three filters of [coef]; [q], 0 to 1, how much. */
    fun air(coef: Array<DoubleArray>, q: Double, gentle: Boolean, sampleRate: Int) {
        val hz = 180.0 * ((if (gentle) 800.0 else 1_100.0) / 180.0).pow(q)
        val wet = (if (gentle) 0.72 else 0.88) * DjLive.full(q)
        for (s in 0..1) shelf(coef[s], 0.593 * hz, 9.3 * log10(1.0 - wet), high = false, sampleRate)
        peak(coef[2], 1.351 * hz, 0.437, 3.378 * wet, sampleRate)
    }

    /** The hole that goes round once every two bars ([v], in bars), what rises over it and the shelf above both. */
    fun swirl(coef: Array<DoubleArray>, q: Double, gentle: Boolean, v: Double, sampleRate: Int) {
        val hz = 900.0 * 2.0.pow(1.7 * sin(PI * v))
        val wet = (if (gentle) 0.82 else 0.95) * q
        peak(coef[0], 0.575 * hz, 0.5, 20.0 * log10(1.0 - 0.956 * wet), sampleRate)
        peak(coef[1], 1.579 * hz, 0.903, 3.029 * wet, sampleRate)
        shelf(coef[2], 8.617 * hz, 20.0 * log10(1.0 - 0.851 * wet), high = true, sampleRate)
    }

    fun turnOf(hz: Double, sampleRate: Int): Double = 2.0 * PI * min(hz, sampleRate * 0.45) / sampleRate

    /** RBJ cookbook shelves of slope 1; 0 dB gives the identity. */
    fun shelf(k: DoubleArray, hz: Double, db: Double, high: Boolean, sampleRate: Int) {
        val w = turnOf(hz, sampleRate)
        val a = 10.0.pow(db / 40.0)
        val cos = kotlin.math.cos(w) * (if (high) -1.0 else 1.0)
        val edge = 2.0 * sqrt(a) * sin(w) / 2.0 * sqrt(2.0)
        val turn = if (high) -1.0 else 1.0
        val a0 = (a + 1.0) + (a - 1.0) * cos + edge
        k[0] = a * ((a + 1.0) - (a - 1.0) * cos + edge) / a0
        k[1] = turn * 2.0 * a * ((a - 1.0) - (a + 1.0) * cos) / a0
        k[2] = a * ((a + 1.0) - (a - 1.0) * cos - edge) / a0
        k[3] = turn * -2.0 * ((a - 1.0) + (a + 1.0) * cos) / a0
        k[4] = ((a + 1.0) + (a - 1.0) * cos - edge) / a0
    }

    /** RBJ cookbook peak, [octaves] wide; 0 dB gives the identity. */
    fun peak(k: DoubleArray, hz: Double, octaves: Double, db: Double, sampleRate: Int) {
        val w = turnOf(hz, sampleRate)
        val a = 10.0.pow(db / 40.0)
        val alpha = sin(w) * sinh(LN2 / 2.0 * octaves * w / sin(w))
        val a0 = 1.0 + alpha / a
        k[0] = (1.0 + alpha * a) / a0
        k[1] = -2.0 * kotlin.math.cos(w) / a0
        k[2] = (1.0 - alpha * a) / a0
        k[3] = k[1]
        k[4] = (1.0 - alpha / a) / a0
    }
}
