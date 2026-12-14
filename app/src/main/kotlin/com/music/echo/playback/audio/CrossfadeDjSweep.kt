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

    /** Outgoing song's low-pass cutoff at its own fade progress [p]. */
    fun lowPassCutoffHz(p: Float): Float =
        exponentialInterpolate(LOW_PASS_START_HZ, LOW_PASS_END_HZ, sigmoid(p.coerceIn(0f, 1f)))

    /** Incoming song's high-pass cutoff at its own fade progress [p]. */
    fun highPassCutoffHz(p: Float): Float =
        exponentialInterpolate(HIGH_PASS_START_HZ, HIGH_PASS_END_HZ, sigmoid(p.coerceIn(0f, 1f)))
}
