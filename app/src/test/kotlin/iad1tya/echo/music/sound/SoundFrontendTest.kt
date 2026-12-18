package iad1tya.echo.music.sound

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1691 («Similitud por sonido»): the Kotlin front ends reproduce, against the golden vectors the two models were
 * validated with (the first second of the 3-s drum signal; the frames that second fully determines), the exact model input.
 * Tolerances: musicnn log-mel 2e-3 (the golden rounds the mel to float16 first: ≤ 2.1e-4; the rest is float error);
 * EfficientAT mel 1e-3 (the golden is torch float32).
 */
class SoundFrontendTest {

    private fun maxAbsDiff(a: FloatArray, b: FloatArray): Double {
        assertEquals(a.size, b.size)
        var m = 0.0
        for (i in a.indices) m = maxOf(m, abs(a[i].toDouble() - b[i]))
        return m
    }

    @Test
    fun `musicnn log-mel matches the golden frames`() {
        val wave = Npy.read("/sound/musicnn_wave_1s.npy")
        val golden = Npy.read("/sound/musicnn_logmel_first60.npy")
        assertEquals(listOf(60, 96), golden.shape.toList())
        val mel = SoundFrontend.Musicnn.logMel(wave.data)
        assertEquals(1 + 16000 / 256, mel.size)
        val ours = FloatArray(60 * 96) { mel[it / 96][it % 96] }
        val d = maxAbsDiff(ours, golden.data)
        assertTrue("max abs diff $d", d < 2e-3)
    }

    @Test
    fun `musicnn patch is time-major and refuses a short log-mel`() {
        val mel = Array(200) { t -> FloatArray(96) { b -> t * 1000f + b } }
        val p = SoundFrontend.Musicnn.patch(mel, 10)!!
        assertEquals(187 * 96, p.size)
        assertEquals(10_000f + 5, p[5])
        assertEquals(11_000f, p[96])
        assertNull(SoundFrontend.Musicnn.patch(mel, 14))
    }

    @Test
    fun `efficientat mel matches the golden frames, mel-major`() {
        val wave = Npy.read("/sound/efficientat_wave_1s.npy")
        val golden = Npy.read("/sound/efficientat_mel_first96.npy")
        assertEquals(listOf(128, 96), golden.shape.toList())
        val mel = SoundFrontend.EfficientAt.mel(wave.data)
        val frames = SoundFrontend.EfficientAt.frameCount(32000)
        assertEquals(100, frames)
        assertEquals(128 * frames, mel.size)
        val ours = FloatArray(128 * 96) { mel[(it / 96) * frames + it % 96] }
        val d = maxAbsDiff(ours, golden.data)
        assertTrue("max abs diff $d", d < 1e-3)
    }

    @Test
    fun `ten seconds give the trained input length`() {
        assertEquals(1000, SoundFrontend.EfficientAt.frameCount(320_000))
    }

    @Test
    fun `resampler keeps a tone and its level`() {
        for ((inRate, outRate) in listOf(48_000 to 16_000, 48_000 to 32_000, 44_100 to 16_000, 44_100 to 32_000)) {
            val f = 440.0
            val x = FloatArray(inRate) { (0.5 * sin(2 * PI * f * it / inRate)).toFloat() }
            val y = SoundFrontend.Resampler.resample(x, inRate, outRate)
            assertEquals(outRate, y.size)
            var worst = 0.0
            for (n in 1000 until outRate - 1000) worst = maxOf(worst, abs(y[n] - 0.5 * sin(2 * PI * f * n / outRate)))
            assertTrue("$inRate->$outRate error $worst", worst < 2e-3)
        }
    }

    @Test
    fun `resampler removes what the new rate cannot hold`() {
        val x = FloatArray(48_000) { (0.5 * sin(2 * PI * 12_000.0 * it / 48_000)).toFloat() } // above 8 kHz
        val y = SoundFrontend.Resampler.resample(x, 48_000, 16_000)
        var peak = 0.0
        for (n in 1000 until y.size - 1000) peak = maxOf(peak, abs(y[n].toDouble()))
        assertTrue("alias $peak", peak < 5e-3)
    }

    @Test
    fun `windows sit at 10 s, 25 s and the end, never off the clip`() {
        assertEquals(listOf(10.0, 25.0, 40.0), SoundFrontend.windowStarts(50.0))
        assertEquals(listOf(10.0, 25.0), SoundFrontend.windowStarts(37.0)) // the last full window (27 s) overlaps 25 s
        assertEquals(listOf(10.0), SoundFrontend.windowStarts(20.0))
        assertEquals(listOf(2.0), SoundFrontend.windowStarts(12.0))
        assertEquals(emptyList<Double>(), SoundFrontend.windowStarts(9.9))
    }
}
