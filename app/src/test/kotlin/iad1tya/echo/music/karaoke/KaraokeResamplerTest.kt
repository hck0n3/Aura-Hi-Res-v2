package iad1tya.echo.music.karaoke

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

class KaraokeResamplerTest {

    private fun sine(rate: Int, seconds: Int, freq: Double, amp: Double) =
        FloatArray(rate * seconds) { (amp * sin(2.0 * PI * freq * it / rate)).toFloat() }

    /** Frequency from upward zero crossings and amplitude from RMS, away from the edges. */
    private fun measure(x: FloatArray, rate: Int): Pair<Double, Double> {
        val from = rate / 10
        val to = x.size - rate / 10
        var first = -1.0
        var last = -1.0
        var crossings = 0
        var sumSq = 0.0
        for (i in from until to) {
            sumSq += x[i].toDouble() * x[i]
            if (x[i - 1] < 0f && x[i] >= 0f) {
                val pos = (i - 1) + x[i - 1] / (x[i - 1] - x[i]).toDouble()
                if (first < 0) first = pos else crossings++
                last = pos
            }
        }
        val freq = crossings * rate / (last - first)
        val amp = sqrt(sumSq / (to - from)) * sqrt(2.0)
        return freq to amp
    }

    private fun check(inRate: Int, outRate: Int) {
        val input = sine(inRate, 2, 1000.0, 0.5)
        val out = KaraokeResampler.resample(input, inRate, outRate)
        val expectedLen = input.size.toDouble() * outRate / inRate
        assertTrue("length ${out.size} vs $expectedLen", abs(out.size - expectedLen) <= 1.0)
        val (freq, amp) = measure(out, outRate)
        assertEquals(1000.0, freq, 10.0)
        assertEquals(0.5, amp, 0.005)
    }

    @Test
    fun sine48kTo44k1KeepsFrequencyAndAmplitude() = check(48000, 44100)

    @Test
    fun sine44k1To48kKeepsFrequencyAndAmplitude() = check(44100, 48000)

    @Test
    fun otherRatioKeepsFrequencyAndAmplitude() = check(96000, 44100)

    @Test
    fun aliasedToneIsSuppressedWhenDownsampling() {
        // 23 kHz is above 44.1 kHz's Nyquist: it would fold to 21.1 kHz if not filtered.
        val out = KaraokeResampler.resample(sine(48000, 1, 23000.0, 0.5), 48000, 44100)
        var peak = 0f
        for (i in 4410 until out.size - 4410) peak = maxOf(peak, abs(out[i]))
        assertTrue("alias peak $peak", peak < 0.5f * 1e-3f)
    }

    @Test
    fun sameRateIsACopy() {
        val x = floatArrayOf(0.1f, -0.2f, 0.3f)
        assertArrayEquals(x, KaraokeResampler.resample(x, 44100, 44100), 0f)
    }

    @Test
    fun toStereoDuplicatesMonoSplitsStereoAndKeepsFrontPair() {
        val (ml, mr) = KaraokeResampler.toStereo(floatArrayOf(1f, 2f), 1)
        assertArrayEquals(floatArrayOf(1f, 2f), ml, 0f)
        assertArrayEquals(floatArrayOf(1f, 2f), mr, 0f)
        val (sl, sr) = KaraokeResampler.toStereo(floatArrayOf(1f, 2f, 3f, 4f), 2)
        assertArrayEquals(floatArrayOf(1f, 3f), sl, 0f)
        assertArrayEquals(floatArrayOf(2f, 4f), sr, 0f)
        val (wl, wr) = KaraokeResampler.toStereo(floatArrayOf(1f, 2f, 9f, 3f, 4f, 9f), 3)
        assertArrayEquals(floatArrayOf(1f, 3f), wl, 0f)
        assertArrayEquals(floatArrayOf(2f, 4f), wr, 0f)
    }
}
