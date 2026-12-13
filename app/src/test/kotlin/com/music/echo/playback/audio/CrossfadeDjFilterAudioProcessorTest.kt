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
 * untouched and uncopied; switched off by its gate it is not in the pipeline at all.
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
    private fun gainDb(encoding: Int, type: CrossfadeDjFilterAudioProcessor.FilterType, cutoff: Float, hz: Double): Double {
        val dj = processor(encoding)
        dj.sweep(type, cutoff)
        val amp = 0.5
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
    fun `low-pass is -6 dB at its cutoff, flat below and deep above, in float and in 16-bit`() {
        for (enc in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)) {
            val lp = CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS
            assertEquals("enc $enc at cutoff", -6.02, gainDb(enc, lp, 1_000f, 1_000.0), 0.3)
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
            assertTrue(lp in 200f..20_000f && hp in 20f..2_000f)
            lastLp = lp
            lastHp = hp
        }
        assertTrue("mid-fade the outgoing is already muffled", CrossfadeDjSweep.lowPassCutoffHz(0.5f) < 2_500f)
        assertEquals(2_000f, CrossfadeDjSweep.lowPassCutoffHz(0.5f), 1f)
        assertEquals(200f, CrossfadeDjSweep.highPassCutoffHz(0.5f), 0.1f)
    }
}
