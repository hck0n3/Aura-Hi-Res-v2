package iad1tya.echo.music.playback.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Row 2312: the effects of the leaving song that follow the mix by themselves ([DjOutStyle.RADIO], [DjOutStyle.JET],
 * [DjOutStyle.PAN], [DjOutStyle.GATE], [DjOutStyle.RISER] and [DjOutStyle.BACKSPIN]). One output sample per input sample;
 * the clock is the audio itself, counted from [leadMs] (what the audio track still holds when the mix starts), so an effect
 * is heard where [DjMixShape] expects it and stands still while the song is paused. Built on the main thread, dropped when
 * the filter stops. The numbers are design choices, the same as in Aura for PC (`crates/player/src/dj/graph.rs`).
 */
class DjOutFx(
    val style: DjOutStyle,
    val sampleRate: Int,
    val channels: Int,
    fadeMs: Long,
    leadMs: Long,
    beatMs: Double,
    /** [DjOutStyle.GATE]: ms from the start of the mix to a beat of the song, NaN when its grid is not known. */
    beatAtMs: Double = Double.NaN,
) {
    private val fadeFrames = (fadeMs.coerceAtLeast(1L) * sampleRate / 1_000L).coerceAtLeast(1L)
    private var n = leadMs * sampleRate / 1_000L - 1L
    private var p = 0f
    private var amount = 0f
    private var noise = 0x1234_5678_9ABC_DEFL

    // RADIO: two high-pass and two low-pass stages; RISER: one band-pass (last slot). Per channel and stage: x1 x2 y1 y2.
    private val coef = Array(STAGES) { DoubleArray(5) }
    private val mem = DoubleArray(channels * STAGES * 4)

    // JET: the short delay line; BACKSPIN: the last seconds of the song.
    private val lineFrames = when (style) {
        DjOutStyle.JET -> ((JET_BASE_MS + JET_DEPTH_MS) * sampleRate / 1_000f).toInt() + 2
        DjOutStyle.BACKSPIN -> (BACKSPIN_REACH * backspinFrames()).toInt() + 2
        else -> 0
    }
    private val line = FloatArray(lineFrames * channels)
    private var write = 0
    private var tap = 0f
    private var spinAt = -1

    private val gateFrom = run {
        val beat = beatFrames(beatMs)
        val from = (DjMixShape.GATE_AT * fadeFrames).toLong()
        if (beatAtMs.isNaN()) from
        else {
            val grid = (beatAtMs * sampleRate / 1_000.0).toLong()
            grid + Math.floorDiv(from - grid + beat - 1, beat) * beat
        }
    }
    private val gateBeat = beatFrames(beatMs)
    private var gate = 1f

    init {
        if (style == DjOutStyle.RADIO) {
            for (s in 0..1) design(coef[s], RADIO_LOW_HZ, 0.7071, high = true)
            for (s in 2..3) design(coef[s], RADIO_HIGH_HZ, 0.7071, high = false)
        }
    }

    fun matches(rate: Int, channelCount: Int): Boolean = rate == sampleRate && channelCount == channels

    /** One sample [x] of channel [c], channels in frame order (audio thread). */
    fun process(c: Int, x: Float): Float {
        if (c == 0) frame()
        return when (style) {
            DjOutStyle.RADIO -> {
                var y = x.toDouble()
                for (s in 0..3) y = biquad(c, s, y)
                x + amount * (RADIO_GAIN * y.toFloat() - x)
            }
            DjOutStyle.JET -> jet(c, x)
            DjOutStyle.PAN -> if (channels != 2) x else x * (1f - PAN_DEPTH * amount * maxOf(0f, if (c == 0) tap else -tap))
            DjOutStyle.GATE -> x * gate
            DjOutStyle.RISER -> x + if (amount > 0f) amount * biquad(c, STAGES - 1, white()).toFloat() else 0f
            DjOutStyle.BACKSPIN -> spin(c, x)
            else -> x
        }
    }

    private fun frame() {
        n++
        p = n.toFloat() / fadeFrames
        when (style) {
            DjOutStyle.RADIO -> amount = DjMixCurves.smoothstep((p - 0.05f) / 0.2f)
            DjOutStyle.JET -> {
                amount = DjMixCurves.smoothstep((p - 0.05f) / 0.2f)
                val turn = (1.0 - cos(2.0 * PI * JET_HZ * n / sampleRate)) / 2.0
                tap = ((JET_BASE_MS + JET_DEPTH_MS * turn.toFloat()) * sampleRate / 1_000f)
                if (++write >= lineFrames) write = 0
            }
            DjOutStyle.PAN -> {
                amount = DjMixCurves.smoothstep((p - 0.05f) / 0.15f)
                tap = sin(2.0 * PI * PAN_HZ * n / sampleRate).toFloat()
            }
            DjOutStyle.GATE -> {
                val step = 1_000f / (GATE_EDGE_MS * sampleRate)
                val open = gateOpen()
                gate = (gate + if (open) step else -step).coerceIn(0f, 1f)
            }
            DjOutStyle.RISER -> {
                val q = p / DjMixShape.RISER_DROP
                amount = when {
                    q <= 0f -> 0f
                    q < 1f -> RISER_GAIN * q * q
                    else -> RISER_GAIN * (1f - (p - DjMixShape.RISER_DROP) / 0.02f).coerceAtLeast(0f)
                }
                if (n % 64L == 0L && q <= 1.05f) band(coef[STAGES - 1], RISER_FROM_HZ * RISER_SPAN.pow(q.coerceIn(0f, 1f)))
            }
            DjOutStyle.BACKSPIN -> {
                if (spinAt < 0 && p >= DjMixShape.BACKSPIN_AT) spinAt = 0 else if (spinAt >= 0) spinAt++
                if (spinAt < 0 && ++write >= lineFrames) write = 0
            }
            else -> {}
        }
    }

    /** Half beats at first, quarters from [DjMixShape.GATE_FASTER] on, each heard for its first half. */
    private fun gateOpen(): Boolean {
        val since = n - gateFrom
        if (since < 0L) return true
        val slice = if (p < DjMixShape.GATE_FASTER) gateBeat / 2 else gateBeat / 4
        return (since % slice) * 2 < slice
    }

    private fun jet(c: Int, x: Float): Float {
        val i = tap.toInt()
        val f = tap - i
        fun at(back: Int) = line[((write - back + lineFrames) % lineFrames) * channels + c]
        val delayed = at(i.coerceAtLeast(1)) * (1f - f) + at((i + 1).coerceAtMost(lineFrames - 1)) * f
        line[write * channels + c] = x
        return x + amount * (JET_MIX * (x + delayed) - x)
    }

    /** The record thrown back: read backwards from where it was, fast at first, slowing to a stop, then nothing. */
    private fun spin(c: Int, x: Float): Float {
        if (spinAt < 0) {
            line[write * channels + c] = x
            return x
        }
        val length = backspinFrames()
        val u = spinAt.toFloat() / length
        if (u >= 1f) return 0f
        val back = BACKSPIN_SPEED * length * (u - u * u / 2f)
        val i = back.toInt().coerceAtMost(lineFrames - 2)
        val f = back - i
        fun at(b: Int) = line[((write - b + lineFrames) % lineFrames) * channels + c]
        val edge = (spinAt / (0.003f * sampleRate)).coerceAtMost(1f)
        val gain = ((1f - u) / 0.25f).coerceAtMost(1f)
        return (at(i) * (1f - f) + at(i + 1) * f) * gain * edge + x * (1f - edge)
    }

    private fun backspinFrames(): Int = (DjMixShape.backspinMs(fadeFrames * 1_000L / sampleRate) * sampleRate / 1_000L).toInt().coerceAtLeast(1)

    private fun beatFrames(beatMs: Double): Long {
        val ms = if (beatMs in 300.0..1_000.0) beatMs else 500.0
        return (ms * sampleRate / 1_000.0).toLong()
    }

    private fun white(): Double {
        noise = noise xor (noise shl 13)
        noise = noise xor (noise ushr 7)
        noise = noise xor (noise shl 17)
        return noise.toDouble() / Long.MAX_VALUE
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

    private fun design(k: DoubleArray, hz: Double, q: Double, high: Boolean) {
        val w = 2.0 * PI * minOf(hz, sampleRate * 0.45) / sampleRate
        val a = sin(w) / (2.0 * q)
        val a0 = 1.0 + a
        val edge = if (high) (1.0 + cos(w)) / 2.0 else (1.0 - cos(w)) / 2.0
        k[0] = edge / a0
        k[1] = (if (high) -2.0 else 2.0) * edge / a0
        k[2] = k[0]
        k[3] = -2.0 * cos(w) / a0
        k[4] = (1.0 - a) / a0
    }

    private fun band(k: DoubleArray, hz: Float) {
        val w = 2.0 * PI * minOf(hz.toDouble(), sampleRate * 0.45) / sampleRate
        val a = sin(w) / 2.0 // Q 1
        val a0 = 1.0 + a
        k[0] = a / a0
        k[1] = 0.0
        k[2] = -k[0]
        k[3] = -2.0 * cos(w) / a0
        k[4] = (1.0 - a) / a0
    }

    companion object {
        private const val STAGES = 5

        /** The styles this class plays. */
        val STYLES = setOf(
            DjOutStyle.RADIO, DjOutStyle.JET, DjOutStyle.PAN, DjOutStyle.GATE, DjOutStyle.RISER, DjOutStyle.BACKSPIN,
        )
        const val RADIO_LOW_HZ = 500.0
        const val RADIO_HIGH_HZ = 2_800.0
        const val RADIO_GAIN = 1.4f
        const val JET_BASE_MS = 0.5f
        const val JET_DEPTH_MS = 5f
        const val JET_HZ = 0.4
        const val JET_MIX = 0.65f
        const val PAN_HZ = 0.8
        const val PAN_DEPTH = 0.9f
        const val GATE_EDGE_MS = 4f
        const val RISER_GAIN = 0.5f
        const val RISER_FROM_HZ = 500f
        const val RISER_SPAN = 16f

        /** The spin starts this many times faster than the song; it covers half of that in its length. */
        const val BACKSPIN_SPEED = 3f
        private const val BACKSPIN_REACH = BACKSPIN_SPEED / 2f
    }
}
