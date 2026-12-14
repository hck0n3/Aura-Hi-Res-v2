package iad1tya.echo.music.playback.audio

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Row 1200 («Recuperar agudos»): the effect is bit-exact and uncopied while off, on lossless or unknown sources, under
 * «Modo Fidelidad» and on full-band tracks; it finds a codec's cut from a synthetic band-limited signal, adds treble above
 * it mixed low (16-bit and float), never takes a sample past the dry peak or full scale, and survives NaN/infinite input.
 * The constants it states as measured ([CodecCutoffDetector.CLIFF_DB], [HighFrequencyRestorationAudioProcessor.MIX_GAIN])
 * are measured here.
 */
@Suppress("DEPRECATION")
class HighFrequencyRestorationAudioProcessorTest {

    private class Rig(
        val rate: Int,
        val encoding: Int,
        mime: String? = MimeTypes.AUDIO_AAC,
        var on: Boolean = true,
        var fidelity: Boolean = false,
    ) {
        val p = HighFrequencyRestorationAudioProcessor(fidelity = { fidelity }, switchOn = { on }).also {
            it.onSourceFormat(mime)
            it.configure(AudioProcessor.AudioFormat(rate, 2, encoding))
            it.flush()
        }
        var passedThrough = 0
        var processed = 0

        /** Feeds [x] on both channels in blocks; returns the left channel out. Both channels must come out alike. */
        fun feed(x: DoubleArray, block: Int = 1024): DoubleArray {
            val y = DoubleArray(x.size)
            var t = 0
            while (t < x.size) {
                val len = minOf(block, x.size - t)
                val input = block(encoding, x, t, len)
                val before = ByteArray(input.remaining()).also { input.duplicate().get(it) }
                p.queueInput(input)
                val out = p.output.order(ByteOrder.nativeOrder())
                if (out === input) {
                    passedThrough++
                    // Bit-exact: the same bytes, untouched.
                    assertTrue(before.contentEquals(ByteArray(out.remaining()).also { out.duplicate().get(it) }))
                } else {
                    processed++
                    assertFalse("the processor consumes the whole block", input.hasRemaining())
                }
                assertEquals("one frame out per frame in", len * 2 * bytes(encoding), out.remaining())
                for (i in 0 until len) {
                    val l = sample(encoding, out)
                    val r = sample(encoding, out)
                    if (!(l.isNaN() && r.isNaN())) assertEquals("channels alike", l, r, 1e-12)
                    y[t + i] = l
                }
                t += len
            }
            return y
        }
    }

    // ---- signals and measurements ----

    private fun bandLimitedNoise(rate: Int, slopeDbPerOctave: Double, cutoffHz: Double?, peak: Double, seed: Long = 7): DoubleArray {
        val n = 1 shl 17
        val rnd = Random(seed)
        val re = DoubleArray(n) { rnd.nextGaussian() }
        val im = DoubleArray(n)
        val (c, s) = tables(n)
        CodecCutoffDetector.fft(re, im, c, s)
        val exponent = slopeDbPerOctave / (20.0 * log10(2.0))
        for (k in 0 until n) {
            val bin = if (k <= n / 2) k else n - k
            val f = bin.toDouble() * rate / n
            val g = if (cutoffHz != null && f >= cutoffHz) 0.0 else if (f < 1_000.0) 1.0 else (f / 1_000.0).pow(exponent)
            re[k] *= g
            im[k] *= g
        }
        for (k in 0 until n) im[k] = -im[k]
        CodecCutoffDetector.fft(re, im, c, s)
        val max = re.maxOf { abs(it) }
        return DoubleArray(n) { re[it] / max * peak }
    }

    private fun tables(n: Int) = DoubleArray(n / 2) { cos(2 * PI * it / n) } to DoubleArray(n / 2) { sin(2 * PI * it / n) }

    /** Mean power per FFT bin in [lo, hi) Hz over [x] (Hann frames of 4096), in dB. */
    private fun bandDb(x: DoubleArray, rate: Int, lo: Double, hi: Double, from: Int = 0): Double {
        val n = CodecCutoffDetector.FFT_SIZE
        val (c, s) = tables(n)
        var sum = 0.0
        var count = 0
        var start = from
        while (start + n <= x.size) {
            val re = DoubleArray(n) { x[start + it] * (0.5 - 0.5 * cos(2 * PI * it / n)) }
            val im = DoubleArray(n)
            CodecCutoffDetector.fft(re, im, c, s)
            for (k in 1 until n / 2) {
                val f = k.toDouble() * rate / n
                if (f >= lo && f < hi) {
                    sum += re[k] * re[k] + im[k] * im[k]
                    count++
                }
            }
            start += n
        }
        return 10 * log10(sum / count + 1e-300)
    }

    private fun detect(x: DoubleArray, rate: Int): Int? {
        val d = CodecCutoffDetector(rate)
        for (v in x) if (d.add(if (abs(v) < 1e-12) 0.0 else (v * 32768).roundToInt() / 32768.0)) break
        assertTrue("enough audio to measure", d.done)
        return d.cutoffHz()
    }

    /** A rig already past its measurement on [x] (engaged if the cut was found); returns the whole output. */
    private fun engaged(rig: Rig, x: DoubleArray): DoubleArray {
        val y = rig.feed(x)
        assertEquals(HighFrequencyRestorationAudioProcessor.State.ENGAGED, rig.p.state)
        return y
    }

    // ---- off, bypasses and the gates ----

    @Test
    fun `off it hands every block on untouched and uncopied, float and 16-bit`() {
        for (enc in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)) {
            val rig = Rig(44_100, enc, on = false)
            val x = bandLimitedNoise(44_100, -6.0, 16_000.0, 0.5)
            rig.feed(x)
            assertEquals(0, rig.processed)
            assertEquals(HighFrequencyRestorationAudioProcessor.State.OFF, rig.p.state)
        }
    }

    @Test
    fun `lossless and unknown sources are never touched, even with a codec-like cut`() {
        for (mime in listOf(MimeTypes.AUDIO_FLAC, MimeTypes.AUDIO_ALAC, MimeTypes.AUDIO_RAW, MimeTypes.AUDIO_WAV, null)) {
            val rig = Rig(44_100, C.ENCODING_PCM_16BIT, mime = mime)
            rig.feed(bandLimitedNoise(44_100, -6.0, 16_000.0, 0.5))
            assertEquals("$mime", 0, rig.processed)
            assertEquals(HighFrequencyRestorationAudioProcessor.State.NOT_LOSSY, rig.p.state)
            assertEquals(0, rig.p.measuredCutoffHz)
        }
    }

    @Test
    fun `under Fidelity it is not in the pipeline, and Fidelity mid-song ramps it out`() {
        val gated = Rig(48_000, C.ENCODING_PCM_FLOAT, fidelity = true)
        assertFalse(gated.p.isActive)

        val rig = Rig(48_000, C.ENCODING_PCM_FLOAT)
        val x = bandLimitedNoise(48_000, -6.0, 16_000.0, 0.5)
        engaged(rig, x)
        rig.fidelity = true
        val before = rig.processed
        rig.feed(x.copyOfRange(0, 48_000))
        assertEquals(HighFrequencyRestorationAudioProcessor.State.FIDELITY, rig.p.state)
        // 100 ms of ramp (5 blocks of 1024 at 48 kHz), then the zero-copy pass-through.
        assertTrue(rig.processed - before in 1..6)
        assertTrue(rig.passedThrough > 0)
    }

    @Test
    fun `a full-band track is left alone, and so is Opus's 20 kHz edge`() {
        for (rate in listOf(44_100, 48_000)) {
            val rig = Rig(rate, C.ENCODING_PCM_16BIT, mime = MimeTypes.AUDIO_OPUS)
            rig.feed(bandLimitedNoise(rate, -6.0, null, 0.5))
            assertEquals(HighFrequencyRestorationAudioProcessor.State.NO_CUTOFF, rig.p.state)
            assertEquals(0, rig.processed)
        }
        val opus = Rig(48_000, C.ENCODING_PCM_16BIT, mime = MimeTypes.AUDIO_OPUS)
        opus.feed(bandLimitedNoise(48_000, -6.0, 20_000.0, 0.5))
        assertEquals(HighFrequencyRestorationAudioProcessor.State.FULL_BAND, opus.p.state)
        assertEquals(20_000.0, opus.p.measuredCutoffHz.toDouble(), CodecCutoffDetector.BAND_HZ)
        assertEquals(0, opus.processed)
    }

    // ---- the detector and its threshold (CLIFF_DB) ----

    @Test
    fun `the detector finds a codec cut within one band`() {
        for (rate in listOf(44_100, 48_000)) for (slope in listOf(-3.0, -6.0, -12.0)) for (cut in listOf(11_000.0, 16_000.0, 17_000.0)) {
            val found = detect(bandLimitedNoise(rate, slope, cut, 0.5), rate)
            assertTrue("$rate $slope $cut -> $found", found != null && abs(found - cut) <= CodecCutoffDetector.BAND_HZ)
        }
    }

    @Test
    fun `full-band music never looks cut, whatever its slope`() {
        for (rate in listOf(44_100, 48_000)) for (slope in listOf(-3.0, -6.0, -9.0, -12.0)) {
            assertNull("$rate $slope", detect(bandLimitedNoise(rate, slope, null, 0.5), rate))
        }
    }

    @Test
    fun `the cliff threshold sits between full band and a quiet 16-bit cut`() {
        // CLIFF_DB = 20: a full-band spectrum never drops 20 dB across 1 kHz (bands at 20 dB under the threshold still
        // read as full band), and a cut at -30 dBFS on 16 bits, whose noise floor fills the empty band, still counts.
        for (slope in listOf(-3.0, -6.0)) {
            assertEquals(16_000.0, detect(bandLimitedNoise(44_100, slope, 16_000.0, 0.03), 44_100)!!.toDouble(), CodecCutoffDetector.BAND_HZ)
        }
        val bands = DoubleArray(88) { if (it < 64) 1.0 else 10.0.pow(-(CodecCutoffDetector.CLIFF_DB - 1) / 10) }
        assertNull("a 19 dB drop is not a cut", CodecCutoffDetector.cutoffFromBands(bands, 250.0))
        val cut = DoubleArray(88) { if (it < 64) 1.0 else 10.0.pow(-(CodecCutoffDetector.CLIFF_DB + 1) / 10) }
        assertEquals(16_000, CodecCutoffDetector.cutoffFromBands(cut, 250.0))
        // A notch that comes back up is not a cut.
        val notch = DoubleArray(88) { if (it in 64..70) 1e-6 else 1.0 }
        assertNull(CodecCutoffDetector.cutoffFromBands(notch, 250.0))
    }

    @Test
    fun `what a measured cutoff means`() {
        assertEquals(HighFrequencyRestorationAudioProcessor.State.NO_CUTOFF, HighFrequencyRestorationAudioProcessor.decide(null))
        assertEquals(HighFrequencyRestorationAudioProcessor.State.FULL_BAND, HighFrequencyRestorationAudioProcessor.decide(19_000))
        assertEquals(HighFrequencyRestorationAudioProcessor.State.ENGAGED, HighFrequencyRestorationAudioProcessor.decide(18_750))
        assertEquals(HighFrequencyRestorationAudioProcessor.State.ENGAGED, HighFrequencyRestorationAudioProcessor.decide(10_000))
        assertEquals(HighFrequencyRestorationAudioProcessor.State.CUTOFF_TOO_LOW, HighFrequencyRestorationAudioProcessor.decide(9_750))
    }

    // ---- the effect itself and its level (MIX_GAIN) ----

    @Test
    fun `on, it adds treble above the cutoff, mixed about 6 dB under the last real kHz, float and 16-bit`() {
        for (rate in listOf(44_100, 48_000)) for (enc in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)) {
            val fc = 16_000.0
            val x = bandLimitedNoise(rate, -6.0, fc, 0.5)
            val rig = Rig(rate, enc)
            val y = engaged(rig, x)
            assertEquals(fc, rig.p.measuredCutoffHz.toDouble(), CodecCutoffDetector.BAND_HZ)
            val from = x.size / 2 // well past the measurement and the ramp
            val lastReal = bandDb(y, rate, fc - 1_000, fc, from)
            val firstNew = bandDb(y, rate, fc, fc + 1_000, from)
            // Measured from 500 Hz above the cut: the analysis window's own leakage fills its first bins.
            val rise = bandDb(y, rate, fc + 500, fc + 1_500, from) - bandDb(x, rate, fc + 500, fc + 1_500, from)
            assertTrue("$rate $enc: energy above the cutoff rises ($rise dB)", rise > 30)
            assertEquals("$rate $enc: mixed low", -6.0, firstNew - lastReal, 3.0)
            // The real band below is left as it was (what the generator leaks under fc is ~12 dB below it at most).
            val belowIn = bandDb(x, rate, fc - 4_000, fc - 2_000, from)
            val belowOut = bandDb(y, rate, fc - 4_000, fc - 2_000, from)
            assertEquals("$rate $enc: the real band is kept", belowIn, belowOut, 0.5)
        }
    }

    @Test
    fun `never louder than the real content just below the cutoff, for any usual slope`() {
        for (slope in listOf(-3.0, -9.0, -12.0)) for (fc in listOf(11_000.0, 18_000.0)) {
            val x = bandLimitedNoise(48_000, slope, fc, 0.5)
            val y = engaged(Rig(48_000, C.ENCODING_PCM_FLOAT), x)
            val from = x.size / 2
            val rel = bandDb(y, 48_000, fc, fc + 1_000, from) - bandDb(y, 48_000, fc - 1_000, fc, from)
            assertTrue("$slope $fc: $rel dB", rel <= 0.0 && rel >= -18.0)
        }
    }

    @Test
    fun `it ramps in, never with a step`() {
        val x = bandLimitedNoise(48_000, -6.0, 16_000.0, 0.5)
        val rig = Rig(48_000, C.ENCODING_PCM_FLOAT)
        val y = rig.feed(x)
        // The first processed sample is the dry one plus 1/4800 of the added treble.
        val first = (0 until x.size).first { y[it] != x[it].toFloat().toDouble() }
        assertTrue(abs(y[first] - x[first].toFloat()) < 1e-3)
        var maxStep = 0.0
        for (i in first until first + 48) maxStep = maxOf(maxStep, abs(y[i] - x[i].toFloat()))
        assertTrue("$maxStep", maxStep < 1e-2)
    }

    @Test
    fun `a new source is measured again and the effect ramps out meanwhile`() {
        val x = bandLimitedNoise(48_000, -6.0, 16_000.0, 0.5)
        val rig = Rig(48_000, C.ENCODING_PCM_16BIT)
        engaged(rig, x)
        rig.p.onSourceFormat(MimeTypes.AUDIO_OPUS)
        rig.feed(x.copyOfRange(0, 24_000))
        assertEquals(HighFrequencyRestorationAudioProcessor.State.MEASURING, rig.p.state)
        val pass = rig.passedThrough
        rig.feed(x.copyOfRange(0, 4_096))
        assertTrue("back to the zero-copy pass-through while measuring", rig.passedThrough > pass)
    }

    // ---- safety ----

    @Test
    fun `never past the dry peak or full scale, float and 16-bit`() {
        for (enc in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)) for (peak in listOf(0.999, 32_767.0 / 32_768.0, 0.5)) {
            val x = bandLimitedNoise(44_100, -3.0, 16_000.0, peak)
            val y = engaged(Rig(44_100, enc), x)
            val inPeak = x.maxOf { abs(if (enc == C.ENCODING_PCM_FLOAT) it.toFloat().toDouble() else (it * 32768).roundToInt() / 32768.0) }
            val outPeak = y.maxOf { abs(it) }
            val ceiling = maxOf(inPeak, CrossfadeDjFilterAudioProcessor.CEILING)
            assertTrue("$enc $peak: out $outPeak, in $inPeak", outPeak <= ceiling + 1.0 / 32768)
            assertTrue("$enc $peak: under full scale", outPeak <= CrossfadeDjFilterAudioProcessor.TOP + 1e-7)
        }
    }

    @Test
    fun `NaN and infinite float samples come out finite and never poison the generator`() {
        val x = bandLimitedNoise(48_000, -6.0, 16_000.0, 0.5)
        val rig = Rig(48_000, C.ENCODING_PCM_FLOAT)
        engaged(rig, x)
        val bad = x.copyOfRange(0, 4_096)
        bad[10] = Double.NaN
        bad[11] = Double.POSITIVE_INFINITY
        bad[12] = Double.NEGATIVE_INFINITY
        val y = rig.feed(bad)
        assertTrue(y.all { it.isFinite() })
        assertTrue("the NaN sample reads as silence plus the added treble", abs(y[10]) < 0.05)
        val after = rig.feed(x.copyOfRange(4_096, 48_000))
        assertTrue(after.all { it.isFinite() })
        assertEquals(HighFrequencyRestorationAudioProcessor.State.ENGAGED, rig.p.state)
        assertTrue("treble still added", bandDb(after, 48_000, 16_500.0, 17_500.0) - bandDb(x, 48_000, 16_500.0, 17_500.0, 4_096) > 30)
    }

    private companion object {
        fun bytes(encoding: Int) = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2

        fun block(encoding: Int, x: DoubleArray, from: Int, len: Int): ByteBuffer {
            val buf = ByteBuffer.allocateDirect(len * 2 * bytes(encoding)).order(ByteOrder.nativeOrder())
            for (i in from until from + len) repeat(2) {
                if (encoding == C.ENCODING_PCM_FLOAT) {
                    buf.putFloat(x[i].toFloat())
                } else {
                    buf.putShort((x[i] * 32768).roundToInt().coerceIn(-32768, 32767).toShort())
                }
            }
            buf.flip()
            return buf
        }

        fun sample(encoding: Int, out: ByteBuffer): Double =
            if (encoding == C.ENCODING_PCM_FLOAT) out.float.toDouble() else out.short / 32768.0
    }
}
