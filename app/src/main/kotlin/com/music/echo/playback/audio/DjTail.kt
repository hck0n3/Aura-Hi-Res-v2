package iad1tya.echo.music.playback.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Row 2317 (owner 2026-12-27, after hearing seven more effects: «1, 4, 5, 6 me gustarían esos … no quiero que las transiciones se
 * corten de golpe, las quiero lo más pro posible»): what the leaving song does in [DjOutStyle.SPACE], [DjOutStyle.TAPE_ECHO],
 * [DjOutStyle.BRAKE_ECHO] and [DjOutStyle.DECKS]. It goes little by little, and what it left on the tape or in the hall goes on
 * without it. Used by [DjOutFx], which owns the clock; built on the main thread. Lengths in frames of the song. The numbers are
 * design choices, the same as in Aura for PC (`crates/player/src/dj/graph.rs`).
 */
internal class DjTail(private val style: DjOutStyle, sampleRate: Int, channels: Int, private val fadeFrames: Long, beatFrames: Long, tapeFrames: Int) {
    private val beat = beatFrames.toFloat() / fadeFrames
    private val edge = EDGE_SECONDS * sampleRate / fadeFrames
    private val brakeAt = if (style == DjOutStyle.BRAKE_ECHO) LONG_BRAKE_AT else DECK_BRAKE_AT
    private val brake = when (style) {
        DjOutStyle.BRAKE_ECHO, DjOutStyle.DECKS -> {
            val share = if (style == DjOutStyle.BRAKE_ECHO) LONG_BRAKE_LENGTH else DECK_BRAKE_LENGTH
            DjVarispeed.brake(sampleRate, channels, (share * fadeFrames * 1_000.0 / sampleRate).toInt())
        }
        else -> null
    }
    private val tape = when (style) {
        DjOutStyle.TAPE_ECHO -> DjTape(sampleRate, channels, tapeFrames, TAPE_FEEDBACK)
        DjOutStyle.BRAKE_ECHO -> DjTape(sampleRate, channels, tapeFrames, BRAKE_TAPE_FEEDBACK)
        else -> null
    }
    private val hall = DjHall(sampleRate, channels)
    private val curtain = if (style == DjOutStyle.CURTAIN) DjCurtain(sampleRate) else null // row 2360
    private val wave = if (style == DjOutStyle.WAVE) DjWave(sampleRate, channels) else null
    private var back = 1f
    private var send = 0f
    private var dry = 1f
    private var braking = false

    /** Once per frame, before its samples: [p] is where the mix is. */
    fun frame(p: Float) {
        braking = braking || brake != null && p >= brakeAt
        when (style) {
            DjOutStyle.SPACE -> {
                send = rise(p, 0.4f, 0.25f) * (1f - rise(p, 0.78f, 0.2f)) // row 2326: once both songs have sounded together
                dry = fall(p, 0.52f, 0.33f)
            }
            DjOutStyle.TAPE_ECHO -> {
                send = ((p - TAPE_AT) / edge).coerceIn(0f, 1f) * (1f - (p - TAPE_AT - beat) / edge).coerceIn(0f, 1f)
                dry = fall(p, TAPE_AT + beat / 2f, 0.24f)
            }
            DjOutStyle.BRAKE_ECHO -> send = rise(p, LONG_BRAKE_AT, 0.15f)
            DjOutStyle.CURTAIN -> {
                send = rise(p, 0.26f, 0.26f) // row 2395 (was 0.32)
                curtain!!.middle = fall(p, 0.26f, 0.32f)
                curtain.sides = 1f + send
            }
            DjOutStyle.WAVE -> {
                send = rise(p, 0.28f, 0.22f) // row 2395 (was 0.35)
                back = 1f - rise(p, 0.66f, 0.34f) // row 2365 (were 0.6, 0.3 and 0.26: the song went from under the sea at once)
                dry = fall(p, 0.5f, 0.44f)
                wave!!.frame(p)
            }
            else -> send = rise(p, DECK_BRAKE_AT, 0.16f)
        }
    }

    /** One sample of channel [c], channels in frame order; [raw]: the same one before any filter. */
    fun process(c: Int, x: Float, raw: Float = x): Float {
        if (curtain != null) {
            val open = curtain.process(c, x, send)
            return open + curtain.cloud + CURTAIN_HALL * hall.process(c, curtain.cloud)
        }
        if (wave != null) {
            val under = wave.under(c, x)
            return under * dry + WAVE_HALL * back * hall.process(c, under * send) + wave.sea(c, raw)
        }
        val song = if (braking && brake != null) brake.process(c, x) else x
        val sent = song * send
        val left = when (style) {
            DjOutStyle.SPACE -> SPACE_HALL * hall.process(c, sent)
            DjOutStyle.TAPE_ECHO -> {
                val repeats = tape!!.process(c, sent)
                TAPE_RETURN * repeats + TAPE_HALL * hall.process(c, repeats)
            }
            DjOutStyle.BRAKE_ECHO -> BRAKE_TAPE * tape!!.process(c, sent) + BRAKE_HALL * hall.process(c, sent)
            else -> DECK_HALL * hall.process(c, sent)
        }
        return song * dry + left
    }

    private fun rise(p: Float, from: Float, length: Float) = DjMixCurves.smoothstep((p - from) / length)

    private fun fall(p: Float, from: Float, length: Float) = if (p <= from) 1f else cos((PI / 2).toFloat() * rise(p, from, length)).coerceAtLeast(0f)

    companion object {
        val STYLES = setOf(DjOutStyle.SPACE, DjOutStyle.TAPE_ECHO, DjOutStyle.BRAKE_ECHO, DjOutStyle.DECKS, DjOutStyle.WAVE)

        /** In shares of the mix: where each brake starts and how long it takes. */
        const val LONG_BRAKE_AT = 0.62f // row 2359: later and shorter (were 0.46 and 0.42; the turntables, 0.46 and 0.4)
        const val LONG_BRAKE_LENGTH = 0.22f
        const val DECK_BRAKE_AT = 0.6f
        const val DECK_BRAKE_LENGTH = 0.24f

        /** Where the tape takes its beat of the song. */
        const val TAPE_AT = 0.5f
        private const val EDGE_SECONDS = 0.03f
        private const val TAPE_FEEDBACK = 0.84f
        private const val BRAKE_TAPE_FEEDBACK = 0.7f
        private const val SPACE_HALL = 0.8f // row 2407
        private const val TAPE_RETURN = 1.4f
        private const val TAPE_HALL = 0.4f
        private const val BRAKE_TAPE = 0.7f
        private const val BRAKE_HALL = 0.8f
        private const val DECK_HALL = 0.8f
        private const val CURTAIN_HALL = 0.6f // row 2407
        private const val WAVE_HALL = 0.5f
    }
}

/**
 * Row 2360 ([DjOutStyle.CURTAIN], two channels): the middle of the song goes away ([middle]), what is only at the sides grows
 * ([sides]) and the middle comes back from there ([cloud]): sixty clicks in 45 ms, turned over in the right ear, without its bass.
 * The left ear needs what the right one gets, so it is all one frame late.
 */
internal class DjCurtain(sampleRate: Int) {
    var middle = 1f
    var sides = 1f

    /** What comes back from the sides, for the channel of the last [process]. */
    var cloud = 0f
        private set

    private val times = IntArray(CLICKS)
    private val gains = FloatArray(CLICKS)
    private val line = FloatArray((LENGTH_SECONDS * sampleRate).toInt() + 1)
    private val thin = pole(THIN_HZ, sampleRate)
    private var at = 0
    private var started = false
    private var first = false
    private var left = 0f
    private var held = 0f
    private var right = 0f
    private var made = 0f
    private var last = 0f
    private var high = 0f

    init {
        // The same cloud as in Aura for PC (`curtain` in `graph.rs`).
        var seed = 1
        fun next(): Double {
            seed = seed * 1_664_525 + 1_013_904_223
            return (seed ushr 16) / 65_536.0
        }
        val whole = DoubleArray(line.size)
        for (k in 0 until CLICKS) {
            val time = 0.004 + 0.041 * next()
            val sign = if (next() < 0.5) -1.0 else 1.0
            times[k] = (time * sampleRate).toInt()
            whole[times[k]] += sign * exp(-time / 0.02)
            gains[k] = (sign * exp(-time / 0.02)).toFloat()
        }
        val loud = sqrt(whole.sumOf { it * it }).toFloat()
        for (k in 0 until CLICKS) gains[k] = GAIN * gains[k] / loud
    }

    fun process(c: Int, x: Float, send: Float): Float {
        if (c == 0) {
            first = !started // nothing from before yet: the song as it is, without a click
            started = true
            left = if (first) x else held
            held = x
            line[at] = (left + right) / 2f * send
            var sum = 0f
            for (k in 0 until CLICKS) {
                val i = at - times[k]
                sum += gains[k] * line[if (i < 0) i + line.size else i]
            }
            if (++at >= line.size) at = 0
            high = settle(thin * high + (1f + thin) / 2f * (sum - last))
            last = sum
            made = (left + right) / 2f * middle
        }
        val side = (left - right) / 2f * sides
        cloud = if (c == 0) high else -high
        val out = if (c == 0) made + side else made - side
        if (c == 1) right = x
        return if (first) x else out
    }

    private companion object {
        const val CLICKS = 60
        const val LENGTH_SECONDS = 0.045
        const val GAIN = 0.95f
        const val THIN_HZ = 250.0
    }
}

/**
 * Row 2360 ([DjOutStyle.WAVE]): the song goes under water ([under]: it darkens and sways) while the sea ([sea]) swells and brightens
 * until it covers it, goes back, and moves from side to side. As loud as the song is: it follows its level.
 */
internal class DjWave(private val sampleRate: Int, private val channels: Int) {
    private val depth = DjLowPass(channels, 2)
    private val surf = DjLowPass(channels, 1)
    private val line = FloatArray((0.017 * sampleRate).toInt() + 2).let { one -> Array(channels) { one.copyOf() } }
    private val low = FloatArray(channels)
    private val dark = 1f - pole(500.0, sampleRate)
    private val follow = 1f - pole(0.3, sampleRate)
    private val loud = SEA_LEVEL * sqrt(sampleRate / 44_100f) // white noise is spread over the whole band
    private var at = 0
    private var frames = 0L
    private var sway = 0f
    private var tap = 0f
    private var volume = 0f
    private var leftGain = 0f
    private var rightGain = 0f
    private var before = 0f
    private var level = 0f
    private var noise = 0x1234_5678_9ABC_DEFL

    fun frame(p: Float) {
        if (++at >= line[0].size) at = 0
        if (frames++ % STEP != 0L) return
        val down = DjMixCurves.smoothstep((p - 0.32f) / 0.38f)
        depth.set(18_000.0 * (900.0 / 18_000.0).pow(down.toDouble()), 0.8, sampleRate)
        sway = DjMixCurves.smoothstep((p - 0.28f) / 0.22f) // row 2395 (was 0.32)
        tap = ((12.0 + 5.0 * sin(PI * frames / sampleRate)) * sampleRate / 1_000.0).toFloat()
        val rising = p < TOP
        val t = (if (rising) (p - FROM) / (TOP - FROM) else (TO - p) / (TO - TOP)).coerceIn(0f, 1f)
        surf.set(250.0 + 7_500.0 * t.pow(if (rising) 2.04f else 1.8f), 0.7071, sampleRate)
        volume = loud * t.pow(if (rising) 1.7f else 1.5f)
        val place = PI / 2 * (0.5 + 0.28 * sin(2 * PI * 2.1 * (p - 0.1)))
        leftGain = cos(place).toFloat()
        rightGain = sin(place).toFloat()
    }

    fun under(c: Int, x: Float): Float {
        if (frames == 1L) depth.prime(c, x)
        val y = depth.process(c, x)
        val mine = line[c]
        mine[at] = y
        val i = tap.toInt()
        val f = tap - i
        fun back(n: Int) = mine[if (at - n < 0) at - n + mine.size else at - n]
        return y * (1f - 0.4f * sway) + 0.6f * sway * (back(i) * (1f - f) + back(i + 1) * f)
    }

    /** [raw]: the song before anything was done to it. */
    fun sea(c: Int, raw: Float): Float {
        if (c == 0) before = raw
        if (c == channels - 1) level = settle(level + follow * (abs(if (c == 0) raw else (before + raw) / 2f) - level))
        val white = white()
        low[c] = settle(low[c] + dark * (white - low[c]))
        val water = surf.process(c, 6f * low[c] + 0.35f * white)
        return level * volume * (if (c % 2 == 0) leftGain else rightGain) * water
    }

    private fun white(): Float {
        noise = noise xor (noise shl 13)
        noise = noise xor (noise ushr 7)
        noise = noise xor (noise shl 17)
        return noise.toFloat() / Long.MAX_VALUE
    }

    companion object {
        /** From where, over where and to where the wave goes, in shares of the mix. */
        const val FROM = 0.24f
        const val TOP = 0.66f
        const val TO = 0.98f
        private const val SEA_LEVEL = 0.2f // row 2364 (was 0.6; owner: «que esté igual que las otras»)
        private const val STEP = 32L
    }
}

/** Row 2360: [stages] equal low-passes, one after the other. */
internal class DjLowPass(channels: Int, private val stages: Int) {
    private val mem = DoubleArray(channels * stages * 4)
    private var b = 0.0
    private var a1 = 0.0
    private var a2 = 0.0

    fun set(hz: Double, q: Double, sampleRate: Int) {
        val w = 2.0 * PI * minOf(hz, sampleRate * 0.45) / sampleRate
        val a = sin(w) / (2.0 * q)
        b = (1.0 - cos(w)) / 2.0 / (1.0 + a)
        a1 = -2.0 * cos(w) / (1.0 + a)
        a2 = (1.0 - a) / (1.0 + a)
    }

    /** As if it had always held [x]: it starts without a click. */
    fun prime(c: Int, x: Float) = mem.fill(x.toDouble(), c * stages * 4, (c + 1) * stages * 4)

    fun process(c: Int, x: Float): Float {
        var v = x.toDouble()
        for (s in 0 until stages) {
            val m = (c * stages + s) * 4
            var y = b * (v + 2.0 * mem[m] + mem[m + 1]) - a1 * mem[m + 2] - a2 * mem[m + 3]
            if (abs(y) < 1e-15) y = 0.0
            mem[m + 1] = mem[m]
            mem[m] = v
            mem[m + 3] = mem[m + 2]
            mem[m + 2] = y
            v = y
        }
        return v.toFloat()
    }
}

/** Row 2317: a tape echo; each repeat is darker and thinner than the one before, louder in one ear and then in the other. */
internal class DjTape(sampleRate: Int, private val channels: Int, private val delay: Int, private val feedback: Float) {
    // Two lines per channel, each feeding the other: the odd repeats and the even ones.
    private val line = FloatArray(2 * channels * delay)
    private val low = FloatArray(2 * channels)
    private val last = FloatArray(2 * channels)
    private val high = FloatArray(2 * channels)
    private val dark = 1f - pole(DARK_HZ, sampleRate)
    private val thin = pole(THIN_HZ, sampleRate)
    private var at = 0

    fun process(c: Int, x: Float): Float {
        for (k in 2 * c..2 * c + 1) {
            low[k] = settle(low[k] + dark * (line[k * delay + at] - low[k]))
            high[k] = settle(thin * high[k] + (1f + thin) / 2f * (low[k] - last[k]))
            last[k] = low[k]
        }
        val odd = high[2 * c]
        val even = high[2 * c + 1]
        line[2 * c * delay + at] = x + feedback * even
        line[(2 * c + 1) * delay + at] = feedback * odd
        if (c == channels - 1 && ++at >= delay) at = 0
        return if (c % 2 == 1) NEAR * odd + FAR * even else FAR * odd + NEAR * even
    }

    companion object {
        private const val DARK_HZ = 3_200.0
        private const val THIN_HZ = 170.0
        private const val NEAR = 1.15f
        private const val FAR = 0.55f
    }
}

/**
 * Row 2317: a huge hall: eight damped combs side by side and four allpasses, with Freeverb's tunings (Jezar, public domain), a
 * moment after the sound and without its bass. As loud as what goes in.
 */
internal class DjHall(sampleRate: Int, private val channels: Int) {
    private val before = (0.02 * sampleRate).toInt().coerceAtLeast(1)
    private val wait = FloatArray(before * channels)
    private var waitAt = 0
    private val lines = Array(channels) { c -> Array(TUNINGS.size) { k -> FloatArray(((TUNINGS[k] + STEREO_SPREAD * (c % 2)) * sampleRate / 44_100.0).roundToInt()) } }
    private val at = Array(channels) { IntArray(TUNINGS.size) }
    private val store = Array(channels) { FloatArray(COMBS) }
    private val last = FloatArray(channels)
    private val high = FloatArray(channels)
    private val thin = pole(THIN_HZ, sampleRate)

    fun process(c: Int, x: Float): Float {
        val w = waitAt * channels + c
        val input = wait[w]
        wait[w] = x
        if (c == channels - 1 && ++waitAt >= before) waitAt = 0
        val mine = lines[c]
        val pos = at[c]
        val held = store[c]
        var out = 0f
        for (k in 0 until COMBS) {
            val line = mine[k]
            val i = pos[k]
            val y = line[i]
            held[k] = settle(y * (1f - DAMP) + held[k] * DAMP)
            line[i] = input + held[k] * FEEDBACK
            pos[k] = if (i + 1 >= line.size) 0 else i + 1
            out += y
        }
        for (k in COMBS until TUNINGS.size) {
            val line = mine[k]
            val i = pos[k]
            val y = line[i]
            line[i] = settle(out + y * 0.5f)
            out = y - out
            pos[k] = if (i + 1 >= line.size) 0 else i + 1
        }
        high[c] = settle(thin * high[c] + (1f + thin) / 2f * (out - last[c]))
        last[c] = out
        return high[c] / LOUD
    }

    companion object {
        private val TUNINGS = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617, 556, 441, 341, 225)
        private const val COMBS = 8
        private const val STEREO_SPREAD = 23
        private const val FEEDBACK = 0.9f
        private const val DAMP = 0.35f
        private const val THIN_HZ = 140.0

        /** The energy one click leaves in it, measured. */
        private const val LOUD = 21.44f
    }
}

/**
 * Row 2317 ([DjOutStyle.DECKS]): the new song's turntable is started: silence, then its sound from a stop up to its own speed. One
 * output sample per input sample, so it cannot read ahead of the song: what is heard while it starts is the song of a moment
 * before, a whole number of its beats back, and at the end it is handed over to the song itself on that same beat.
 */
internal class DjSpinUp(
    val sampleRate: Int,
    val channels: Int,
    fadeMs: Long,
    /** How far along the mix the next sample is. */
    atMs: Long,
    /** The song's beat in its own time, 0 when it is not known: then it is looked for in the sound. */
    beatMs: Double,
    speed: Float = 1f,
) {
    private val fade = fadeMs.coerceAtLeast(1L) * speed * sampleRate / 1_000.0
    private val start = ((SPIN_AT * fade) - atMs * speed * sampleRate / 1_000.0).toInt().coerceAtLeast(0)
    private val length = (SPIN_LENGTH * fade).toInt().coerceAtLeast(1)
    private val join = (JOIN_SECONDS * sampleRate).toInt()
    private val fadeIn = (length * 0.25f).toInt().coerceAtLeast(1)
    private val known = if (beatMs in 300.0..1_000.0) beatMs * sampleRate / 1_000.0 else 0.0
    private val buf = FloatArray((start + length + join + 1) * channels)
    private val hop = (sampleRate / 200).coerceAtLeast(1)
    private val levels = FloatArray(start / hop + 1)
    private val rises = FloatArray(levels.size)
    private val platter = DjPlatter // row 2345: made ready here, not on the audio thread
    private var n = -1
    private var leftAt = -1

    /** Set to hand it over to the song at once. */
    @Volatile var letGo = false
    private var from = 0.0 // where in what was kept the turntable starts

    fun matches(rate: Int, channelCount: Int): Boolean = rate == sampleRate && channelCount == channels

    fun process(c: Int, x: Float): Float {
        if (c == 0) {
            n++
            if (letGo && leftAt < 0) leftAt = n
            if (n == start) from = start + length / 2.0 - lag()
        }
        if (n >= start + length + join || leftAt >= 0 && n >= leftAt + join) return x
        val y = turning(c, x)
        if (leftAt < 0) return y
        val share = (n - leftAt).toFloat() / join
        return y * (1f - share) + x * share
    }

    private fun turning(c: Int, x: Float): Float {
        buf[n * channels + c] = x
        if (n < start) {
            levels[n / hop] += abs(x)
            return 0f
        }
        val t = n - start
        if (t < length) {
            val u = t.toDouble() / length
            return heard(c, from + length * u * u / 2.0) * DjMixCurves.smoothstep(t.toFloat() / fadeIn)
        }
        val share = (t - length).toFloat() / join
        return heard(c, from + length / 2.0 + (t - length)) * (1f - share) + x * share
    }

    private fun heard(c: Int, at: Double): Float {
        if (at < 0.0) return 0f
        return platter.read(buf, channels, c, at, n)
    }

    /** How far behind the song it plays: whole beats, enough for it never to need what has not come yet. */
    private fun lag(): Double {
        val beat = if (known > 0.0) known else findBeat()
        return ceil(length / 2.0 / beat) * beat
    }

    /** The time after which the levels heard so far are most like themselves; half a second when there is none. */
    private fun findBeat(): Double {
        val count = start / hop
        for (i in 1 until count) rises[i] = (levels[i] - levels[i - 1]).coerceAtLeast(0f)
        var best = 0
        var most = 0f
        for (back in 60..minOf(200, count * 2 / 3)) {
            var both = 0f
            var a = 0f
            var b = 0f
            for (i in back until count) {
                both += rises[i] * rises[i - back]
                a += rises[i] * rises[i]
                b += rises[i - back] * rises[i - back]
            }
            val like = if (a > 0f && b > 0f) both / sqrt(a * b) else 0f
            if (like > most) {
                most = like
                best = back
            }
        }
        return if (most > 0.3f) best.toDouble() * hop else 0.5 * sampleRate
    }

    companion object {
        /** In shares of the mix. */
        const val SPIN_AT = 0.2f // row 2326: late enough to have heard its beat, also in a change by hand
        const val SPIN_LENGTH = 0.24f
        private const val JOIN_SECONDS = 0.15f
    }
}

private fun pole(hz: Double, sampleRate: Int): Float = exp(-2.0 * PI * hz / sampleRate).toFloat()

private fun settle(x: Float): Float = if (abs(x) < 1e-15f) 0f else x
