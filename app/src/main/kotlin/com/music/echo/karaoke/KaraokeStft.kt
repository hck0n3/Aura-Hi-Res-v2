/**
 * Short-time Fourier transform for the MDX separator.
 *
 * Adapted from limusic `crates/karaoke/src/stft.rs` (GPL-3.0): periodic Hann window, reflect padding
 * of `nFft / 2` on both sides, `1 + len / hop` frames, and an inverse normalised by the summed
 * squared window.
 *
 * Spectra are `FloatArray`s laid out `[frame][bin][re, im]`, `frames * nBins * 2` long.
 * Not thread-safe: it owns FFT plans with work arrays.
 */
package iad1tya.echo.music.karaoke

import kotlin.math.PI
import kotlin.math.cos

class KaraokeStft(val nFft: Int, val hop: Int) {
    private val window = FloatArray(nFft)
    private val fft = KaraokeRealFft(nFft)
    private val frameBuf = FloatArray(nFft)
    private val binBuf: FloatArray

    val nBins: Int get() = nFft / 2 + 1

    init {
        require(hop > 0) { "hop must be positive" }
        val twoPi = 2f * PI.toFloat()
        for (n in 0 until nFft) {
            window[n] = 0.5f - 0.5f * cos(twoPi * n.toFloat() / nFft.toFloat())
        }
        binBuf = FloatArray(2 * nBins)
    }

    fun frames(len: Int): Int = 1 + len / hop

    fun forward(x: FloatArray): FloatArray {
        val out = FloatArray(frames(x.size) * nBins * 2)
        forward(x, out)
        return out
    }

    /** [forward] into a caller-owned array of at least `frames(x.size) * nBins * 2` floats. */
    fun forward(x: FloatArray, out: FloatArray) {
        val len = x.size
        val pad = nFft / 2
        val totalLen = len + 2 * pad
        val padded = FloatArray(totalLen)
        for (i in 0 until totalLen) padded[i] = x[reflectIndex(i - pad, len)]

        val numFrames = frames(len)
        val stride = 2 * nBins
        require(out.size >= numFrames * stride) { "Spectrum buffer too small" }
        for (t in 0 until numFrames) {
            val start = t * hop
            for (n in 0 until nFft) frameBuf[n] = padded[start + n] * window[n]
            fft.forward(frameBuf, binBuf)
            System.arraycopy(binBuf, 0, out, t * stride, stride)
        }
    }

    /** Inverse of [forward]: returns `hop * (frames - 1)` samples. */
    fun inverse(spec: FloatArray, frames: Int): FloatArray {
        val stride = 2 * nBins
        val outLen = (frames - 1) * hop + nFft
        val overlapAdd = FloatArray(outLen)
        val windowSum = FloatArray(outLen)
        val nyquist = nFft / 2
        val scale = 1f / nFft.toFloat()

        for (t in 0 until frames) {
            System.arraycopy(spec, t * stride, binBuf, 0, stride)
            binBuf[1] = 0f
            if (nFft % 2 == 0) binBuf[2 * nyquist + 1] = 0f
            fft.inverse(binBuf, frameBuf)

            val start = t * hop
            for (n in 0 until nFft) {
                val w = window[n]
                overlapAdd[start + n] += (frameBuf[n] * scale) * w
                windowSum[start + n] += w * w
            }
        }

        for (i in 0 until outLen) {
            if (windowSum[i] >= 1e-8f) overlapAdd[i] /= windowSum[i]
        }

        val pad = nFft / 2
        return overlapAdd.copyOfRange(pad, outLen - pad)
    }

    private fun reflectIndex(i: Int, len: Int): Int {
        if (len <= 1) return 0
        var idx = i
        while (idx < 0 || idx >= len) {
            if (idx < 0) idx = -idx
            if (idx >= len) idx = 2 * len - 2 - idx
        }
        return idx
    }
}
