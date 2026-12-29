package iad1tya.echo.music.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin

/**
 * Row 1471 («Transición DJ» profesional, punto 2): the bass swap. The outgoing song keeps its bass until the middle of
 * the blend and the incoming one holds its own back until then; they swap in a short window, so the two bass lines are
 * never at full level together. The shelf takes the bass, not the body.
 */
@Suppress("DEPRECATION")
class DjBassSwapTest {

    private val rate = 48_000

    @Test
    fun `the swap curve hands the bass over in a short window at the middle`() {
        assertEquals(0f, DjMixCurves.outgoingBassShelfDb(0f), 0f)
        assertEquals(0f, DjMixCurves.outgoingBassShelfDb(0.42f), 0f)
        assertEquals(DjMixCurves.BASS_CUT_DB, DjMixCurves.outgoingBassShelfDb(0.58f), 0f)
        assertEquals(DjMixCurves.BASS_CUT_DB, DjMixCurves.incomingBassShelfDb(0f), 0f)
        assertEquals(0f, DjMixCurves.incomingBassShelfDb(1f), 0f)
        assertEquals(DjMixCurves.BASS_CUT_DB / 2f, DjMixCurves.outgoingBassShelfDb(0.5f), 1e-4f)
        // Complementary at every instant: the bass handed over by one side is the bass the other one takes.
        var p = 0f
        var last = 0f
        while (p <= 1f) {
            val out = DjMixCurves.outgoingBassShelfDb(p)
            assertEquals(DjMixCurves.BASS_CUT_DB, out + DjMixCurves.incomingBassShelfDb(p), 1e-4f)
            assertTrue("monotonic", out <= last + 1e-6f)
            last = out
            p += 0.01f
        }
        // Never both full: before the window the incoming is cut, after it the outgoing is.
        for (q in listOf(0.1f, 0.3f, 0.41f)) assertTrue(DjMixCurves.incomingBassShelfDb(q) <= DjMixCurves.BASS_CUT_DB + 0.01f)
        for (q in listOf(0.59f, 0.8f, 1f)) assertTrue(DjMixCurves.outgoingBassShelfDb(q) <= DjMixCurves.BASS_CUT_DB + 0.01f)
    }

    private fun levelDb(dj: CrossfadeDjFilterAudioProcessor, hz: Double, encoding: Int): Double {
        var sumIn = 0.0
        var sumOut = 0.0
        val frames = rate
        var t = 0
        while (t < frames) {
            val len = minOf(1024, frames - t)
            val bytes = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
            val buf = ByteBuffer.allocateDirect(len * 2 * bytes).order(ByteOrder.nativeOrder())
            val x = DoubleArray(len) { 0.4 * sin(2 * PI * hz * (t + it) / rate) }
            for (v in x) repeat(2) { if (encoding == C.ENCODING_PCM_FLOAT) buf.putFloat(v.toFloat()) else buf.putShort((v * 32768).toInt().toShort()) }
            buf.flip()
            dj.queueInput(buf)
            val out = dj.output.order(ByteOrder.nativeOrder())
            for (i in 0 until len) {
                val l = if (encoding == C.ENCODING_PCM_FLOAT) out.float.toDouble() else out.short / 32768.0
                if (encoding == C.ENCODING_PCM_FLOAT) out.float else out.short // the right channel, same as the left
                if (t + i >= frames / 2) {
                    sumIn += x[i] * x[i]
                    sumOut += l * l
                }
            }
            t += len
        }
        return 10 * log10(sumOut / sumIn)
    }

    private fun processor(encoding: Int, shelfDb: Float): CrossfadeDjFilterAudioProcessor =
        CrossfadeDjFilterAudioProcessor { true }.also {
            it.configure(AudioProcessor.AudioFormat(rate, 2, encoding))
            it.flush()
            // A transparent sweep filter, so only the shelf acts.
            it.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.HIGH_PASS_END_HZ)
            it.bassShelf(shelfDb)
        }

    @Test
    fun `the cut takes the bass and leaves the body, in 16-bit and float`() {
        for (encoding in listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT)) {
            val kick = levelDb(processor(encoding, DjMixCurves.BASS_CUT_DB), 50.0, encoding)
            assertTrue("50 Hz cut by about 20 dB or more: $kick", kick < -19.0)
            val body = levelDb(processor(encoding, DjMixCurves.BASS_CUT_DB), 2_000.0, encoding)
            assertTrue("2 kHz untouched: $body", body > -0.5)
            val open = levelDb(processor(encoding, 0f), 50.0, encoding)
            assertTrue("0 dB is transparent: $open", open > -0.5)
        }
    }

    @Test
    fun `a sweep that starts from off never inherits an old bass cut, a running one keeps it`() {
        val dj = processor(C.ENCODING_PCM_FLOAT, DjMixCurves.BASS_CUT_DB)
        dj.stop()
        dj.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.HIGH_PASS_END_HZ)
        assertTrue(levelDb(dj, 50.0, C.ENCODING_PCM_FLOAT) > -0.5)
        dj.bassShelf(DjMixCurves.BASS_CUT_DB)
        dj.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.HIGH_PASS_END_HZ)
        assertTrue(levelDb(dj, 50.0, C.ENCODING_PCM_FLOAT) < -19.0)
    }

    /** Row 2343 («mucho relajo»): both songs' voices used to sound whole against each other for half of the mix. */
    @Test
    fun `one voice at a time, in 16-bit and float, and nothing of the cut is left`() {
        for (encoding in listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT)) {
            fun change(hz: Double, db: Float) = levelDb(processor(encoding, 0f).also { it.voice(db) }, hz, encoding)
            assertTrue(change(1_000.0, DjMixShape.VOICE_CUT_DB) < -14.0)
            for (hz in listOf(400.0, 2_500.0)) assertTrue("$hz", change(hz, DjMixShape.VOICE_CUT_DB) < -9.0)
            assertTrue("the hats are still there", change(10_000.0, DjMixShape.VOICE_CUT_DB) > -3.5)
            for (hz in listOf(60.0, 1_000.0, 10_000.0)) assertTrue("$hz", change(hz, 0f) > -0.5)
        }
        val dj = processor(C.ENCODING_PCM_FLOAT, 0f).also { it.voice(DjMixShape.VOICE_CUT_DB) }
        dj.stop()
        dj.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.HIGH_PASS_END_HZ)
        assertTrue("a new sweep starts without it", levelDb(dj, 1_000.0, C.ENCODING_PCM_FLOAT) > -0.5)
    }

    /** Row 2358 («siento bastante espacio entre una y otra»). */
    @Test
    fun `the new song is lifted under the limiter, and a new sweep starts without it`() {
        for (encoding in listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT)) {
            assertEquals(3.0, levelDb(processor(encoding, 0f).also { it.lift(DjMixShape.LIFT_DB) }, 1_000.0, encoding), 0.3)
        }
        val dj = processor(C.ENCODING_PCM_FLOAT, 0f).also { it.lift(DjMixShape.LIFT_DB) }
        dj.stop()
        dj.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.HIGH_PASS_END_HZ)
        assertEquals(0.0, levelDb(dj, 1_000.0, C.ENCODING_PCM_FLOAT), 0.3)
        val loud = processor(C.ENCODING_PCM_FLOAT, 0f).also { it.lift(DjMixShape.LIFT_DB) }
        val input = ByteBuffer.allocateDirect(rate * 8).order(ByteOrder.nativeOrder())
        repeat(rate) { i -> val v = (0.99 * sin(2 * PI * 1_000.0 * i / rate)).toFloat(); input.putFloat(v); input.putFloat(v) }
        input.flip()
        loud.queueInput(input)
        val out = loud.output.order(ByteOrder.nativeOrder())
        while (out.hasRemaining()) assertTrue("never past full scale", out.float in -1f..1f)
    }
}
