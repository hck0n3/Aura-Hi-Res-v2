/**
 * Sample-rate conversion and channel layout for the karaoke pipeline, which separates at 44.1 kHz
 * stereo.
 *
 * Adapted from limusic `crates/karaoke/src/pipeline.rs` (GPL-3.0) for the channel handling
 * (mono duplicated, the first two channels of anything wider). limusic's karaoke crate has no
 * resampler (it reads 44.1 kHz WAV); the Kaiser-windowed sinc here is this port's own.
 */
package iad1tya.echo.music.karaoke

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Polyphase Kaiser-windowed sinc converter from [inRate] to [outRate]. [zeroCrossings] is the
 * half-length of the filter in samples of the lower of the two rates (taps per side are at least
 * that many). The cutoff is placed so the stopband starts at the lower rate's Nyquist frequency.
 * Instances are immutable and can be shared between threads.
 */
class KaraokeResampler(
    val inRate: Int,
    val outRate: Int,
    zeroCrossings: Int = 64,
    private val beta: Double = 9.0,
) {
    private val up: Int
    private val down: Int
    private val halfTaps: Int
    private val taps: Int
    private val cutoff: Double
    private val halfWidth: Double
    private val table: FloatArray?

    init {
        require(inRate > 0 && outRate > 0) { "Sample rates must be positive" }
        require(zeroCrossings >= 32) { "At least 32 zero crossings per side" }
        val g = gcd(inRate, outRate)
        up = outRate / g
        down = inRate / g
        val scale = min(1.0, outRate.toDouble() / inRate.toDouble())
        // Kaiser design formula: attenuation from beta, transition width from the filter length.
        val attenuation = beta / 0.1102 + 8.7
        val transition = (attenuation - 8.0) / (2.285 * 2.0 * PI * (2.0 * zeroCrossings))
        cutoff = scale * (0.5 - transition / 2.0)
        halfWidth = zeroCrossings / scale
        halfTaps = ceil(halfWidth).toInt()
        taps = 2 * halfTaps
        table = if (up <= MAX_TABLE_PHASES) buildTable() else null
    }

    /** Output length for [inputLength] samples: every output instant that falls inside the input. */
    fun outputLength(inputLength: Int): Int =
        ((inputLength.toLong() * up + down - 1) / down).toInt()

    fun process(input: FloatArray): FloatArray {
        if (up == down) return input.copyOf()
        val outLen = outputLength(input.size)
        val out = FloatArray(outLen)
        processRange(input, input.size, 0, outLen, out, 0)
        return out
    }

    /**
     * Outputs that only need the first [inputReady] samples of an input that will be [inputLength] long: those can be
     * computed now and never change once the rest arrives (karaoke plays a song while the end is still being made).
     */
    fun finalOutputs(inputReady: Int, inputLength: Int): Int {
        val total = outputLength(inputLength)
        if (inputReady >= inputLength) return total
        if (up == down) return inputReady
        // Output i reads input up to (i * down / up) + halfTaps.
        val lastBase = inputReady - 1 - halfTaps
        if (lastBase < 0) return 0
        return (((lastBase + 1).toLong() * up - 1) / down + 1).toInt().coerceAtMost(total)
    }

    /**
     * Outputs [from] until [to] of [input] (whose final length is [inputLength]; only the samples those outputs read
     * need to be there) into [out] from [outOffset]: exactly what [process] gives for them.
     */
    fun processRange(
        input: FloatArray,
        inputLength: Int,
        from: Int,
        to: Int,
        out: FloatArray,
        outOffset: Int,
        /** [input] holds the song's samples from this index on (a slice read from a [SongChannel]). */
        inputOffset: Int = 0,
    ) {
        if (up == down) {
            System.arraycopy(input, from - inputOffset, out, outOffset, to - from)
            return
        }
        val len = inputLength
        val coeffs = FloatArray(taps)
        for (i in from until to) {
            val num = i.toLong() * down
            val base = (num / up).toInt()
            val phase = (num % up).toInt()
            val c: FloatArray
            val off: Int
            if (table != null) {
                c = table
                off = phase * taps
            } else {
                fillKernel(phase.toDouble() / up, coeffs)
                c = coeffs
                off = 0
            }
            val first = base - halfTaps + 1
            var acc = 0f
            if (first >= 0 && first + taps <= len) {
                val at = first - inputOffset
                for (j in 0 until taps) acc += input[at + j] * c[off + j]
            } else {
                for (j in 0 until taps) {
                    val idx = first + j
                    if (idx in 0 until len) acc += input[idx - inputOffset] * c[off + j]
                }
            }
            out[outOffset + i - from] = acc
        }
    }

    /** The input samples outputs [from] until [to] read (clamped to the song): what a slice must hold. */
    fun inputNeeded(from: Int, to: Int, inputLength: Int): IntRange {
        if (up == down) return from until to
        val first = ((from.toLong() * down) / up).toInt() - halfTaps + 1
        val last = (((to - 1).toLong() * down) / up).toInt() + halfTaps
        return first.coerceAtLeast(0)..last.coerceAtMost(inputLength - 1)
    }

    /**
     * Outputs [from] until [to] of the song in [input] into [out] at the same indices, a chunk at a time: only one chunk and
     * the stretch of song it reads are ever on the heap.
     */
    internal fun processChannel(input: SongChannel, from: Int, to: Int, out: SongChannel, chunk: Int = 65_536) {
        val buf = FloatArray(chunk)
        var at = from
        while (at < to) {
            val end = minOf(to, at + chunk)
            val need = inputNeeded(at, end, input.size)
            val slice = if (need.isEmpty()) FloatArray(0) else input.read(need.first, need.last + 1)
            processRange(slice, input.size, at, end, buf, 0, inputOffset = if (need.isEmpty()) 0 else need.first)
            out.write(at, buf, 0, end - at)
            at = end
        }
    }

    private fun buildTable(): FloatArray {
        val t = FloatArray(up * taps)
        val row = FloatArray(taps)
        for (p in 0 until up) {
            fillKernel(p.toDouble() / up, row)
            System.arraycopy(row, 0, t, p * taps, taps)
        }
        return t
    }

    // Normalised to unity DC gain per phase, so a constant passes through without phase ripple.
    private fun fillKernel(frac: Double, out: FloatArray) {
        var sum = 0.0
        val tmp = DoubleArray(taps)
        for (j in 0 until taps) {
            val d = (j - halfTaps + 1) - frac
            val v = if (abs(d) >= halfWidth) 0.0 else {
                val x = 2.0 * cutoff * d
                val sinc = if (x == 0.0) 1.0 else sin(PI * x) / (PI * x)
                val r = d / halfWidth
                2.0 * cutoff * sinc * besselI0(beta * sqrt(1.0 - r * r)) / besselI0(beta)
            }
            tmp[j] = v
            sum += v
        }
        for (j in 0 until taps) out[j] = (tmp[j] / sum).toFloat()
    }

    companion object {
        private const val MAX_TABLE_PHASES = 4096

        /** One-shot conversion of a whole channel. */
        fun resample(input: FloatArray, inRate: Int, outRate: Int): FloatArray =
            KaraokeResampler(inRate, outRate).process(input)

        /**
         * Interleaved PCM with [channels] channels to a stereo pair: mono is duplicated, stereo
         * split, and wider layouts keep their first two (front left and right) channels, as
         * limusic's decoder does.
         */
        fun toStereo(interleaved: FloatArray, channels: Int): Pair<FloatArray, FloatArray> {
            require(channels >= 1) { "At least one channel" }
            val frames = interleaved.size / channels
            val left = FloatArray(frames)
            if (channels == 1) {
                System.arraycopy(interleaved, 0, left, 0, frames)
                return left to left.copyOf()
            }
            val right = FloatArray(frames)
            for (i in 0 until frames) {
                left[i] = interleaved[i * channels]
                right[i] = interleaved[i * channels + 1]
            }
            return left to right
        }

        private fun gcd(a: Int, b: Int): Int {
            var x = a; var y = b
            while (y != 0) { val t = x % y; x = y; y = t }
            return x
        }

        private fun besselI0(x: Double): Double {
            var sum = 1.0
            var term = 1.0
            val q = x * x / 4.0
            var k = 1
            while (true) {
                term *= q / (k.toDouble() * k.toDouble())
                sum += term
                if (term < sum * 1e-17) break
                k++
            }
            return sum
        }
    }
}
