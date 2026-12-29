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
 * Review 1: a cutoff measured too low is raised as soon as real content shows above it; almost nothing folds back below
 * Nyquist; the level follows the real band just below the cutoff (a lone tone makes almost nothing); track identity comes
 * from the period id, a same-format gapless successor carries the cutoff over, and a flush never cuts the effect off.
 * Row 2344: this file tests the generator alone (`trebleLift = false`); the lift is in TrebleAirTest.
 * The constants it states as measured ([CodecCutoffDetector.CLIFF_DB], [HighFrequencyRestorationAudioProcessor.LEVEL_DB],
 * [HighFrequencyRestorationAudioProcessor.SOURCE_TOP_FRACTION]) are measured here.
 */
@Suppress("DEPRECATION")
class HighFrequencyRestorationAudioProcessorTest {

    private class Rig(
        val rate: Int,
        val encoding: Int,
        mime: String? = MimeTypes.AUDIO_AAC,
        var on: Boolean = true,
        var fidelity: Boolean = false,
        uid: Any? = null,
    ) {
        val p = HighFrequencyRestorationAudioProcessor(fidelity = { fidelity }, switchOn = { on }, trebleLift = false).also {
            it.onSourceFormat(uid, mime)
            it.configure(AudioProcessor.AudioFormat(rate, 2, encoding))
            if (uid != null) it.flush(period(uid)) else it.flush()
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
        for (v in x) {
            d.add(if (abs(v) < 1e-12) 0.0 else (v * 32768).roundToInt() / 32768.0)
            if (d.done) break
        }
        assertTrue("enough audio to measure", d.done)
        return (d.result() as? CodecCutoffDetector.Cut.At)?.hz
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
        fun search(b: DoubleArray, floor: Double = 0.0) = CodecCutoffDetector.search(b, 250.0, CodecCutoffDetector.SEARCH_FROM_HZ, floor)
        val bands = DoubleArray(88) { if (it < 64) 1.0 else 10.0.pow(-(CodecCutoffDetector.CLIFF_DB - 1) / 10) }
        assertEquals("a 19 dB drop is not a cut", CodecCutoffDetector.Cut.None, search(bands))
        val cut = DoubleArray(88) { if (it < 64) 1.0 else 10.0.pow(-(CodecCutoffDetector.CLIFF_DB + 1) / 10) }
        assertEquals(CodecCutoffDetector.Cut.At(16_000), search(cut))
        // A notch that comes back up is not a cut.
        val notch = DoubleArray(88) { if (it in 64..70) 1e-6 else 1.0 }
        assertEquals(CodecCutoffDetector.Cut.None, search(notch))
        // Review 1: a cliff on a band quieter than the floor decides nothing.
        assertEquals(CodecCutoffDetector.Cut.TooQuiet, search(cut, floor = 2.0))
    }

    @Test
    fun `what a measured cutoff means`() {
        assertEquals(HighFrequencyRestorationAudioProcessor.State.NO_CUTOFF, HighFrequencyRestorationAudioProcessor.decide(null))
        assertEquals(HighFrequencyRestorationAudioProcessor.State.FULL_BAND, HighFrequencyRestorationAudioProcessor.decide(19_000))
        assertEquals(HighFrequencyRestorationAudioProcessor.State.ENGAGED, HighFrequencyRestorationAudioProcessor.decide(18_750))
        assertEquals(HighFrequencyRestorationAudioProcessor.State.ENGAGED, HighFrequencyRestorationAudioProcessor.decide(10_000))
        assertEquals(HighFrequencyRestorationAudioProcessor.State.CUTOFF_TOO_LOW, HighFrequencyRestorationAudioProcessor.decide(9_750))
    }

    // ---- the effect itself and its level (LEVEL_DB) ----

    @Test
    fun `on, it adds treble above the cutoff, mixed under the last real kHz, float and 16-bit`() {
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
            // Review 1: the whole new band carries a quarter (-6 dB) of the last 2 real kHz, so its first kHz sits lower.
            assertTrue("$rate $enc: mixed low (${firstNew - lastReal} dB)", firstNew - lastReal in -16.0..-6.0)
            // The real band below is left as it was (what the generator leaks under fc is ~12 dB below it at most).
            val belowIn = bandDb(x, rate, fc - 4_000, fc - 2_000, from)
            val belowOut = bandDb(y, rate, fc - 4_000, fc - 2_000, from)
            assertEquals("$rate $enc: the real band is kept", belowIn, belowOut, 0.5)
        }
    }

    @Test
    fun `never louder than the real content just below the cutoff, for any usual slope`() {
        // Measured (review 1): the first new kHz sits 8 to 20 dB under the last real one, the first 2 kHz 7.7 to 18 dB under
        // the last 2 (LEVEL_DB bounds the whole band at -6 dB).
        for (rate in listOf(44_100, 48_000)) for (slope in listOf(-3.0, -6.0, -9.0, -12.0)) for (fc in listOf(11_000.0, 16_000.0, 18_000.0)) {
            val x = bandLimitedNoise(rate, slope, fc, 0.5)
            val y = engaged(Rig(rate, C.ENCODING_PCM_FLOAT), x)
            val from = x.size / 2
            val rel = bandDb(y, rate, fc, fc + 1_000, from) - bandDb(y, rate, fc - 1_000, fc, from)
            val rel2 = bandDb(y, rate, fc, fc + 2_000, from) - bandDb(y, rate, fc - 2_000, fc, from)
            assertTrue("$rate $slope $fc: $rel dB", rel <= -6.0 && rel >= -22.0)
            assertTrue("$rate $slope $fc: $rel2 dB", rel2 <= HighFrequencyRestorationAudioProcessor.LEVEL_DB)
        }
    }

    @Test
    fun `a lone tone under the cutoff makes almost nothing above it (review 1, item 3)`() {
        // The reviewer's case: engaged at 16 kHz, then tones only. With a fixed gain a 9.6 kHz tone made 19.2 kHz at -3 dB
        // of it and a 13 kHz tone an inharmonic 18.1 kHz at -9 dB. Measured now: 39 to 93 dB under the tone, all added
        // content together (the worst, 13 kHz, is the stated limit: part of a tone within ~1 kHz under the level's window
        // counts as content just below the cutoff).
        val rate = 44_100
        for (f0 in listOf(9_000.0, 9_600.0, 10_500.0, 13_000.0, 15_000.0)) {
            val rig = Rig(rate, C.ENCODING_PCM_FLOAT)
            engaged(rig, bandLimitedNoise(rate, -6.0, 16_000.0, 0.5))
            val x = DoubleArray(rate) { 0.1 * sin(2 * PI * f0 * it / rate) }
            val y = rig.feed(x)
            assertEquals(HighFrequencyRestorationAudioProcessor.State.ENGAGED, rig.p.state)
            var added = 0.0
            var tone = 0.0
            for (i in rate / 2 until rate) {
                val d = y[i] - x[i].toFloat()
                added += d * d
                tone += x[i] * x[i]
            }
            val db = 10 * log10(added / tone + 1e-30)
            assertTrue("$f0 Hz: added $db dB re the tone", db < -35.0)
        }
    }

    @Test
    fun `what folds back below Nyquist stays far under the added band (review 1, item 2)`() {
        // A multitone with integer cycles per 32768 samples: every component the squarer makes is a known sum or difference
        // of two tones, or a sum past Nyquist folded back (fs - sum). Measured: the folded share is 29 to 39 dB under the
        // added band (the first version: 9 to 20 dB).
        for (rate in listOf(44_100, 48_000)) for (fc in listOf(16_000.0, 18_000.0)) {
            val share = foldedShareDb(rate, fc)
            assertTrue("$rate $fc: folded share $share dB", share < -28.0)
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
        rig.p.onSourceFormat(null, MimeTypes.AUDIO_OPUS)
        rig.feed(x.copyOfRange(0, 24_000))
        assertEquals(HighFrequencyRestorationAudioProcessor.State.MEASURING, rig.p.state)
        val pass = rig.passedThrough
        rig.feed(x.copyOfRange(0, 4_096))
        assertTrue("back to the zero-copy pass-through while measuring", rig.passedThrough > pass)
    }

    // ---- review 1: the cutoff is watched, and raised, never lowered ----

    @Test
    fun `a cutoff measured too low on the intro is raised as soon as real content shows above it (review 1, item 1)`() {
        // The reviewer's case: an intro with nothing above 12 kHz decides 12 kHz; the song then has real content to 16 kHz.
        for (rate in listOf(44_100, 48_000)) {
            val intro = bandLimitedNoise(rate, -6.0, 12_000.0, 0.3, seed = 1)
            val body = bandLimitedNoise(rate, -6.0, 16_000.0, 0.5, seed = 2)
            val rig = Rig(rate, C.ENCODING_PCM_FLOAT)
            engaged(rig, intro)
            assertEquals(12_000.0, rig.p.measuredCutoffHz.toDouble(), CodecCutoffDetector.BAND_HZ)
            var raisedAt = -1
            val y = DoubleArray(body.size)
            var t = 0
            while (t < body.size) {
                val len = minOf(1024, body.size - t)
                rig.feed(body.copyOfRange(t, t + len)).copyInto(y, t)
                if (raisedAt < 0 && rig.p.measuredCutoffHz > 12_250) raisedAt = t + len
                t += len
            }
            // One watched frame every ~0.7 s: measured ~65 ms here, never more than 0.75 s.
            assertTrue("$rate: raised after ${raisedAt * 1000 / rate} ms", raisedAt in 0..(rate * 3 / 4))
            assertEquals(16_000.0, rig.p.measuredCutoffHz.toDouble(), CodecCutoffDetector.BAND_HZ)
            // Then nothing is added over the real 12-16 kHz: each kHz 17 dB or more under it (measured 17.5 to 75).
            val from = rate
            val added = DoubleArray(body.size) { y[it] - body[it].toFloat() }
            for (lo in listOf(12_000.0, 13_000.0, 14_000.0, 15_000.0)) {
                val rel = bandDb(added, rate, lo, lo + 1_000, from) - bandDb(body, rate, lo, lo + 1_000, from)
                assertTrue("$rate $lo: added $rel dB re the real content", rel < -15.0)
                assertEquals("$rate $lo: real band kept", bandDb(body, rate, lo, lo + 1_000, from), bandDb(y, rate, lo, lo + 1_000, from), 0.3)
            }
            // Never lowered again: the intro's 12 kHz cliff coming back changes nothing.
            rig.feed(intro)
            assertEquals(16_000.0, rig.p.measuredCutoffHz.toDouble(), CodecCutoffDetector.BAND_HZ)
        }
    }

    @Test
    fun `a band that turns out complete stops the effect for the track`() {
        val rig = Rig(48_000, C.ENCODING_PCM_FLOAT)
        engaged(rig, bandLimitedNoise(48_000, -6.0, 14_000.0, 0.5))
        rig.feed(bandLimitedNoise(48_000, -6.0, null, 0.5, seed = 3).copyOfRange(0, 48_000))
        assertTrue("${rig.p.state}", rig.p.state == HighFrequencyRestorationAudioProcessor.State.NO_CUTOFF ||
            rig.p.state == HighFrequencyRestorationAudioProcessor.State.FULL_BAND)
        val pass = rig.passedThrough
        rig.feed(bandLimitedNoise(48_000, -6.0, null, 0.5, seed = 4).copyOfRange(0, 8_192))
        assertTrue("back to the zero-copy pass-through", rig.passedThrough > pass)
    }

    @Test
    fun `frames too quiet to tell a cut from the noise floor decide nothing`() {
        // Float, so no 16-bit floor fills the empty band: only the quiet gate (QUIET_MARGIN_DB) keeps it from deciding.
        val rig = Rig(44_100, C.ENCODING_PCM_FLOAT)
        rig.feed(bandLimitedNoise(44_100, -6.0, 16_000.0, 0.01))
        assertEquals(HighFrequencyRestorationAudioProcessor.State.MEASURING, rig.p.state)
        assertEquals(0, rig.processed)
        // Loud enough later: decided (re-measured at the watch's pace, one frame in WATCH_STRIDE).
        rig.feed(bandLimitedNoise(44_100, -6.0, 16_000.0, 0.5, seed = 9))
        rig.feed(bandLimitedNoise(44_100, -6.0, 16_000.0, 0.5, seed = 10))
        rig.feed(bandLimitedNoise(44_100, -6.0, 16_000.0, 0.5, seed = 11))
        assertEquals(HighFrequencyRestorationAudioProcessor.State.ENGAGED, rig.p.state)
        assertEquals(16_000.0, rig.p.measuredCutoffHz.toDouble(), CodecCutoffDetector.BAND_HZ)
    }

    // ---- review 1: which track is playing, gapless boundaries and flushes ----

    @Test
    fun `a gapless successor with the same codec carries the cutoff over, without a gap`() {
        val rate = 48_000
        val rig = Rig(rate, C.ENCODING_PCM_FLOAT, uid = "A")
        val a = bandLimitedNoise(rate, -6.0, 16_000.0, 0.5, seed = 1)
        val ya = engaged(rig, a)
        val steady = bandDb(DoubleArray(a.size) { ya[it] - a[it].toFloat() }, rate, 16_500.0, 17_500.0, a.size / 2)
        // The decoder reports B's format ahead of its audio (as it does), then the sink reaches B.
        rig.p.onSourceFormat("B", MimeTypes.AUDIO_AAC)
        rig.p.flush(period("B"))
        val pass = rig.passedThrough
        val b = bandLimitedNoise(rate, -6.0, 16_000.0, 0.5, seed = 2)
        val yb = rig.feed(b.copyOfRange(0, 8_192))
        assertEquals(HighFrequencyRestorationAudioProcessor.State.ENGAGED, rig.p.state)
        assertTrue(rig.p.carriedOver)
        assertEquals("no pass-through block at the boundary", pass, rig.passedThrough)
        val first = bandDb(DoubleArray(8_192) { yb[it] - b[it].toFloat() }, rate, 16_500.0, 17_500.0)
        assertEquals("the added treble goes on at its level", steady, first, 3.0)
        rig.feed(b)
        assertFalse("then confirmed by B's own measurement", rig.p.carriedOver)
        assertEquals(HighFrequencyRestorationAudioProcessor.State.ENGAGED, rig.p.state)
    }

    @Test
    fun `a carried-over cutoff is dropped at once when the new track has content above it`() {
        val rate = 48_000
        val rig = Rig(rate, C.ENCODING_PCM_FLOAT, uid = "A")
        engaged(rig, bandLimitedNoise(rate, -6.0, 14_000.0, 0.5))
        rig.p.onSourceFormat("B", MimeTypes.AUDIO_AAC)
        rig.p.flush(period("B"))
        val b = bandLimitedNoise(rate, -6.0, null, 0.5, seed = 5)
        var t = 0
        while (rig.p.state == HighFrequencyRestorationAudioProcessor.State.ENGAGED && t < b.size) {
            rig.feed(b.copyOfRange(t, t + 1024))
            t += 1024
        }
        // One analysed frame (4096 samples, ~85 ms) is enough.
        assertTrue("dropped after $t samples", t <= 2 * CodecCutoffDetector.FFT_SIZE)
        rig.feed(b.copyOfRange(t, t + rate / 5))
        val pass = rig.passedThrough
        rig.feed(b.copyOfRange(0, 4_096))
        assertTrue("ramped out, then the zero-copy pass-through", rig.passedThrough > pass)
    }

    @Test
    fun `a lossless track after a lossy one never gets the effect, even when its format arrives late (review 1, item 4)`() {
        for (late in listOf(false, true)) {
            val rate = 44_100
            val rig = Rig(rate, C.ENCODING_PCM_16BIT, uid = "A")
            engaged(rig, bandLimitedNoise(rate, -6.0, 16_000.0, 0.5))
            if (!late) rig.p.onSourceFormat("B", MimeTypes.AUDIO_FLAC)
            rig.p.flush(period("B"))
            val flac = bandLimitedNoise(rate, -6.0, 16_000.0, 0.5, seed = 6)
            // Unknown or lossless: it ramps out over RAMP_SECONDS (never in), then hands every block on untouched.
            rig.feed(flac.copyOfRange(0, rate / 5))
            assertEquals(HighFrequencyRestorationAudioProcessor.State.NOT_LOSSY, rig.p.state)
            if (late) rig.p.onSourceFormat("B", MimeTypes.AUDIO_FLAC)
            val processed = rig.processed
            rig.feed(flac)
            assertEquals("late=$late: nothing processed on the FLAC track after the ramp", processed, rig.processed)
            assertEquals(HighFrequencyRestorationAudioProcessor.State.NOT_LOSSY, rig.p.state)
        }
    }

    @Test
    fun `a flush of the previous pipeline after the sink moved on does not take the track back (round 2, item 2)`() {
        // DefaultAudioSink leaving its int16 chain for Aura's float route: configure(B) and the float pipeline's flush (no
        // period id), then the delegate's own flush of the OLD configuration's pipeline, which carries A's period id.
        val rate = 44_100
        val rig = Rig(rate, C.ENCODING_PCM_FLOAT, uid = "A")
        engaged(rig, bandLimitedNoise(rate, -6.0, 16_000.0, 0.5))
        rig.p.onSourceFormat("B", MimeTypes.AUDIO_FLAC)
        rig.p.onSinkConfigured("B")
        rig.p.flush()
        rig.p.flush(period("A"))
        val flac = bandLimitedNoise(rate, -6.0, 16_000.0, 0.5, seed = 6)
        rig.feed(flac.copyOfRange(0, rate / 5))
        val processed = rig.processed
        rig.feed(flac)
        assertEquals(HighFrequencyRestorationAudioProcessor.State.NOT_LOSSY, rig.p.state)
        assertEquals("the FLAC cliff is never taken for A's codec", processed, rig.processed)
        assertEquals(0, rig.p.measuredCutoffHz)
        // Plain int16 gapless still moves to the next period: configure(C), then the flush that carries C's period id.
        rig.p.onSourceFormat("C", MimeTypes.AUDIO_AAC)
        rig.p.onSinkConfigured("C")
        rig.p.flush(period("C"))
        engaged(rig, bandLimitedNoise(rate, -6.0, 16_000.0, 0.5, seed = 7))
    }

    @Test
    fun `the next track's format arriving early does not disturb the one playing`() {
        val rig = Rig(48_000, C.ENCODING_PCM_FLOAT, uid = "A")
        val x = bandLimitedNoise(48_000, -6.0, 16_000.0, 0.5)
        engaged(rig, x)
        rig.p.onSourceFormat("B", MimeTypes.AUDIO_FLAC)
        val pass = rig.passedThrough
        rig.feed(x.copyOfRange(0, 24_000))
        assertEquals(HighFrequencyRestorationAudioProcessor.State.ENGAGED, rig.p.state)
        assertEquals("A keeps its effect until the sink reaches B", pass, rig.passedThrough)
    }

    @Test
    fun `a seek keeps the effect running instead of cutting it off (review 1, item 5)`() {
        val rate = 48_000
        val rig = Rig(rate, C.ENCODING_PCM_FLOAT, uid = "A")
        val x = bandLimitedNoise(rate, -6.0, 16_000.0, 0.5)
        val y0 = engaged(rig, x)
        val steady = bandDb(DoubleArray(x.size) { y0[it] - x[it].toFloat() }, rate, 16_500.0, 17_500.0, x.size / 2)
        rig.p.onSeek()
        rig.p.flush(period("A"))
        val y = rig.feed(x.copyOfRange(10_000, 10_000 + 4_096))
        val first = bandDb(DoubleArray(4_096) { y[it] - x[10_000 + it].toFloat() }, rate, 16_500.0, 17_500.0)
        assertEquals(HighFrequencyRestorationAudioProcessor.State.ENGAGED, rig.p.state)
        assertEquals("no ramp from silence after the seek", steady, first, 3.0)
    }

    @Test
    fun `a seek into silence or a quiet passage after loud music makes no burst (round 2, item 1)`() {
        val rate = 48_000
        for (enc in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)) {
            val rig = Rig(rate, enc, uid = "A")
            val loud = bandLimitedNoise(rate, -6.0, 16_000.0, 0.9, seed = 1)
            engaged(rig, loud)
            // Into digital silence: nothing at all comes out (the old filter memory rang at -29 to -40 dBFS for ~1 ms).
            rig.p.onSeek()
            rig.p.flush(period("A"))
            val silent = rig.feed(DoubleArray(4_096))
            assertTrue("$enc: silence stays silent (${silent.maxOf { abs(it) }})", silent.all { it == 0.0 })
            // Into a -40 dBFS passage: its first 20 ms carry no more added treble than its steady state (the old memory, the
            // level and the limiter made a 20 ms burst 31 dB over it).
            rig.feed(loud.copyOfRange(0, rate / 2))
            rig.p.onSeek()
            rig.p.flush(period("A"))
            val quiet = bandLimitedNoise(rate, -6.0, 16_000.0, 0.01, seed = 2)
            val y = rig.feed(quiet.copyOfRange(0, rate))
            assertEquals(HighFrequencyRestorationAudioProcessor.State.ENGAGED, rig.p.state)
            fun addedRms(from: Int, to: Int): Double {
                var sum = 0.0
                for (i in from until to) {
                    val dry = if (enc == C.ENCODING_PCM_FLOAT) quiet[i].toFloat().toDouble() else (quiet[i] * 32768).roundToInt() / 32768.0
                    sum += (y[i] - dry) * (y[i] - dry)
                }
                return 10 * log10(sum / (to - from) + 1e-30)
            }
            val burst = addedRms(0, rate / 50)
            val steady = addedRms(rate / 2, rate)
            assertTrue("$enc: first 20 ms $burst dB, steady $steady dB", burst <= steady + 6.0)
        }
    }

    @Test
    fun `seeks inside a track never switch the effect off for the rest of it (round 2, item 3)`() {
        val rate = 44_100
        val rig = Rig(rate, C.ENCODING_PCM_FLOAT, uid = "A")
        // Music-like: a steep top and a strong bass line, so a splice is a big step whose spectrum splatters over the cut.
        val noise = bandLimitedNoise(rate, -12.0, 16_000.0, 0.5)
        val x = DoubleArray(noise.size) { noise[it] + 0.5 * sin(2 * PI * 60.0 * it / rate) }
        val peak = x.maxOf { abs(it) }
        for (i in x.indices) x[i] = x[i] / peak * 0.8
        engaged(rig, x)
        // A seek lands anywhere in the watch's cycle: 48 seeks of 0.3 to 1 s each cover it many times over. A frame half
        // filled before a seek used to be analysed spliced to the audio after it (measured on this signal: the effect lost
        // within 8 seeks in 22 runs out of 40, now in none).
        val rnd = Random(5)
        repeat(48) {
            rig.p.onSeek()
            rig.p.flush(period("A"))
            val from = rnd.nextInt(x.size / 2)
            rig.feed(x.copyOfRange(from, from + rate * 3 / 10 + rnd.nextInt(rate * 7 / 10)), block = 1000 + rnd.nextInt(1000))
            assertEquals("seek $it", HighFrequencyRestorationAudioProcessor.State.ENGAGED, rig.p.state)
        }
        assertEquals(16_000.0, rig.p.measuredCutoffHz.toDouble(), CodecCutoffDetector.BAND_HZ)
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

    /** Folded share of the added band above [fc], in dB, for an engaged processor fed a multitone (exact bins). */
    private fun foldedShareDb(rate: Int, fc: Double): Double {
        val n = 1 shl 15
        val rnd = Random(3)
        val ks = (0 until 60).map { (n * 2_000.0 * ((rate / 2.0 - 200) / 2_000.0).pow(it / 59.0) / rate).roundToInt() }
            .distinct().filter { it.toDouble() * rate / n < fc - 50 }
        val phase = ks.associateWith { rnd.nextDouble() * 2 * PI }
        val reps = 6
        val x = DoubleArray(n * reps) { t -> ks.sumOf { k -> (k.toDouble() * rate / n / 1_000).pow(-0.5) * cos(2 * PI * k * t / n + phase.getValue(k)) } }
        val peak = x.maxOf { abs(it) }
        for (i in x.indices) x[i] = x[i] / peak * 0.5
        val rig = Rig(rate, C.ENCODING_PCM_FLOAT)
        engaged(rig, bandLimitedNoise(rate, -6.0, fc, 0.5))
        val y = rig.feed(x)
        assertEquals(HighFrequencyRestorationAudioProcessor.State.ENGAGED, rig.p.state)
        val last = n * (reps - 1)
        val re = DoubleArray(n) { y[last + it] - x[last + it].toFloat() }
        val im = DoubleArray(n)
        val (c, s) = tables(n)
        CodecCutoffDetector.fft(re, im, c, s)
        val legit = HashSet<Int>()
        val folded = HashSet<Int>()
        for (a in ks) for (b in ks) {
            if (a + b <= n / 2) legit.add(a + b) else folded.add(n - a - b)
            legit.add(abs(a - b))
        }
        var total = 0.0
        var fold = 0.0
        for (k in kotlin.math.ceil(fc * n / rate).toInt() until n / 2) {
            val p = re[k] * re[k] + im[k] * im[k]
            total += p
            if (k in folded && k !in legit) fold += p
        }
        return 10 * log10(fold / total + 1e-30)
    }

    private companion object {
        fun bytes(encoding: Int) = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2

        fun period(uid: Any): AudioProcessor.StreamMetadata = AudioProcessor.StreamMetadata.Builder().setPeriodUid(uid).build()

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
