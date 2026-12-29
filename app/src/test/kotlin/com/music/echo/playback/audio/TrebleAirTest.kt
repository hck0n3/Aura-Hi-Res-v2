package iad1tya.echo.music.playback.audio

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Row 2344 («Recuperar agudos» was not heard on streaming): a full-band Opus track gets a gentle lift of its own treble,
 * more when it is dull, also on a loud master; the voice band, the peak, lossless files, silence and «Modo Fidelidad» are
 * left as they were.
 */
@Suppress("DEPRECATION")
class TrebleAirTest {

    private val rate = 48_000

    private class Rig(val encoding: Int, mime: String = MimeTypes.AUDIO_OPUS) {
        var on = true
        var fidelity = false
        val p = HighFrequencyRestorationAudioProcessor(fidelity = { fidelity }, switchOn = { on }).also {
            it.onSourceFormat("A", mime)
            it.configure(AudioProcessor.AudioFormat(48_000, 2, encoding))
            it.flush(AudioProcessor.StreamMetadata.Builder().setPeriodUid("A").build())
        }
        var untouched = 0
        var blocks = 0

        fun feed(x: DoubleArray, block: Int = 1024): DoubleArray {
            val y = DoubleArray(x.size)
            val float = encoding == C.ENCODING_PCM_FLOAT
            var t = 0
            while (t < x.size) {
                val n = minOf(block, x.size - t)
                val b = ByteBuffer.allocateDirect(n * 8).order(ByteOrder.nativeOrder())
                for (i in t until t + n) repeat(2) {
                    if (float) b.putFloat(x[i].toFloat()) else b.putShort((x[i] * 32768).roundToInt().coerceIn(-32768, 32767).toShort())
                }
                b.flip()
                p.queueInput(b)
                val out = p.output.order(ByteOrder.nativeOrder())
                blocks++
                if (out === b) untouched++
                for (i in t until t + n) {
                    y[i] = if (float) out.float.toDouble() else out.short / 32768.0
                    val right = if (float) out.float.toDouble() else out.short / 32768.0
                    assertEquals("channels alike", y[i], right, 0.0)
                }
                t += n
            }
            return y
        }
    }

    /** Noise whose level above 1 kHz falls [slope] dB per octave, full band, with or without a full bass (row 2347). */
    private fun noise(slope: Double, peak: Double, seconds: Int = 8, seed: Long = 3, bass: Double = 16.0): DoubleArray {
        val n = 1 shl 15
        val rnd = Random(seed)
        val re = DoubleArray(n) { rnd.nextGaussian() }
        val im = DoubleArray(n)
        val c = DoubleArray(n / 2) { kotlin.math.cos(2 * PI * it / n) }
        val s = DoubleArray(n / 2) { sin(2 * PI * it / n) }
        CodecCutoffDetector.fft(re, im, c, s)
        for (k in 0 until n) {
            val f = minOf(k, n - k).toDouble() * rate / n
            val g = if (f in 40.0..120.0) bass else if (f < 1_000) 1.0 else (f / 1_000).pow(slope / 6.0206)
            re[k] *= g
            im[k] *= -g
        }
        CodecCutoffDetector.fft(re, im, c, s)
        val max = re.maxOf { abs(it) }
        return DoubleArray(seconds * rate) { re[it % n] / max * peak }
    }

    /** Power of [x] around [hz] over its second half, in dB, from a comb of correlations. */
    private fun levelDb(x: DoubleArray, hz: Double): Double {
        var sum = 0.0
        val n = 4096
        var at = x.size / 2
        while (at + n <= x.size) {
            for (k in -4..4) {
                val w = 2 * PI * (hz + k * 60) / rate
                var a = 0.0
                var b = 0.0
                for (i in 0 until n) {
                    val v = x[at + i] * (0.5 - 0.5 * kotlin.math.cos(2 * PI * i / n))
                    a += v * kotlin.math.cos(w * i)
                    b += v * sin(w * i)
                }
                sum += a * a + b * b
            }
            at += n
        }
        return 10 * log10(sum + 1e-30)
    }

    private fun rise(x: DoubleArray, y: DoubleArray, hz: Double) = levelDb(y, hz) - levelDb(x, hz)

    @Test
    fun `a full-band Opus track gets its treble lifted, more when it is dull, and its voice band is kept`() {
        for (enc in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)) {
            val bright = noise(0.0, 0.5)
            val dull = noise(-12.0, 0.5)
            val yb = Rig(enc).feed(bright)
            val yd = Rig(enc).feed(dull)
            assertEquals("$enc bright", TrebleAir.LIFT_MIN_DB, rise(bright, yb, 15_000.0), 0.3)
            assertEquals("$enc dull", TrebleAir.LIFT_MAX_DB, rise(dull, yd, 15_000.0), 0.4)
            for (hz in listOf(300.0, 1_000.0, 3_000.0)) {
                assertEquals("$enc bright $hz", 0.0, rise(bright, yb, hz), 0.15)
                assertEquals("$enc dull $hz", 0.0, rise(dull, yd, hz), 0.15)
            }
            // The «s» region moves far less than the air above it.
            assertTrue("$enc sibilance", rise(dull, yd, 6_000.0) < 0.8)
        }
    }

    @Test
    fun `a loud master clipped at full scale still gets a real part of the lift and never passes its own peak`() {
        val x = noise(-4.0, 1.5).let { n -> DoubleArray(n.size) { n[it].coerceIn(-1.0, 32767.0 / 32768) } }
        for (enc in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)) {
            val y = Rig(enc).feed(x)
            assertTrue("$enc: ${rise(x, y, 14_000.0)} dB", rise(x, y, 14_000.0) > 0.6)
            assertTrue("$enc", y.all { abs(it) <= 1.0 })
        }
    }

    @Test
    fun `under the ceiling the peak never passes it`() {
        val y = Rig(C.ENCODING_PCM_FLOAT).feed(noise(-3.0, 0.88))
        assertTrue("${y.maxOf { abs(it) }}", y.maxOf { abs(it) } <= CrossfadeDjFilterAudioProcessor.CEILING + 1e-6)
    }

    @Test
    fun `lossless, Fidelity and the switch off leave every block untouched`() {
        val x = noise(-6.0, 0.5, seconds = 2)
        val flac = Rig(C.ENCODING_PCM_16BIT, MimeTypes.AUDIO_FLAC).also { it.feed(x) }
        assertEquals(flac.blocks, flac.untouched)
        val off = Rig(C.ENCODING_PCM_16BIT).also { it.on = false; it.feed(x) }
        assertEquals(off.blocks, off.untouched)
        for (stop in listOf<(Rig) -> Unit>({ it.on = false }, { it.fidelity = true })) {
            val rig = Rig(C.ENCODING_PCM_FLOAT)
            rig.feed(x)
            assertEquals(0, rig.untouched)
            stop(rig)
            rig.feed(x)
            // 100 ms of ramp, then the same buffer again.
            assertTrue("${rig.untouched} of ${rig.blocks}", rig.untouched >= rig.blocks / 2 - 7)
        }
    }

    @Test
    fun `a song short of bass has the rest lowered, not the bass (row 2347)`() {
        val x = noise(-6.0, 0.5, seconds = 40, bass = 3.0)
        val y = Rig(C.ENCODING_PCM_16BIT).feed(x)
        assertTrue("body ${rise(x, y, 2_000.0)}", rise(x, y, 2_000.0) < -0.8)
        assertTrue("over the bass, the treble is not lifted either", rise(x, y, 15_000.0) < 0.0)
        assertTrue("no louder", y.maxOf { abs(it) } <= x.maxOf { abs(it) } * 1.05)
    }

    @Test
    fun `it comes in without a step`() {
        val x = noise(-6.0, 0.5, seconds = 1)
        val y = Rig(C.ENCODING_PCM_FLOAT).feed(x)
        assertTrue((0 until 48).all { abs(y[it] - x[it]) < 5e-3 })
    }

    @Test
    fun `silence stays silent, also right after a seek out of loud music`() {
        val rig = Rig(C.ENCODING_PCM_FLOAT)
        rig.feed(noise(-6.0, 0.9, seconds = 2))
        rig.p.onSeek()
        rig.p.flush(AudioProcessor.StreamMetadata.Builder().setPeriodUid("A").build())
        assertTrue(rig.feed(DoubleArray(8_192)).all { it == 0.0 })
    }

    @Test
    fun `a broken float sample never sticks`() {
        val rig = Rig(C.ENCODING_PCM_FLOAT)
        val x = noise(-6.0, 0.5, seconds = 1)
        x[1_000] = Double.NaN
        x[1_001] = Double.POSITIVE_INFINITY
        assertTrue(rig.feed(x).all { it.isFinite() && abs(it) <= 1.0 })
    }

    private fun Rig.next(uid: String, mime: String, rate: Int = 48_000) {
        p.onSourceFormat(uid, mime)
        if (rate != 48_000) p.configure(AudioProcessor.AudioFormat(rate, 2, encoding))
        p.onSinkConfigured(uid)
        p.flush(AudioProcessor.StreamMetadata.Builder().setPeriodUid(uid).build())
    }

    @Test
    fun `a gapless Opus successor keeps the lift, a FLAC one only its 100 ms way out`() {
        val x = noise(-12.0, 0.5)
        val rig = Rig(C.ENCODING_PCM_FLOAT)
        val steady = rig.feed(x)
        rig.next("B", MimeTypes.AUDIO_OPUS)
        val b = rig.feed(x.copyOfRange(0, 16_384))
        assertEquals(0, rig.untouched)
        assertEquals("same lift from the first moment", rise(x, steady, 15_000.0), rise(x.copyOfRange(0, 16_384), b, 15_000.0), 0.5)
        rig.next("C", MimeTypes.AUDIO_FLAC)
        val before = rig.blocks
        rig.feed(x)
        assertTrue(rig.blocks - before - rig.untouched in 1..6)
    }

    @Test
    fun `a new sample rate starts afresh, and below 32 kHz there is no lift`() {
        val rig = Rig(C.ENCODING_PCM_16BIT)
        val x = noise(-6.0, 0.5, seconds = 2)
        rig.feed(x)
        rig.next("B", MimeTypes.AUDIO_OPUS, 44_100)
        val y = rig.feed(x)
        assertTrue((0 until 48).all { abs(y[it] - x[it]) < 5e-3 })
        assertEquals(0, rig.untouched)
        rig.next("C", MimeTypes.AUDIO_OPUS, 24_000)
        val before = rig.blocks
        rig.feed(x.copyOfRange(0, 24_000))
        assertEquals(rig.blocks - before, rig.untouched)
    }
}
