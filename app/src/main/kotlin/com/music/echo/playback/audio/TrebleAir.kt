package iad1tya.echo.music.playback.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Row 2344: the part of «Recuperar agudos» that is heard on the online catalogue. Its Opus streams are full band, so the
 * harmonic generator of [HighFrequencyRestorationAudioProcessor] has nothing to rebuild there; this lifts the treble the
 * song really has, with a high shelf around [SHELF_HZ]: nothing is invented, so nothing can sound artificial.
 *
 * The lift follows the song: [LIFT_MIN_DB] when its treble is already bright, up to [LIFT_MAX_DB] when it is dull. The
 * brightness is the power above [TOP_HZ] against the 200 Hz to 4 kHz body, averaged over [FOLLOW_SECONDS], so the lift moves
 * far too slowly to be heard as pumping, and a quiet passage ([BODY_FLOOR]) leaves it where it was.
 *
 * Peaks: no sample passes the held peak of what comes in (or the -1 dBTP ceiling, whichever is higher). Where a peak leaves
 * no room only the ADDED treble gives way, never the music, and for [HOLD_SECONDS] + [RELEASE_SECONDS] instead of the
 * generator's 50 + 100 ms: with those, a loud master (peaks at full scale all the time) lost the whole lift.
 *
 * Audio thread only. Works in place on interleaved frames.
 */
internal class TrebleAir(val sampleRate: Int, private val channels: Int) {

    private val shelf = DoubleArray(5)
    private val state = DoubleArray(channels * 4)

    private val top = DoubleArray(5)
    private val topState = DoubleArray(4)
    private val lowA = onePole(BODY_FROM_HZ)
    private val highA = onePole(BODY_TO_HZ)
    private var low = 0.0
    private var high = 0.0
    private val keep = exp(-1.0 / (FOLLOW_SECONDS * sampleRate))
    private var bodyPower = 0.0
    private var topPower = 0.0
    private var weight = 0.0

    /** Share of the [LIFT_MAX_DB] shelf in use. */
    private var share = shareFor(LIFT_MIN_DB)

    private var add = DoubleArray(0)
    private var gains = DoubleArray(0)
    private var peak = 0.0
    private var peakHold = 0
    private var gain = 1.0
    private var gainHold = 0
    private val attackFrames = (ATTACK_SECONDS * sampleRate).roundToInt().coerceAtLeast(1)
    private val holdFrames = (HOLD_SECONDS * sampleRate).roundToInt()
    private val release = exp(-1.0 / (RELEASE_SECONDS * sampleRate))
    private val peakHoldFrames = (sampleRate / HighFrequencyRestorationAudioProcessor.HOLD_LOWEST_HZ).roundToInt()
    private val peakRelease = exp(-1.0 / (HighFrequencyRestorationAudioProcessor.RAMP_SECONDS * sampleRate))

    /** On/off crossfade position, 0..1; 0 = nothing left to add. */
    var mix = 0.0
        private set

    init {
        highShelf(shelf, SHELF_HZ, sampleRate, LIFT_MAX_DB)
        highPass(top, TOP_HZ, sampleRate)
    }

    /** The lift in use well above the shelf, in dB. */
    val liftDb: Double get() = 20.0 * log10(1.0 + share * (10.0.pow(LIFT_MAX_DB / 20.0) - 1.0))

    /** After a seek: nothing of the audio before it may ring on. The lift itself stays. */
    fun clear() {
        state.fill(0.0)
        topState.fill(0.0)
        low = 0.0
        high = 0.0
        peak = 0.0
        peakHold = 0
        gain = 1.0
        gainHold = 0
    }

    /** Lifts [frames] frames of [x]; [on] false ramps the lift out. */
    fun process(x: DoubleArray, frames: Int, on: Boolean, thin: Double) {
        val samples = frames * channels
        if (add.size < samples) add = DoubleArray(samples)
        if (gains.size < frames) gains = DoubleArray(frames)
        val target = if (on) 1.0 else 0.0
        val mixStep = 1.0 / (HighFrequencyRestorationAudioProcessor.RAMP_SECONDS * sampleRate)
        val shareStep = (targetShare() * (1.0 - THIN_CUT * thin) - share) * (1.0 - exp(-frames / (GLIDE_SECONDS * sampleRate))) / frames
        for (f in 0 until frames) {
            val first = f * channels
            mix = if (mix < target) minOf(target, mix + mixStep) else maxOf(target, mix - mixStep)
            share += shareStep
            var mono = 0.0
            var framePeak = 0.0
            for (c in 0 until channels) {
                val v = x[first + c]
                mono += v
                framePeak = maxOf(framePeak, abs(v))
                add[first + c] = mix * share * (biquad(shelf, state, c * 4, v) - v)
            }
            measure(mono / channels)
            val limit = limit(framePeak)
            var fits = 1.0
            for (k in first until first + channels) {
                if (abs(x[k] + add[k]) <= limit) continue
                val room = if (add[k] > 0.0) limit - x[k] else limit + x[k]
                fits = minOf(fits, (room / abs(add[k])).coerceIn(0.0, 1.0))
            }
            gains[f] = fits
        }
        var ahead = 1.0
        for (f in frames - 1 downTo 0) {
            ahead = minOf(gains[f], ahead + 1.0 / attackFrames)
            gains[f] = ahead
        }
        for (f in 0 until frames) {
            if (gains[f] <= gain) {
                gain = gains[f]
                gainHold = holdFrames
            } else if (gainHold > 0) {
                gainHold--
            } else {
                gain = minOf(gains[f], 1.0 - (1.0 - gain) * release)
            }
            for (k in f * channels until (f + 1) * channels) x[k] += gain * add[k]
        }
    }

    /** Same rule as the generator's limiter: the held peak, never under -1 dBTP nor past 16-bit full scale. */
    private fun limit(framePeak: Double): Double {
        if (framePeak >= peak) {
            peak = framePeak
            peakHold = peakHoldFrames
        } else if (peakHold > 0) {
            peakHold--
        } else {
            peak = maxOf(framePeak, peak * peakRelease)
        }
        return minOf(CrossfadeDjFilterAudioProcessor.TOP, maxOf(CrossfadeDjFilterAudioProcessor.CEILING, peak))
    }

    private fun measure(mono: Double) {
        low += lowA * (mono - low)
        high += highA * (mono - low - high)
        val t = biquad(top, topState, 0, mono)
        if (high * high > BODY_FLOOR || bodyPower > BODY_FLOOR * weight) {
            bodyPower = keep * bodyPower + high * high
            topPower = keep * topPower + t * t
            weight = keep * weight + 1.0
        }
    }

    private fun targetShare(): Double {
        if (weight * (1.0 - keep) < MEASURED_SHARE || bodyPower <= 0.0) return share
        val brightness = 10.0 * log10(topPower / bodyPower + 1e-12)
        val dull = ((BRIGHT_DB - brightness) / (BRIGHT_DB - DULL_DB)).coerceIn(0.0, 1.0)
        return shareFor(LIFT_MIN_DB + dull * (LIFT_MAX_DB - LIFT_MIN_DB))
    }

    private fun onePole(hz: Double) = 1.0 - exp(-2.0 * PI * hz / sampleRate)

    companion object {
        /** Row 2346: the owner asked for half of the first level (2.0 / 3.5). Measured on 19 songs: +0.9 to +1.7 dB at 14-16 kHz. */
        const val LIFT_MIN_DB = 1.0
        const val LIFT_MAX_DB = 1.75
        /** Row 2347: a song short of bass gets half the lift, so it never turns sharp. */
        const val THIN_CUT = 0.5
        const val SHELF_HZ = 9_000.0
        const val TOP_HZ = 10_000.0
        const val BRIGHT_DB = -12.0
        const val DULL_DB = -24.0
        const val FOLLOW_SECONDS = 4.0
        const val GLIDE_SECONDS = 1.0

        /** The shelf needs real room above it: not used under 32 kHz. */
        const val MIN_SAMPLE_RATE = 32_000

        const val ATTACK_SECONDS = 0.0003
        const val HOLD_SECONDS = 0.0003
        const val RELEASE_SECONDS = 0.002

        private const val BODY_FROM_HZ = 200.0
        private const val BODY_TO_HZ = 4_000.0
        private const val BODY_FLOOR = 1e-6
        private const val MEASURED_SHARE = 0.1

        private fun shareFor(db: Double) = (10.0.pow(db / 20.0) - 1.0) / (10.0.pow(LIFT_MAX_DB / 20.0) - 1.0)

        /** RBJ cookbook high shelf, slope 1. */
        private fun highShelf(into: DoubleArray, hz: Double, rate: Int, db: Double) {
            val a = 10.0.pow(db / 40.0)
            val w = 2.0 * PI * hz / rate
            val c = cos(w)
            val beta = 2.0 * sqrt(a) * sin(w) / sqrt(2.0)
            val a0 = (a + 1) - (a - 1) * c + beta
            into[0] = a * ((a + 1) + (a - 1) * c + beta) / a0
            into[1] = -2.0 * a * ((a - 1) + (a + 1) * c) / a0
            into[2] = a * ((a + 1) + (a - 1) * c - beta) / a0
            into[3] = 2.0 * ((a - 1) - (a + 1) * c) / a0
            into[4] = ((a + 1) - (a - 1) * c - beta) / a0
        }

        private fun highPass(into: DoubleArray, hz: Double, rate: Int) {
            val w = 2.0 * PI * hz / rate
            val alpha = sin(w) / sqrt(2.0)
            val a0 = 1.0 + alpha
            into[0] = (1.0 + cos(w)) / 2.0 / a0
            into[1] = -2.0 * into[0]
            into[2] = into[0]
            into[3] = -2.0 * cos(w) / a0
            into[4] = (1.0 - alpha) / a0
        }

        private fun biquad(co: DoubleArray, st: DoubleArray, at: Int, x: Double): Double {
            val y = co[0] * x + co[1] * st[at] + co[2] * st[at + 1] - co[3] * st[at + 2] - co[4] * st[at + 3]
            st[at + 1] = st[at]
            st[at] = x
            st[at + 3] = st[at + 2]
            st[at + 2] = y
            return y
        }
    }
}
