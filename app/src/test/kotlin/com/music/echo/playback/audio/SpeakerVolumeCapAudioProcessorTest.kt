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
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Row 1229 — the phone-speaker cap's processor: at gain 1 it hands the input on as the output itself (bit-identical,
 * nothing copied); below 1 it scales both sample domains Aura plays in (16-bit and float) by exactly that gain; a gain
 * change ramps without a jump; a stream that starts after a reset begins at the target.
 */
@Suppress("DEPRECATION")
class SpeakerVolumeCapAudioProcessorTest {

    private val rate = 48_000

    private fun processor(encoding: Int, gain: () -> Float): SpeakerVolumeCapAudioProcessor =
        SpeakerVolumeCapAudioProcessor(gain).also {
            it.configure(AudioProcessor.AudioFormat(rate, 2, encoding))
            it.flush()
        }

    private fun block(encoding: Int, samples: DoubleArray): ByteBuffer {
        val bytes = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val buf = ByteBuffer.allocateDirect(samples.size * 2 * bytes).order(ByteOrder.nativeOrder())
        for (s in samples) repeat(2) {
            if (encoding == C.ENCODING_PCM_FLOAT) buf.putFloat(s.toFloat()) else buf.putShort((s * 32768).roundToInt().coerceIn(-32768, 32767).toShort())
        }
        buf.flip()
        return buf
    }

    /** Left channel of [out], as -1..1; asserts the right channel matches (all channels share one gain). */
    private fun left(encoding: Int, out: ByteBuffer): DoubleArray {
        val o = out.order(ByteOrder.nativeOrder())
        val frames = o.remaining() / (2 * if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2)
        return DoubleArray(frames) {
            val l = if (encoding == C.ENCODING_PCM_FLOAT) o.float.toDouble() else o.short / 32768.0
            val r = if (encoding == C.ENCODING_PCM_FLOAT) o.float.toDouble() else o.short / 32768.0
            assertEquals("both channels alike", l, r, 0.0)
            l
        }
    }

    @Test
    fun `at gain 1 the input buffer itself is the output, untouched`() {
        for (encoding in listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT)) {
            val p = processor(encoding) { 1f }
            assertTrue(p.isActive)
            val input = block(encoding, DoubleArray(512) { 0.9 * kotlin.math.sin(it / 7.0) })
            val copy = ByteBuffer.allocate(input.remaining())
            copy.put(input.duplicate())
            copy.flip()
            p.queueInput(input)
            val out = p.output
            assertSame("zero-copy pass-through", input, out)
            assertEquals("bit-identical", copy, out.duplicate())
        }
    }

    @Test
    fun `other encodings leave it inactive`() {
        val p = SpeakerVolumeCapAudioProcessor { 0.5f }
        assertEquals(
            AudioProcessor.AudioFormat.NOT_SET,
            runCatching { p.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_24BIT)) }.getOrDefault(AudioProcessor.AudioFormat.NOT_SET),
        )
        assertFalse(p.isActive)
    }

    @Test
    fun `below 1 both domains are scaled by exactly the gain, from the first sample of a new stream`() {
        val gain = 0.5011872f // 6 dB
        for (encoding in listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT)) {
            val p = processor(encoding) { gain }
            val x = DoubleArray(1024) { 0.8 * kotlin.math.sin(it / 5.0) }
            val input = block(encoding, x)
            val expectedIn = left(encoding, input.duplicate())
            p.queueInput(input)
            assertFalse("the whole block is consumed", input.hasRemaining())
            val y = left(encoding, p.output)
            assertEquals(x.size, y.size)
            val tol = if (encoding == C.ENCODING_PCM_FLOAT) 1e-6 else 1.0 / 32768
            for (i in y.indices) assertEquals("sample $i", expectedIn[i] * gain, y[i], tol)
        }
    }

    @Test
    fun `16-bit full scale never wraps`() {
        val p = processor(C.ENCODING_PCM_16BIT) { 0.999f }
        val buf = ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder())
        buf.putShort(Short.MIN_VALUE).putShort(Short.MIN_VALUE).putShort(Short.MAX_VALUE).putShort(Short.MAX_VALUE).flip()
        p.queueInput(buf)
        val o = p.output.order(ByteOrder.nativeOrder())
        assertTrue(o.short < 0)
        o.short
        assertTrue(o.short > 0)
    }

    @Test
    fun `a change of gain ramps per frame without a jump, then holds`() {
        for (encoding in listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT)) {
            var target = 1f
            val p = processor(encoding) { target }
            val dc = 0.5
            p.queueInput(block(encoding, DoubleArray(256) { dc }))
            val idle = p.output
            idle.position(idle.limit())
            target = 0.25f
            val maxStep = dc / (SpeakerVolumeCapAudioProcessor.RAMP_SECONDS * rate)
            val tol = if (encoding == C.ENCODING_PCM_FLOAT) 1e-6 else 1.5 / 32768
            var previous = dc
            val seen = ArrayList<Double>()
            repeat(10) {
                p.queueInput(block(encoding, DoubleArray(480) { dc }))
                for (v in left(encoding, p.output)) {
                    assertTrue("no jump: $previous → $v", abs(v - previous) <= maxStep + tol)
                    assertTrue("never louder than the input", v <= dc + tol)
                    previous = v
                    seen += v
                }
            }
            assertEquals("settles on the target", dc * 0.25, seen.last(), tol)
            // 1 → 0.25 is 0.75 of full scale: 0.75 · 50 ms = 37.5 ms = 1800 frames at 48 kHz.
            assertEquals(dc * 0.25, seen[1800], tol)
            assertTrue(seen[1700] > dc * 0.25 + tol)
            // Back to 1: ramps up, then hands buffers on untouched again.
            target = 1f
            repeat(10) {
                p.queueInput(block(encoding, DoubleArray(480) { dc }))
                for (v in left(encoding, p.output)) {
                    assertTrue("no jump on the way up: $previous → $v", abs(v - previous) <= maxStep + tol)
                    previous = v
                }
            }
            val input = block(encoding, DoubleArray(64) { dc })
            p.queueInput(input)
            assertSame("back to the zero-copy pass-through", input, p.output)
        }
    }

    @Test
    fun `a flush keeps the level, a reset starts the next stream at the target`() {
        var target = 0.5f
        val p = processor(C.ENCODING_PCM_FLOAT) { target }
        p.queueInput(block(C.ENCODING_PCM_FLOAT, DoubleArray(64) { 0.5 }))
        assertEquals(0.25, left(C.ENCODING_PCM_FLOAT, p.output).first(), 1e-6)
        // A seek: same level on the first sample after it (no burst back to full).
        p.flush()
        p.queueInput(block(C.ENCODING_PCM_FLOAT, DoubleArray(64) { 0.5 }))
        assertEquals(0.25, left(C.ENCODING_PCM_FLOAT, p.output).first(), 1e-6)
        // A reset (sink rebuilt) while the target moved: the new stream starts AT the target, not at 1.
        p.reset()
        target = 0.3f
        p.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_FLOAT))
        p.flush()
        p.queueInput(block(C.ENCODING_PCM_FLOAT, DoubleArray(64) { 0.5 }))
        assertEquals(0.15, left(C.ENCODING_PCM_FLOAT, p.output).first(), 1e-6)
    }

    @Test
    fun `inside a media3 pipeline after the float converter, pass-through and cut both work`() {
        var target = 1f
        val cap = SpeakerVolumeCapAudioProcessor { target }
        val pipeline = AudioProcessingPipeline(ImmutableList.of<AudioProcessor>(ToFloatPcmAudioProcessor(), cap))
        val out = pipeline.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))
        assertEquals(C.ENCODING_PCM_FLOAT, out.encoding)
        pipeline.flush()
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
        target = 0.5f
        var last = 0.0
        repeat(20) {
            pipeline.queueInput(block(C.ENCODING_PCM_16BIT, DoubleArray(1024) { 0.25 }))
            val o = pipeline.output.order(ByteOrder.nativeOrder())
            while (o.hasRemaining()) last = o.float.toDouble()
        }
        assertEquals(0.125, last, 1e-6)
    }
}
