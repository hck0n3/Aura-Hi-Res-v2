package iad1tya.echo.music.playback.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Row 2347: a song recorded with little bass («Coqueta») sounded thin and sharp next to a full one («Flex»). It gets its
 * balance by lowering what is above the bass ([SHELF_HZ], up to [TILT_MAX_DB]), never by raising the bass: a loud master
 * has no room for more, and raised bass would make the limiter pull the voice down again (rows 2339 and 2342).
 *
 * How thin a song is: its 40 to 120 Hz against its 250 Hz to 4 kHz, in windows of [WINDOW_SECONDS]. The fullest window of the
 * song decides, so the arrangement does not: a breakdown never engages it and one full passage settles the song as full.
 * Windows without bass (an intro, a voice alone) say nothing, and nothing is done before [WINDOWS_TO_DECIDE] have bass. It
 * comes and goes over [GLIDE_SECONDS] (under 0.1 dB a second), and a new song lets go of it in [RELEASE_SECONDS].
 * From [FULL_DB] up nothing is done; from [THIN_DB] down the whole tilt, fading out towards [NO_BASS_DB].
 *
 * Audio thread only. Works in place on interleaved frames.
 */
internal class BassBalance(sampleRate: Int, private val channels: Int) {

    private val shelf = DoubleArray(5)
    private val state = DoubleArray(channels * 4)
    private val bassHp = DoubleArray(5)
    private val bassLp = DoubleArray(5)
    private val bodyHp = DoubleArray(5)
    private val bodyLp = DoubleArray(5)
    private val measureState = DoubleArray(24)
    private val rate = sampleRate.toDouble()
    private val windowFrames = (WINDOW_SECONDS * sampleRate).toInt()
    private val mixStep = 1.0 / (HighFrequencyRestorationAudioProcessor.RAMP_SECONDS * sampleRate)
    private var bassPower = 0.0
    private var bodyPower = 0.0
    private var measuredFrames = 0
    private var windows = 0
    private var fullest = NO_BASS_DB
    private var peak = 0.0
    private var mix = 0.0

    /** How thin the song is, 0 (full) to 1, as heard now. */
    var thin = 0.0
        private set

    init {
        highShelf(shelf, SHELF_HZ, rate, -TILT_MAX_DB)
        pass(bassHp, true, 40.0, rate)
        pass(bassLp, false, 120.0, rate)
        pass(bodyHp, true, 250.0, rate)
        pass(bodyLp, false, 4_000.0, rate)
    }

    /** After a seek: nothing of the audio before it may ring on. The balance itself stays. */
    fun clear() {
        state.fill(0.0)
        measureState.fill(0.0)
        peak = 0.0
    }

    /** The next song starts without the balance and is measured on its own. */
    fun newSong() {
        bassPower = 0.0
        bodyPower = 0.0
        measuredFrames = 0
        windows = 0
        fullest = NO_BASS_DB
    }

    fun process(x: DoubleArray, frames: Int, on: Boolean) {
        val target = if (on) 1.0 else 0.0
        val goal = decided()
        val seconds = if (windows == 0) RELEASE_SECONDS else GLIDE_SECONDS
        val step = (goal - thin) * (1.0 - exp(-frames / (seconds * rate))) / frames
        for (f in 0 until frames) {
            val first = f * channels
            mix = if (mix < target) minOf(target, mix + mixStep) else maxOf(target, mix - mixStep)
            thin += step
            var mono = 0.0
            for (c in 0 until channels) {
                val v = x[first + c]
                mono += v
                peak = maxOf(peak * PEAK_KEEP, abs(v))
                val limit = minOf(CrossfadeDjFilterAudioProcessor.TOP, maxOf(CrossfadeDjFilterAudioProcessor.CEILING, peak))
                val y = v + mix * thin * (biquad(shelf, state, c * 4, v) - v)
                // A clipped bass can come out rounder and a hair higher than it went in: never past the song's own peak.
                x[first + c] = if (abs(y) > limit) y.coerceIn(-maxOf(limit, abs(v)), maxOf(limit, abs(v))) else y
            }
            measure(mono / channels)
        }
        if (goal == 0.0 && thin < 1e-4) thin = 0.0
    }

    private fun measure(mono: Double) {
        val m = measureState
        var bass = biquad(bassHp, m, 0, mono)
        bass = biquad(bassLp, m, 4, bass)
        bass = biquad(bassLp, m, 8, bass)
        var body = biquad(bodyHp, m, 12, mono)
        body = biquad(bodyLp, m, 16, body)
        bassPower += bass * bass
        bodyPower += body * body
        if (++measuredFrames < windowFrames) return
        val db = 10.0 * log10(bassPower / (bodyPower + 1e-12) + 1e-12)
        if (bodyPower / measuredFrames > BODY_FLOOR && db > NO_BASS_DB) {
            windows++
            fullest = maxOf(fullest, db)
        }
        bassPower = 0.0
        bodyPower = 0.0
        measuredFrames = 0
    }

    private fun decided(): Double {
        if (windows < WINDOWS_TO_DECIDE) return 0.0
        val lacking = ((FULL_DB - fullest) / (FULL_DB - THIN_DB)).coerceIn(0.0, 1.0)
        val present = ((fullest - NO_BASS_DB) / NO_BASS_FADE_DB).coerceIn(0.0, 1.0)
        return lacking * present
    }

    companion object {
        /** Fullest window measured (row 2347): «Flex» +6.8 dB, left alone; «Coqueta» +0.5 dB. */
        const val TILT_MAX_DB = 1.25
        const val SHELF_HZ = 170.0
        const val FULL_DB = 4.0
        const val THIN_DB = 0.0
        const val NO_BASS_DB = -18.0
        const val NO_BASS_FADE_DB = 6.0
        const val WINDOW_SECONDS = 3.0
        const val WINDOWS_TO_DECIDE = 4
        const val GLIDE_SECONDS = 8.0
        const val RELEASE_SECONDS = 0.5
        private const val PEAK_KEEP = 0.99998
        private const val BODY_FLOOR = 1e-6

        /** RBJ cookbook high shelf, slope 1. */
        private fun highShelf(into: DoubleArray, hz: Double, rate: Double, db: Double) {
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

        private fun pass(into: DoubleArray, high: Boolean, hz: Double, rate: Double) {
            val w = 2.0 * PI * hz / rate
            val alpha = sin(w) / sqrt(2.0)
            val a0 = 1.0 + alpha
            val edge = if (high) 1.0 + cos(w) else 1.0 - cos(w)
            into[0] = edge / 2.0 / a0
            into[1] = (if (high) -edge else edge) / a0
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
