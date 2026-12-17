package iad1tya.echo.music.playback.audio

import kotlin.math.exp
import kotlin.math.ln

/**
 * Row 1180 («Transición DJ»): where the two crossfade filters sit at fade progress p (0..1). The outgoing song's
 * low-pass closes from 20 kHz to 200 Hz, the incoming song's high-pass opens from 200 Hz to 20 Hz. Time follows an
 * S-curve (both songs keep most of their spectrum at the edges, the sweep happens in the middle) and frequency is
 * interpolated exponentially, because pitch is heard on a log scale.
 *
 * Adapted from maxrave-dev/core@a2fcc46f (GPL-3.0), media/media3/.../exoplayer/CrossfadeExoPlayerAdapter.kt
 * (`sigmoid`, `exponentialInterpolate`, `LPF_*`/`HPF_*`, `DJ_FILTER_SIGMOID_K`). Changed: the high-pass start (row 1206).
 */
object CrossfadeDjSweep {
    const val SIGMOID_K = 6f
    const val LOW_PASS_START_HZ = 20_000f
    const val LOW_PASS_END_HZ = 200f
    /**
     * Row 1206: where the outgoing low-pass ends, so the incoming song comes in without the band the outgoing one
     * leaves with (its bass) and keeps its body. SimpMusic's 2 kHz left only the treble of the incoming song
     * for the first part of the fade (treble against body +6 dB on pink-noise music, +14 dB on the test's tones):
     * the owner heard it come in too bright, harsh on the speakers.
     */
    const val HIGH_PASS_START_HZ = LOW_PASS_END_HZ
    const val HIGH_PASS_END_HZ = 20f

    fun sigmoid(t: Float, k: Float = SIGMOID_K): Float = 1f / (1f + exp(-k * (t - 0.5f)))

    fun exponentialInterpolate(start: Float, end: Float, t: Float): Float {
        if (start <= 0f || end <= 0f) return end
        return exp(ln(start) + (ln(end) - ln(start)) * t)
    }

    /**
     * Outgoing song's low-pass cutoff at its own fade progress [p]. Row 1355 (owner: «el efecto de salida … casi no se
     * nota»): an ease-out, not the S-curve, so the leaving song darkens in the first half of its sweep, while the
     * incoming song is still quiet (1 kHz at p ≈ 0.41, 632 Hz at p = 0.5; the S-curve reached 2 kHz there).
     */
    fun lowPassCutoffHz(p: Float): Float {
        val t = 1f - p.coerceIn(0f, 1f)
        return exponentialInterpolate(LOW_PASS_START_HZ, LOW_PASS_END_HZ, 1f - t * t)
    }

    /**
     * Row 1355: the low-pass resonance (Q of each of its two stages). Butterworth down to [RESONANCE_FROM_HZ], rising
     * (log-frequency) to [LOW_PASS_RESONANCE_Q] at [RESONANCE_FULL_HZ] and below: the moving peak at the cutoff is the
     * DJ-mixer sweep the ear follows. Measured on pink noise: +7.9 dB in the third-octave at the cutoff, peak +0.3 dB
     * over the dry signal (the processor's limiter takes back any overshoot). Near-open cutoffs stay transparent.
     */
    fun lowPassQ(cutoff: Float): Double {
        val span = ln(RESONANCE_FROM_HZ / RESONANCE_FULL_HZ)
        val k = (ln(RESONANCE_FROM_HZ / cutoff.coerceAtLeast(1f)) / span).coerceIn(0f, 1f)
        return BUTTERWORTH_Q + (LOW_PASS_RESONANCE_Q - BUTTERWORTH_Q) * k
    }

    const val BUTTERWORTH_Q = 0.7071067811865476
    const val LOW_PASS_RESONANCE_Q = 1.6
    const val RESONANCE_FROM_HZ = 8_000f
    const val RESONANCE_FULL_HZ = 2_000f

    /** Incoming song's high-pass cutoff at its own fade progress [p]. */
    fun highPassCutoffHz(p: Float): Float =
        exponentialInterpolate(HIGH_PASS_START_HZ, HIGH_PASS_END_HZ, sigmoid(p.coerceIn(0f, 1f)))
}
