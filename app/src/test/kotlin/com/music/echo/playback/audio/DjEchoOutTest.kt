package iad1tya.echo.music.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import iad1tya.echo.music.playback.DjMixPlanning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Row 1473 («Transición DJ» profesional, punto 5, echo-out): a song that ends abruptly leaves on repeats of itself,
 * each quieter than the one before, at a delay locked to its tempo when that is known.
 */
@Suppress("DEPRECATION")
class DjEchoOutTest {

    private val rate = 48_000

    @Test
    fun `the echo is whole before the song behind it is cut, and not there when the mix starts`() {
        assertEquals(0f, DjMixCurves.echoOutAmount(0f), 0f)
        // Row 2312: it used to come in from 40 to 70 % of the fade, when the song was already under the new one.
        assertEquals(0f, DjMixCurves.echoOutAmount(0.15f), 0f)
        assertEquals(1f, DjMixCurves.echoOutAmount(DjMixShape.ECHO_CUT), 0f)
        assertEquals(1f, DjMixCurves.echoOutAmount(1f), 0f)
        var last = 0f
        var p = 0f
        while (p <= 1f) {
            val a = DjMixCurves.echoOutAmount(p)
            assertTrue(a >= last)
            last = a
            p += 0.01f
        }
    }

    @Test
    fun `the delay is three quarters of a beat for a known tempo, else a fixed slap`() {
        assertEquals(375, DjMixPlanning.echoDelayMs(120f))
        assertEquals(500, DjMixPlanning.echoDelayMs(90f))
        assertEquals(DjMixPlanning.ECHO_FIXED_MS, DjMixPlanning.echoDelayMs(0f))
        assertEquals(DjMixPlanning.ECHO_FIXED_MS, DjMixPlanning.echoDelayMs(400f))
        assertEquals(DjMixCurves.ECHO_MAX_MS, DjMixPlanning.echoDelayMs(60f))
    }

    /** One click after [leadFrames] of silence, then silence; the output's left channel. */
    private fun run(encoding: Int, amount: Float, delayMs: Int, leadFrames: Int, totalFrames: Int): DoubleArray {
        val dj = CrossfadeDjFilterAudioProcessor { true }
        dj.configure(AudioProcessor.AudioFormat(rate, 2, encoding))
        dj.flush()
        // A transparent sweep (low-pass at 20 kHz would still smear a click; the high-pass end is flat above 20 Hz).
        dj.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.HIGH_PASS_END_HZ)
        dj.echo(amount, delayMs)
        val out = DoubleArray(totalFrames)
        val bytes = if (encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        var t = 0
        while (t < totalFrames) {
            val len = minOf(960, totalFrames - t)
            val buf = ByteBuffer.allocateDirect(len * 2 * bytes).order(ByteOrder.nativeOrder())
            for (i in 0 until len) {
                val v = if (t + i == leadFrames) 0.5 else 0.0
                repeat(2) { if (bytes == 4) buf.putFloat(v.toFloat()) else buf.putShort((v * 32768).toInt().toShort()) }
            }
            buf.flip()
            dj.queueInput(buf)
            val o = dj.output.order(ByteOrder.nativeOrder())
            for (i in 0 until len) {
                out[t + i] = if (bytes == 4) o.float.toDouble() else o.short / 32768.0
                if (bytes == 4) o.float else o.short
            }
            t += len
        }
        return out
    }

    private fun peakAround(x: DoubleArray, at: Int, width: Int = 200): Double {
        var m = 0.0
        for (i in maxOf(0, at - width) until minOf(x.size, at + width)) m = maxOf(m, abs(x[i]))
        return m
    }

    @Test
    fun `a click comes back at the delay, each repeat quieter, and dies out`() {
        for (encoding in listOf(C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_16BIT)) {
            val lead = rate / 2 // the amount has glided to full by then
            val d = 375 * rate / 1000
            val y = run(encoding, 1f, 375, lead, rate * 6)
            val direct = peakAround(y, lead)
            val r1 = peakAround(y, lead + d)
            val r2 = peakAround(y, lead + 2 * d)
            val r3 = peakAround(y, lead + 3 * d)
            assertTrue("direct $direct", direct > 0.1)
            assertTrue("first repeat $r1", r1 > 0.02)
            assertTrue("decaying $r1 > $r2 > $r3", r1 > r2 && r2 > r3 && r3 > 0.0)
            // Nothing between the repeats.
            assertTrue(peakAround(y, lead + d / 2, 100) < 0.01)
            // After 5 s (13 repeats at -7 dB or less each) it is inaudible.
            assertTrue(peakAround(y, lead + 5 * rate - 300, 250) < 0.0005)
        }
    }

    @Test
    fun `row 2312 - once the song is cut only its repeats go on, and never with nothing behind them`() {
        fun last(cut: Float, echo: Float): Pair<Double, Double> {
            val dj = CrossfadeDjFilterAudioProcessor { true }
            dj.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_FLOAT))
            dj.flush()
            dj.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.HIGH_PASS_END_HZ)
            if (echo > 0f) dj.echo(echo, 375)
            // One second of tone, then the cut; the song goes on.
            val x = FloatArray(rate * 4) { 0.3f * kotlin.math.sin(2.0 * Math.PI * 440.0 * it / rate).toFloat() }
            val y = DoubleArray(x.size)
            for (t in x.indices step 960) {
                if (t >= rate) dj.cutSource(cut)
                val buf = ByteBuffer.allocateDirect(960 * 8).order(ByteOrder.nativeOrder())
                for (i in 0 until 960) repeat(2) { buf.putFloat(x[t + i]) }
                buf.flip()
                dj.queueInput(buf)
                val o = dj.output.order(ByteOrder.nativeOrder())
                for (i in 0 until 960) { y[t + i] = o.float.toDouble(); o.float }
            }
            return peakAround(y, rate + rate / 4, 1_000) to peakAround(y, rate * 4 - 1_200, 1_000)
        }
        val (repeats, end) = last(cut = 1f, echo = 1f)
        assertTrue("the repeats are heard: $repeats", repeats > 0.05)
        assertTrue("and fade out though the song goes on: $end", end < 0.02)
        assertTrue("without an echo there is no cut", last(cut = 1f, echo = 0f).second > 0.25)
    }

    @Test
    fun `no echo amount, no repeat`() {
        val lead = rate / 2
        val y = run(C.ENCODING_PCM_FLOAT, 0f, 375, lead, rate * 2)
        assertTrue(peakAround(y, lead) > 0.1)
        assertTrue(peakAround(y, lead + 375 * rate / 1000) < 1e-4)
    }

    @Test
    fun `a new sweep from off never inherits an old echo`() {
        val dj = CrossfadeDjFilterAudioProcessor { true }
        dj.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_FLOAT))
        dj.flush()
        dj.sweep(CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS, 2_000f)
        dj.echo(1f, 375)
        dj.stop()
        dj.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.HIGH_PASS_END_HZ)
        val lead = rate / 2
        val buf = ByteBuffer.allocateDirect(rate * 2 * 2 * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until rate * 2) repeat(2) { buf.putFloat(if (i == lead) 0.5f else 0f) }
        buf.flip()
        dj.queueInput(buf)
        val o = dj.output.order(ByteOrder.nativeOrder())
        var late = 0.0
        for (i in 0 until rate * 2) {
            val v = abs(o.float.toDouble())
            o.float
            if (abs(i - (lead + 375 * rate / 1000)) < 200) late = maxOf(late, v) // where a repeat would be
        }
        assertTrue("late $late", late < 1e-4)
    }
}
