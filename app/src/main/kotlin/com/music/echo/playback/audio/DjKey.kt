package iad1tya.echo.music.playback.audio

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Row 2366 («canciones que combinen»): the musical key of a stretch of a song, from how strong each of the twelve notes is in it
 * (Krumhansl and Kessler's profiles). Fed off the main and audio threads by [iad1tya.echo.music.playback.DjAheadMeasure], never by
 * playback. Same numbers as `song_key.rs` in Aura PC.
 *
 * A key is a place on the wheel DJs mix by: 1 to 12 for the major ones, 13 to 24 for the minor ones, each with its relative major
 * twelve before it; 0 = no notes.
 */
class DjKey {
    private var step = 0
    private var rate = 0.0
    private var sum = 0.0
    private var summed = 0
    private val slow = DoubleArray(WINDOW)
    private var filled = 0
    private val total = DoubleArray(12)
    private val note = IntArray(WINDOW / 2 + 1)
    private val weight = DoubleArray(WINDOW / 2 + 1)
    private val shape = DoubleArray(WINDOW) { 0.5 - 0.5 * cos(2.0 * PI * it / (WINDOW - 1)) }

    /** The block, read in place. */
    fun feed(buffer: ByteBuffer, isFloat: Boolean, channels: Int, sampleRate: Int) {
        val size = if (isFloat) 4 else 2
        var pos = buffer.position()
        while (pos + size * channels <= buffer.limit()) {
            var frame = 0.0
            for (c in 0 until channels) {
                frame += if (isFloat) buffer.getFloat(pos + c * size).toDouble() else buffer.getShort(pos + c * size) / 32768.0
            }
            pos += size * channels
            push(frame / channels, sampleRate)
        }
    }

    fun push(sample: Double, sampleRate: Int) {
        if (step == 0) start(sampleRate)
        sum += if (sample.isFinite()) sample else 0.0
        if (++summed < step) return
        slow[filled++] = sum / step
        sum = 0.0
        summed = 0
        if (filled < WINDOW) return
        listen()
        System.arraycopy(slow, WINDOW / 2, slow, 0, WINDOW / 2)
        filled = WINDOW / 2
    }

    /** The key of all that was heard. */
    fun key(): Int {
        val mean = total.average()
        if (total.all { abs(it - mean) < 1e-6 }) return 0
        var best = -Double.MAX_VALUE
        var key = 0
        for (first in 0 until 12) {
            val major = likeness(first, mean, MAJOR)
            if (major > best) {
                best = major
                key = (first * 7 + 7) % 12 + 1
            }
            val minor = likeness(first, mean, MINOR)
            if (minor > best) {
                best = minor
                key = ((first + 3) * 7 + 7) % 12 + 13
            }
        }
        return key
    }

    private fun likeness(first: Int, mean: Double, scale: DoubleArray): Double {
        val middle = scale.average()
        var both = 0.0
        var ours = 0.0
        for (i in 0 until 12) {
            both += (total[(first + i) % 12] - mean) * (scale[i] - middle)
            ours += (scale[i] - middle) * (scale[i] - middle)
        }
        return both / sqrt(ours)
    }

    private fun start(sampleRate: Int) {
        step = (sampleRate / RATE).roundToInt().coerceAtLeast(1)
        rate = sampleRate.toDouble() / step
        for (bin in note.indices) {
            val hz = bin * rate / WINDOW
            note[bin] = -1
            if (hz <= LOWEST_HZ || hz >= HIGHEST_HZ) continue
            val n = 69.0 + 12.0 * log2(hz / 440.0)
            val off = (n - n.roundToInt()) / 0.2
            note[bin] = n.roundToInt() % 12
            weight[bin] = exp(-off * off)
        }
    }

    private fun listen() {
        val re = DoubleArray(WINDOW) { slow[it] * shape[it] }
        val im = DoubleArray(WINDOW)
        transform(re, im)
        var loudest = 0.0
        for (i in note.indices) {
            re[i] = hypot(re[i], im[i])
            if (re[i] > loudest) loudest = re[i]
        }
        val now = DoubleArray(12)
        for (i in note.indices) if (note[i] >= 0) now[note[i]] += ln(1.0 + 20.0 * re[i] / (loudest + 1e-3)) * weight[i]
        val most = now.max()
        for (i in 0 until 12) total[i] += now[i] / (most + 1e-9)
    }

    /** The Fourier transform of a power of two of samples, in place. */
    private fun transform(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                re[i] = re[j].also { re[j] = re[i] }
                im[i] = im[j].also { im[j] = im[i] }
            }
        }
        var half = 1
        while (half < n) {
            for (k in 0 until half) {
                val angle = -PI * k / half
                val c = cos(angle)
                val s = sin(angle)
                var a = k
                while (a < n) {
                    val b = a + half
                    val x = re[b] * c - im[b] * s
                    val y = re[b] * s + im[b] * c
                    re[b] = re[a] - x
                    im[b] = im[a] - y
                    re[a] += x
                    im[a] += y
                    a += half * 2
                }
            }
            half *= 2
        }
    }

    companion object {
        /** Two overlapping windows of this many samples at a time, about 0.75 s each. */
        private const val WINDOW = 8_192
        private const val RATE = 11_025.0
        private const val LOWEST_HZ = 60.0
        private const val HIGHEST_HZ = 2_000.0
        private val MAJOR = doubleArrayOf(6.35, 2.23, 3.48, 2.33, 4.38, 4.09, 2.52, 5.19, 2.39, 3.66, 2.29, 2.88)
        private val MINOR = doubleArrayOf(6.33, 2.68, 3.52, 5.38, 2.60, 3.53, 2.54, 4.75, 3.98, 2.69, 3.34, 3.17)

        /** How far apart two keys are on the wheel: 0 and 1 go together. */
        fun distance(a: Int, b: Int): Int {
            val around = abs((a - 1) % 12 - (b - 1) % 12)
            val apart = minOf(around, 12 - around)
            return if (apart > 0 && (a - 1) / 12 != (b - 1) / 12) apart + 1 else apart
        }
    }
}
