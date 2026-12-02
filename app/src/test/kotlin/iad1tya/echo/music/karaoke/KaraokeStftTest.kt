package iad1tya.echo.music.karaoke

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** Mirrors the tests in limusic `crates/karaoke/src/stft.rs`. */
class KaraokeStftTest {

    @Test
    fun roundTrip() {
        val nFft = 6144
        val hop = 1024
        val len = 261120
        val stft = KaraokeStft(nFft, hop)

        // limusic's LCG, so the signal is the same one its test uses.
        var state = 12345
        val x = FloatArray(len) {
            state = state * 1103515245 + 12345
            ((state ushr 8).toFloat() / 16777216f) * 2f - 1f
        }

        val frames = stft.frames(len)
        val spec = stft.forward(x)
        val rec = stft.inverse(spec, frames)

        assertEquals(len, rec.size)
        var maxErr = 0f
        for (i in 0 until len) maxErr = maxOf(maxErr, abs(x[i] - rec[i]))
        assertTrue("max abs error $maxErr >= 1e-4", maxErr < 1e-4f)
    }

    @Test
    fun framesCount() {
        assertEquals(256, KaraokeStft(6144, 1024).frames(261120))
    }

    @Test
    fun sinePeakBin() {
        val nFft = 6144
        val fs = 44100f
        val freq = 1000f
        val stft = KaraokeStft(nFft, 1024)
        val x = FloatArray(44100 * 2) { sin(2f * PI.toFloat() * freq * (it / fs)) }

        val spec = stft.forward(x)
        val frames = stft.frames(x.size)
        val nBins = stft.nBins
        val mags = FloatArray(nBins)
        for (f in 0 until frames) {
            for (b in 0 until nBins) {
                val i = 2 * (f * nBins + b)
                mags[b] += hypot(spec[i], spec[i + 1])
            }
        }
        val peak = mags.indices.maxByOrNull { mags[it] }!!
        assertEquals((freq * nFft / fs).roundToInt(), peak)
    }
}
