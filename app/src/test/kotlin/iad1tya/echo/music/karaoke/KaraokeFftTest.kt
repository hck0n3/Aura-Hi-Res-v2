package iad1tya.echo.music.karaoke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

class KaraokeFftTest {

    private fun naiveDft(x: FloatArray): DoubleArray {
        val n = x.size
        val bins = n / 2 + 1
        val out = DoubleArray(2 * bins)
        for (k in 0 until bins) {
            var re = 0.0
            var im = 0.0
            for (j in 0 until n) {
                // (k * j) % n keeps the angle small, so the reference itself stays exact.
                val a = -2.0 * PI * ((k.toLong() * j) % n).toDouble() / n
                re += x[j] * cos(a)
                im += x[j] * sin(a)
            }
            out[2 * k] = re
            out[2 * k + 1] = im
        }
        return out
    }

    private fun checkAgainstDft(n: Int) {
        val fft = KaraokeRealFft(n)
        val rnd = Random(n)
        repeat(3) {
            val x = FloatArray(n) { rnd.nextFloat() * 2f - 1f }
            val ref = naiveDft(x)
            val got = FloatArray(2 * fft.bins)
            fft.forward(x, got)
            var maxErr = 0.0
            var maxRef = 0.0
            for (i in ref.indices) {
                maxErr = max(maxErr, abs(got[i] - ref[i]))
                maxRef = max(maxRef, abs(ref[i]))
            }
            assertTrue("n=$n relative error ${maxErr / maxRef}", maxErr / maxRef < 1e-5)

            val back = FloatArray(n)
            fft.inverse(got, back)
            var rtErr = 0.0
            for (j in 0 until n) rtErr = max(rtErr, abs(back[j] / n - x[j]).toDouble())
            assertTrue("n=$n round trip error $rtErr", rtErr < 1e-5)
        }
    }

    @Test
    fun realFftMatchesNaiveDft6144() = checkAgainstDft(6144)

    @Test
    fun realFftMatchesNaiveDft5120() = checkAgainstDft(5120)

    @Test
    fun oddAndSmallSizesMatchNaiveDft() {
        for (n in intArrayOf(2, 6, 15, 30, 45, 100, 135)) checkAgainstDft(n)
    }

    @Test
    fun complexFftOfImpulseIsFlat() {
        val fft = KaraokeComplexFft(3072)
        val data = FloatArray(2 * 3072)
        data[0] = 1f
        fft.forward(data)
        for (k in 0 until 3072) {
            assertEquals(1f, data[2 * k], 1e-6f)
            assertEquals(0f, data[2 * k + 1], 1e-6f)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsSizeWithPrimeFactor7() {
        KaraokeRealFft(7 * 64)
    }
}
