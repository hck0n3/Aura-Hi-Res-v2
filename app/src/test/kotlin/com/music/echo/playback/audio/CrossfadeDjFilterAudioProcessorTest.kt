package iad1tya.echo.music.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.audio.ToFloatPcmAudioProcessor
import com.google.common.collect.ImmutableList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Row 1180 («Transición DJ»): the crossfade filter really filters BOTH sample domains Aura plays in — 16-bit PCM
 * (media3's int16 chain) and 32-bit float (the sink's float route for hi-res and «Procesado en 32 bits»). A
 * 16-bit-only filter would be a silent placebo on every non-low-end phone. Outside a fade it hands the input on
 * untouched and uncopied; switched off by its gate it is not in the pipeline at all. Switching on or off never
 * jumps between dry and filtered (review: 100 ms ramps), and a filter set before a stream starts covers it from the
 * first sample.
 */
@Suppress("DEPRECATION")
class CrossfadeDjFilterAudioProcessorTest {

    private val rate = 48_000

    private fun processor(encoding: Int, armed: Boolean = true): CrossfadeDjFilterAudioProcessor =
        CrossfadeDjFilterAudioProcessor { armed }.also {
            it.configure(AudioProcessor.AudioFormat(rate, 2, encoding))
            it.flush()
        }

    private fun block(encoding: Int, samples: DoubleArray): ByteBuffer {
        val bytes = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val buf = ByteBuffer.allocateDirect(samples.size * 2 * bytes).order(ByteOrder.nativeOrder())
        for (s in samples) repeat(2) {
            if (encoding == C.ENCODING_PCM_FLOAT) buf.putFloat(s.toFloat()) else buf.putShort((s * 32768).roundToInt().toShort())
        }
        buf.flip()
        return buf
    }

    /** Level (dB) of a steady sine at [hz] after the filter, relative to the same sine unfiltered. */
    private fun gainDb(
        encoding: Int,
        type: CrossfadeDjFilterAudioProcessor.FilterType,
        cutoff: Float,
        hz: Double,
        amp: Double = 0.5,
    ): Double {
        val dj = processor(encoding)
        dj.sweep(type, cutoff)
        val frames = rate // one second, in 1024-frame blocks; the second half is measured
        var sumIn = 0.0
        var sumOut = 0.0
        var n = 0
        var t = 0
        while (t < frames) {
            val len = minOf(1024, frames - t)
            val x = DoubleArray(len) { amp * sin(2 * PI * hz * (t + it) / rate) }
            val input = block(encoding, x)
            dj.queueInput(input)
            assertFalse("the filter consumes the whole block", input.hasRemaining())
            val out = dj.output.order(ByteOrder.nativeOrder())
            assertEquals("one frame out per frame in", input.limit(), out.remaining())
            for (i in 0 until len) {
                val l = if (encoding == C.ENCODING_PCM_FLOAT) out.float.toDouble() else out.short / 32768.0
                val r = if (encoding == C.ENCODING_PCM_FLOAT) out.float.toDouble() else out.short / 32768.0
                assertEquals("both channels filtered alike", l, r, 1e-9)
                if (t + i >= frames / 2) {
                    sumIn += x[i] * x[i]
                    sumOut += l * l
                    n++
                }
            }
            t += len
        }
        return 20 * log10(sqrt(sumOut / n) / sqrt(sumIn / n))
    }

    @Test
    fun `low-pass resonates at its cutoff, flat below and deep above, in float and in 16-bit`() {
        for (enc in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)) {
            val lp = CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS
            // Row 1355: two stages at Q 1.6 below 2 kHz, 20·log10(1.6²) = +8.16 dB at the cutoff (Butterworth: -6.02).
            // At 0.25 the resonant peak (0.64) stays under the limiter's -1 dBTP floor, so the filter alone is measured.
            assertEquals("enc $enc at cutoff", 8.16, gainDb(enc, lp, 1_000f, 1_000.0, amp = 0.25), 0.3)
            assertEquals("enc $enc passband", 0.0, gainDb(enc, lp, 1_000f, 100.0), 0.3)
            assertTrue("enc $enc stopband", gainDb(enc, lp, 1_000f, 8_000.0) < -60.0)
        }
    }

    @Test
    fun `high-pass is -6 dB at its cutoff, flat above and deep below, in float and in 16-bit`() {
        for (enc in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)) {
            val hp = CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS
            assertEquals("enc $enc at cutoff", -6.02, gainDb(enc, hp, 1_000f, 1_000.0), 0.3)
            assertEquals("enc $enc passband", 0.0, gainDb(enc, hp, 1_000f, 10_000.0), 0.3)
            assertTrue("enc $enc stopband", gainDb(enc, hp, 1_000f, 125.0) < -60.0)
        }
    }

    @Test
    fun `outside a fade the input itself is the output, not a copy`() {
        for (enc in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)) {
            val dj = processor(enc)
            val input = block(enc, DoubleArray(256) { 0.25 })
            val before = input.position()
            dj.queueInput(input)
            assertSame(input, dj.output)
            assertEquals("not touched by the processor", before, input.position())
            assertFalse("handed on once", dj.output.hasRemaining())
            // A fade that ended goes back to the bypass.
            dj.sweep(CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS, 5_000f)
            dj.stop()
            val next = block(enc, DoubleArray(256) { 0.25 })
            dj.queueInput(next)
            assertSame(next, dj.output)
        }
    }

    @Test
    fun `out of its gate, or on a format it does not handle, it is not in the pipeline`() {
        assertFalse(processor(C.ENCODING_PCM_FLOAT, armed = false).isActive)
        assertFalse(processor(C.ENCODING_PCM_16BIT, armed = false).isActive)
        assertFalse(processor(C.ENCODING_PCM_24BIT).isActive)
        assertTrue(processor(C.ENCODING_PCM_FLOAT).isActive)
        assertTrue(processor(C.ENCODING_PCM_16BIT).isActive)
    }

    @Test
    fun `switching the low-pass on mid-song continues the signal without a step`() {
        val dj = processor(C.ENCODING_PCM_FLOAT)
        dj.queueInput(block(C.ENCODING_PCM_FLOAT, DoubleArray(64) { 0.5 }))
        val bypassed = dj.output
        bypassed.position(bypassed.limit())
        dj.sweep(CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS, CrossfadeDjSweep.lowPassCutoffHz(0f))
        dj.queueInput(block(C.ENCODING_PCM_FLOAT, DoubleArray(64) { 0.5 }))
        val out = dj.output.order(ByteOrder.nativeOrder())
        assertEquals(0.5f, out.getFloat(0), 1e-5f)
    }

    /** Left-channel samples of [out]; marks it consumed, as a sink would. */
    private fun left(encoding: Int, out: ByteBuffer): DoubleArray {
        val o = out.duplicate().order(ByteOrder.nativeOrder())
        val bytes = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val start = o.position()
        return DoubleArray(o.remaining() / (2 * bytes)) { f ->
            val at = start + f * 2 * bytes
            if (encoding == C.ENCODING_PCM_FLOAT) o.getFloat(at).toDouble() else o.getShort(at) / 32768.0
        }.also { out.position(out.limit()) }
    }

    private fun maxJump(y: List<Double>): Double = (1 until y.size).maxOf { kotlin.math.abs(y[it] - y[it - 1]) }

    @Test
    fun `the end of a fade ramps back to dry without a click, then returns to the bypass`() {
        // Review of row 1180: the old stop() switched filtered -> dry in one sample. On a bass-heavy song under the
        // last high-pass (25 Hz, the DC-like part removed) that was a 0.43 step; dry, the signal moves 0.0026.
        for (enc in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)) {
            val dj = processor(enc)
            dj.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, 25f)
            val x = DoubleArray(rate * 3 / 2) { 0.4 + 0.4 * sin(2 * PI * 50 * it / rate) }
            val y = ArrayList<Double>()
            var switchedAt = -1
            var lastAliased = false
            var t = 0
            while (t < x.size) {
                if (t >= rate && switchedAt < 0) {
                    dj.stop()
                    switchedAt = t
                }
                val input = block(enc, x.copyOfRange(t, minOf(x.size, t + 1024)))
                dj.queueInput(input)
                val out = dj.output
                lastAliased = out === input
                y += left(enc, out).toList()
                t += 1024
            }
            val before = y.subList(switchedAt - 4_800, switchedAt).average()
            assertEquals("enc $enc: the high-pass really was on (DC removed)", 0.0, before, 0.01)
            val around = y.subList(switchedAt - 1024, switchedAt + rate / 5)
            assertTrue("enc $enc: no step at the switch (${maxJump(around)})", maxJump(around) < 0.01)
            assertTrue("enc $enc: dry again, zero-copy", lastAliased)
        }
    }

    @Test
    fun `a stream that starts with the filter set is filtered from its first sample, across flushes, until released`() {
        // Review of row 1180: the incoming filter is set before the secondary player prepares, so the audio media3
        // queues ahead of the swap is already high-passed (a dry start would be a full-band blast, then a dip).
        // Review 3: a flush mid-sweep that is not a song change (a speed change drains the sink, an output switch)
        // stays filtered instead of dropping to dry; a skip releases the filter first (CrossfadeEngine), so it is dry.
        for (enc in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)) {
            val dj = CrossfadeDjFilterAudioProcessor { true }
            dj.configure(AudioProcessor.AudioFormat(rate, 2, enc))
            dj.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.highPassCutoffHz(0f))
            dj.flush()
            // Row 1206: the high-pass now starts at ~180 Hz, so the tone sits in its stop band at 25 Hz (it was 100 Hz
            // under the old ~1.6 kHz start; 100 Hz would now leak 0.0145). Python port: max 0.0031 in float and 16-bit.
            val samples = DoubleArray(1024) { 0.4 + 0.1 * sin(2 * PI * 25 * it / rate) }
            val input = block(enc, samples)
            dj.queueInput(input)
            val out = dj.output
            assertFalse("enc $enc: filtered, not the bypass", out === input)
            val y = left(enc, out)
            assertEquals("enc $enc: first sample", 0.0, y[0], 1e-3)
            assertTrue("enc $enc: no dry leak (${y.maxOf { kotlin.math.abs(it) }})", y.all { kotlin.math.abs(it) < 0.01 })

            dj.flush() // a speed change mid-sweep, the high-pass still set
            dj.queueInput(block(enc, samples))
            val again = left(enc, dj.output)
            assertTrue("enc $enc: still filtered after the flush", again.all { kotlin.math.abs(it) < 0.01 })

            dj.stop() // a skip: the engine releases the incoming filter before the skip's flush
            dj.flush()
            val after = block(enc, samples)
            dj.queueInput(after)
            assertSame("enc $enc: released, zero-copy", after, dj.output)
        }
    }

    /** Left channel after [type] at [cutoffAt] (fade progress 0..1, per 1024-frame block), set before the stream starts. */
    private fun filteredLeft(
        encoding: Int,
        x: DoubleArray,
        type: CrossfadeDjFilterAudioProcessor.FilterType,
        blockFrames: Int = 1024,
        firstBlockFrames: Int = blockFrames,
        cutoffAt: (Float) -> Float,
    ): DoubleArray {
        val dj = CrossfadeDjFilterAudioProcessor { true }
        dj.configure(AudioProcessor.AudioFormat(rate, 2, encoding))
        dj.sweep(type, cutoffAt(0f))
        dj.flush()
        val y = ArrayList<Double>()
        var t = 0
        while (t < x.size) {
            val n = if (t == 0) firstBlockFrames else blockFrames
            dj.sweep(type, cutoffAt(t.toFloat() / x.size))
            dj.queueInput(block(encoding, x.copyOfRange(t, minOf(x.size, t + n))))
            y += left(encoding, dj.output).toList()
            t += n
        }
        return y.toDoubleArray()
    }

    /** A bass-heavy master (band-limited 55 Hz square + 110 Hz) with 0.85 peaks, on 16-bit steps. */
    private fun bassHeavy(): DoubleArray {
        val raw = DoubleArray(rate) { i ->
            var v = 0.3 * sin(2 * PI * 110 * i / rate)
            var h = 1
            while (h <= 145) {
                v += sin(2 * PI * 55 * h * i / rate) / h
                h += 2
            }
            v
        }
        val peakIn = raw.maxOf { kotlin.math.abs(it) }
        return DoubleArray(raw.size) { (0.85 * raw[it] / peakIn * 32768).roundToInt() / 32768.0 }
    }

    /** Residual after the best scalar fit of [out] onto [reference], relative to it (second half only). */
    private fun residual(out: DoubleArray, reference: DoubleArray): Double {
        val from = out.size / 2
        var uv = 0.0
        var vv = 0.0
        for (i in from until out.size) {
            uv += out[i] * reference[i]
            vv += reference[i] * reference[i]
        }
        val g = uv / vv
        var ee = 0.0
        for (i in from until out.size) ee += (out[i] - g * reference[i]).let { it * it }
        return sqrt(ee / (g * g * vv))
    }

    @Test
    fun `the high-pass overshoot is limited to the ceiling in float and 16-bit alike, never at full scale`() {
        // Review of row 1180: under the incoming high-pass sweep this master overshoots to 1.85; the old int16 clamp
        // hit 1,160 samples, and float passed it on to a limiter that does not always run. Python port of this exact
        // test: float peak 0.8912509, 16-bit 29205/32768, 0 clamp hits, float and 16-bit within 0.5 LSB.
        val x = bassHeavy()
        val hp = CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS
        val f = filteredLeft(C.ENCODING_PCM_FLOAT, x, hp) { CrossfadeDjSweep.highPassCutoffHz(it) }
        val s = filteredLeft(C.ENCODING_PCM_16BIT, x, hp) { CrossfadeDjSweep.highPassCutoffHz(it) }
        val ceiling = CrossfadeDjFilterAudioProcessor.CEILING
        val peakF = f.maxOf { kotlin.math.abs(it) }
        val peakS = s.maxOf { kotlin.math.abs(it) }
        assertTrue("float: up to the ceiling ($peakF)", peakF <= ceiling + 1e-7 && peakF > ceiling - 1e-3)
        assertTrue("16-bit: up to the ceiling ($peakS)", peakS <= ceiling + 1.0 / 32768)
        assertTrue("16-bit: never at full scale", s.none { kotlin.math.abs(it) >= 32767.0 / 32768 })
        // One limiter for both: the 16-bit output is the float one rounded.
        for (i in f.indices) assertEquals("sample $i", f[i], s[i], 1.0 / 32768)
    }

    @Test
    fun `the limiter turns the overshoot down instead of clipping it, keeping the waveform`() {
        // Review 3 of row 1180: the previous memoryless tanh knee was soft clipping. With a fixed 50 Hz high-pass the
        // master overshoots to 1.44; the same input at half scale stays under the ceiling, so 2x its output is the
        // unlimited waveform. Python port: residual 0.14 % with the lookahead peak limiter (0.45 % without the
        // lookahead), 6.6 % with the tanh knee.
        val x = bassHeavy()
        val hp = CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS
        val full = filteredLeft(C.ENCODING_PCM_FLOAT, x, hp) { 50f }
        val half = filteredLeft(C.ENCODING_PCM_FLOAT, DoubleArray(x.size) { x[it] * 0.5 }, hp) { 50f }
        assertTrue("the reference is under the ceiling", half.maxOf { kotlin.math.abs(it) } < CrossfadeDjFilterAudioProcessor.CEILING)
        assertTrue("limited, not clipped: residual ${residual(full, half)}", residual(full, half) < 0.01)
    }

    @Test
    fun `a signal already under the ceiling goes through a wet filter unchanged by the limiter`() {
        // Review 2 of row 1180: the first knee started at -2.1 dBFS and squashed in-range masters (a 0.88 peak to
        // 0.86) through every fade. Below the -1 dBTP ceiling the limiter's gain is exactly 1.
        val x = DoubleArray(rate / 2) { (0.88 * sin(2 * PI * 1_000 * it / rate) * 32768).roundToInt() / 32768.0 }
        val lp = CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS
        val f = filteredLeft(C.ENCODING_PCM_FLOAT, x, lp) { 20_000f }
        val s = filteredLeft(C.ENCODING_PCM_16BIT, x, lp) { 20_000f }
        val half = filteredLeft(C.ENCODING_PCM_FLOAT, DoubleArray(x.size) { x[it] * 0.5 }, lp) { 20_000f }
        for (i in f.indices) {
            assertEquals("float sample $i, against the linear reference", 2 * half[i], f[i], 1e-6)
            assertEquals("16-bit sample $i", f[i], s[i], 1.0 / 32768)
        }
        assertTrue("peak kept (the old knee gave 0.86)", s.maxOf { kotlin.math.abs(it) } > 0.875)
    }

    @Test
    fun `a master peaking above the ceiling comes out of a transparent filter untouched`() {
        // Review 4 of row 1180: the threshold was the -1 dBTP ceiling alone, below the peaks of most commercial masters
        // (-0.1 to -0.5 dBFS), so a 0.98 master lost ~0.8 dB from the first instants of every fade, with pumping. Now
        // the limiter only takes back what the filter adds over the dry peak. Python port: identical sample by sample.
        val x = DoubleArray(rate / 2) { (0.98 * sin(2 * PI * 1_000 * it / rate) * 32768).roundToInt() / 32768.0 }
        val lp = CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS
        for (cutoff in listOf(20_000f, 16_000f)) {
            val f = filteredLeft(C.ENCODING_PCM_FLOAT, x, lp) { cutoff }
            val s = filteredLeft(C.ENCODING_PCM_16BIT, x, lp) { cutoff }
            val half = filteredLeft(C.ENCODING_PCM_FLOAT, DoubleArray(x.size) { x[it] * 0.5 }, lp) { cutoff }
            for (i in f.indices) {
                assertEquals("$cutoff Hz, float sample $i, against the linear reference", 2 * half[i], f[i], 1e-6)
                assertEquals("$cutoff Hz, 16-bit sample $i", f[i], s[i], 1.0 / 32768)
            }
            assertTrue("$cutoff Hz: the master's level is kept", s.maxOf { kotlin.math.abs(it) } > 0.97)
        }
    }

    /** Longest run of consecutive samples within [tolerance] of the signal's own peak. */
    private fun longestRunAtPeak(y: DoubleArray, tolerance: Double): Int {
        val peak = y.maxOf { kotlin.math.abs(it) }
        var best = 0
        var run = 0
        for (v in y) {
            run = if (kotlin.math.abs(v) >= peak - tolerance) run + 1 else 0
            best = maxOf(best, run)
        }
        return best
    }

    @Test
    fun `the limiter turns down ahead of a peak inside the block instead of flattening its rising edge`() {
        // Review 4 of row 1180: with an instant attack and no lookahead, every rising sample above the ceiling was
        // scaled to exactly the ceiling: 80 Hz bursts under a 25 Hz high-pass sat flat on it for 30 samples, in float and
        // in 16-bit (Python port). Looking ahead inside each block, the gain is already down when the peak arrives: 1 sample at the top,
        // over the whole signal (onsets included; the same with 256- and 4096-frame blocks in the port).
        val x = DoubleArray(rate) { if ((it / (rate / 10)) % 2 == 0) 0.85 * sin(2 * PI * 80 * it / rate) else 0.0 }
        val hp = CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS
        val f = filteredLeft(C.ENCODING_PCM_FLOAT, x, hp) { 25f }
        val s = filteredLeft(C.ENCODING_PCM_16BIT, x, hp) { 25f }
        val ceiling = CrossfadeDjFilterAudioProcessor.CEILING
        assertTrue("the limiter works here", f.maxOf { kotlin.math.abs(it) } > ceiling - 1e-3)
        assertTrue(f.maxOf { kotlin.math.abs(it) } <= ceiling + 1e-7)
        assertTrue("float: flat at the top for ${longestRunAtPeak(f, 1e-5)} samples", longestRunAtPeak(f, 1e-5) <= 2)
        assertTrue("16-bit: flat at the top for ${longestRunAtPeak(s, 0.0)} samples", longestRunAtPeak(s, 0.0) <= 2)
    }

    @Test
    fun `the gain never drops in one sample at a block boundary, whatever the decoder's block size`() {
        // Review 5 of row 1180: a peak in the first few ms of a block, unseen by the previous one, dropped the carried
        // gain in one sample (0.67 -> 0.48 on this master with 865-frame blocks: the output stepped 0.08 against the
        // waveform, a tick at decoder block edges). The gain now falls at most 1/96 per frame (the 2 ms ramp) across
        // boundaries too; frames it cannot reach in time are capped at the threshold. Python port of this test: largest
        // gain step 0.0104, output never steeper than the unlimited waveform by more than 0.006, peak at the ceiling.
        val hp = CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS
        val ceiling = CrossfadeDjFilterAudioProcessor.CEILING
        val attackStep = 1.0 / (CrossfadeDjFilterAudioProcessor.ATTACK_SECONDS * rate)
        val bursts = DoubleArray(rate) { if ((it / (rate / 10)) % 2 == 0) 0.85 * sin(2 * PI * 80 * it / rate) else 0.0 }
        for ((name, x) in listOf("bass-heavy" to bassHeavy(), "80 Hz bursts" to bursts)) {
            for ((blockFrames, first) in listOf(865 to 865, 960 to 960, 1024 to 1024, 1152 to 1152, 4096 to 4096, 1024 to 865)) {
                val y = filteredLeft(C.ENCODING_PCM_FLOAT, x, hp, blockFrames, first) { 25f }
                // A quarter-scale run stays under the ceiling: 4x its output is the unlimited waveform.
                val q = filteredLeft(C.ENCODING_PCM_FLOAT, DoubleArray(x.size) { x[it] * 0.25 }, hp, blockFrames, first) { 25f }
                val w = DoubleArray(q.size) { 4 * q[it] }
                assertTrue("$name/$blockFrames: reference unlimited", q.maxOf { kotlin.math.abs(it) } < ceiling)
                assertTrue("$name/$blockFrames: never past the ceiling", y.maxOf { kotlin.math.abs(it) } <= ceiling + 1e-7)
                var gainStep = 0.0
                var excess = 0.0
                for (n in 1 until y.size) {
                    excess = maxOf(excess, kotlin.math.abs(y[n] - y[n - 1]) - kotlin.math.abs(w[n] - w[n - 1]))
                    val measurable = kotlin.math.abs(w[n]) > 0.1 && kotlin.math.abs(w[n - 1]) > 0.1 &&
                        kotlin.math.abs(y[n]) < ceiling - 1e-6 && kotlin.math.abs(y[n - 1]) < ceiling - 1e-6
                    if (measurable) gainStep = maxOf(gainStep, kotlin.math.abs(y[n] / w[n] - y[n - 1] / w[n - 1]))
                }
                assertTrue("$name/$blockFrames: gain step $gainStep", gainStep <= attackStep + 1e-3)
                assertTrue("$name/$blockFrames: output steeper than the waveform by $excess", excess <= 0.01)
                // Review 6: the cap is a hard clip, so bound how long it flattens the wave. Python ports (this one and
                // the reviewer's) agree: longest run at the peak 5 samples on the bass-heavy signal with 865-frame
                // blocks (also when only the first block is 865), 1 everywhere else.
                val flat = longestRunAtPeak(y, 1e-5)
                assertTrue("$name/$blockFrames: capped flat for $flat samples", flat <= 8)
            }
        }
    }

    @Test
    fun `non-finite float input reads as silence and cannot latch the filter`() {
        val dj = processor(C.ENCODING_PCM_FLOAT)
        dj.sweep(CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS, 1_000f)
        val bad = DoubleArray(256) { if (it == 10) Double.NaN else if (it == 20) Double.POSITIVE_INFINITY else 0.25 }
        dj.queueInput(block(C.ENCODING_PCM_FLOAT, bad))
        assertTrue(left(C.ENCODING_PCM_FLOAT, dj.output).all { it.isFinite() })
        dj.queueInput(block(C.ENCODING_PCM_FLOAT, DoubleArray(4_800) { 0.25 }))
        val y = left(C.ENCODING_PCM_FLOAT, dj.output)
        assertTrue(y.all { it.isFinite() })
        assertEquals("the low-pass settles back on the signal", 0.25, y.last(), 1e-3)
    }

    @Test
    fun `row 2406 - a 16-bit song made float by Aura is not taken for Hi-Res`() {
        for (from16 in listOf(true, false)) {
            val dj = CrossfadeDjFilterAudioProcessor { true }
            dj.from16Bit = from16
            dj.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_FLOAT))
            dj.flush(AudioProcessor.StreamMetadata.DEFAULT)
            dj.probe.arm(DjAudioProbe.Mode.INTRO)
            dj.queueInput(block(C.ENCODING_PCM_FLOAT, DoubleArray(4_800) { 0.25 }))
            assertEquals(!from16, dj.probe.result!!.floatInput)
        }
    }

    @Test
    fun `inside a media3 pipeline after the float converter, bypass and filter both work`() {
        val dj = CrossfadeDjFilterAudioProcessor { true }
        val pipeline = AudioProcessingPipeline(ImmutableList.of<AudioProcessor>(ToFloatPcmAudioProcessor(), dj))
        val out = pipeline.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
        assertEquals(C.ENCODING_PCM_FLOAT, out.encoding)
        pipeline.flush()
        // Bypass: the converter's output arrives unchanged; a sink that takes it in two halves gets all of it.
        val input = block(C.ENCODING_PCM_16BIT, DoubleArray(128) { 0.25 })
        pipeline.queueInput(input)
        val first = pipeline.output.order(ByteOrder.nativeOrder())
        assertEquals(128 * 2 * 4, first.remaining())
        val half = first.remaining() / 2
        first.position(first.position() + half)
        assertSame("the partly-consumed buffer is offered again", first, pipeline.output)
        assertEquals(0.25f, first.getFloat(first.position()), 1e-6f)
        first.position(first.limit())
        assertFalse(pipeline.output.hasRemaining())
        // A fade: a 100 Hz low-pass on an 8 kHz sine, carried in float.
        dj.sweep(CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS, 100f)
        var peak = 0.0
        repeat(20) { b ->
            pipeline.queueInput(block(C.ENCODING_PCM_16BIT, DoubleArray(1024) { 0.5 * sin(2 * PI * 8_000 * (b * 1024 + it) / rate) }))
            val o = pipeline.output.order(ByteOrder.nativeOrder())
            while (o.hasRemaining()) {
                val v = kotlin.math.abs(o.float.toDouble())
                if (b >= 10) peak = maxOf(peak, v)
            }
        }
        assertTrue("8 kHz under a 100 Hz low-pass is gone: $peak", peak < 1e-4)
    }

    @Test
    fun `the sweep closes the outgoing low-pass and opens the incoming high-pass, monotonically`() {
        var lastLp = Float.MAX_VALUE
        var lastHp = Float.MAX_VALUE
        for (k in 0..100) {
            val p = k / 100f
            val lp = CrossfadeDjSweep.lowPassCutoffHz(p)
            val hp = CrossfadeDjSweep.highPassCutoffHz(p)
            assertTrue(lp <= lastLp && hp <= lastHp)
            assertTrue(lp in 200f..20_000f && hp in 20f..200f)
            lastLp = lp
            lastHp = hp
        }
        assertTrue("mid-fade the outgoing is already muffled", CrossfadeDjSweep.lowPassCutoffHz(0.5f) < 2_500f)
        assertEquals(632.5f, CrossfadeDjSweep.lowPassCutoffHz(0.5f), 1f) // row 1355: ease-out, 20 kHz·0.01^0.75
        assertEquals(CrossfadeDjSweep.BUTTERWORTH_Q, CrossfadeDjSweep.lowPassQ(16_000f), 1e-9) // near-open cutoffs stay transparent
        assertEquals(1.6, CrossfadeDjSweep.lowPassQ(500f), 1e-6)
        assertEquals(63.25f, CrossfadeDjSweep.highPassCutoffHz(0.5f), 0.1f) // row 1206: 200 Hz -> 20 Hz, sqrt(200 * 20)
    }

    @Test
    fun `the incoming song comes in without its bass, not as treble only`() {
        // Row 1206, owner: «la canción que viene entrando entra muy brillante y hace distorsionar los agudos». The
        // high-pass started at SimpMusic's 2 kHz (~1.6 kHz at the start of the fade), so for the first part of the
        // fade the incoming song was its treble alone: its treble against its body (250 Hz-2 kHz) went up 14.4 dB on
        // these tones. Now it starts where the outgoing low-pass ends (200 Hz): only the bass is missing. Python port
        // of this test: tilt +1.02 / +0.77 / +0.34 dB at 0 / 10 / 25 % of the fade (old start: +14.4 / +12.8 /
        // +9.2 dB); the treble itself is never louder than the dry song (-0.00 dB, old start -0.12 dB).
        val tones = intArrayOf(62, 124, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000) // whole cycles in half a second
        val x = DoubleArray(rate) { i -> tones.sumOf { f -> 0.05 * sqrt(1_000.0 / f) * sin(2 * PI * f * i / rate) } }
        fun power(y: DoubleArray, hz: Int): Double {
            var s = 0.0
            var c = 0.0
            for (i in y.size / 2 until y.size) {
                val a = 2 * PI * hz * i / rate
                s += y[i] * sin(a)
                c += y[i] * kotlin.math.cos(a)
            }
            return s * s + c * c
        }
        fun treble(y: DoubleArray) = power(y, 4_000) + power(y, 8_000) + power(y, 16_000)
        fun body(y: DoubleArray) = power(y, 250) + power(y, 500) + power(y, 1_000) + power(y, 2_000)
        for (p in listOf(0f, 0.1f, 0.25f)) {
            val cutoff = CrossfadeDjSweep.highPassCutoffHz(p)
            val y = filteredLeft(C.ENCODING_PCM_FLOAT, x, CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS) { cutoff }
            val tilt = 10 * log10((treble(y) / body(y)) / (treble(x) / body(x)))
            val trebleDb = 10 * log10(treble(y) / treble(x))
            assertTrue("p=$p ($cutoff Hz): treble against body $tilt dB", tilt <= 1.5)
            assertTrue("p=$p: the treble is never turned up ($trebleDb dB)", trebleDb <= 0.1)
        }
    }
}
