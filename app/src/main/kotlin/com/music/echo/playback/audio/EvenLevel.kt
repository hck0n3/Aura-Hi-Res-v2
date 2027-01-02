package iad1tya.echo.music.playback.audio

import iad1tya.echo.music.eq.audio.DEFAULT_UNKNOWN_LOUDNESS_DB
import iad1tya.echo.music.eq.audio.normalizationMultiplier
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.tan

/**
 * Row 2424: every song at one level, also with «Volumen seguro» off. A song louder than [TARGET_LUFS] goes down to it, with one gain
 * for the whole song, and none goes up: most already peak at full scale, and a raised one makes the true-peak limiter turn the voice
 * down on every bass hit (row 2339). The gain goes through the native stage of «Volumen seguro», before that limiter.
 */
object EvenLevel {
    /** Where YouTube's `loudnessDb` is 0. */
    const val TARGET_LUFS = -14.0

    /** What a song nobody knows the loudness of goes down, in dB: as the usual one. */
    private const val USUAL_DB = 4.0

    private val unknownGain = normalizationMultiplier(DEFAULT_UNKNOWN_LOUDNESS_DB, enabled = true)

    /** From the gain «Volumen seguro» would give it, which also raises. [known] false, or the app's guess: nobody knows how loud it is. */
    fun gain(safeGain: Float, known: Boolean): Float = when {
        !known || safeGain == unknownGain -> 10.0.pow(-USUAL_DB / 20.0).toFloat()
        safeGain > 0f -> min(1f, safeGain)
        else -> 1f
    }

    /** The power of one channel as an ear weighs it (ITU-R BS.1770). */
    class Ear(rate: Int) {
        private val head: DoubleArray
        private val low: DoubleArray
        private val kept = DoubleArray(4)
        private var sum = 0.0
        private var count = 0L

        init {
            val k = tan(PI * 1_681.974 / rate)
            val high = 10.0.pow(3.99984 / 20.0)
            val mid = high.pow(0.499667)
            val a0 = 1.0 + k / 0.707175 + k * k
            head = doubleArrayOf((high + mid * k / 0.707175 + k * k) / a0, 2.0 * (k * k - high) / a0, (high - mid * k / 0.707175 + k * k) / a0, 2.0 * (k * k - 1.0) / a0, (1.0 - k / 0.707175 + k * k) / a0)
            val l = tan(PI * 38.13547 / rate)
            val c0 = 1.0 + l / 0.500327 + l * l
            low = doubleArrayOf(1.0, -2.0, 1.0, 2.0 * (l * l - 1.0) / c0, (1.0 - l / 0.500327 + l * l) / c0)
        }

        fun hear(sample: Double) {
            val y = through(low, 2, through(head, 0, sample))
            sum += y * y
            count++
        }

        fun power(): Double = if (count > 0L) sum / count else 0.0

        private fun through(c: DoubleArray, at: Int, x: Double): Double {
            val y = c[0] * x + kept[at]
            kept[at] = c[1] * x - c[3] * y + kept[at + 1]
            kept[at + 1] = c[2] * x - c[4] * y
            return y
        }
    }

    /** How loud a song is, in LUFS, from the power of both channels in some parts of it; a pause is not how it sounds. */
    fun lufs(powers: List<Double>): Double? {
        val played = powers.filter { it > 1e-7 && it >= (powers.maxOrNull() ?: 0.0) * PAUSE }
        return if (played.isEmpty()) null else 10.0 * log10(played.average()) - 0.691
    }

    private const val PAUSE = 0.1
}
