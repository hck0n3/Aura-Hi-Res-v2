package iad1tya.echo.music.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** Row 1588: the reverb wash, the tape stop and the loop roll of the DJ filter, sample by sample. */
class DjFxTest {

    private val rate = 48_000

    @Test
    fun `the reverb stays bounded, rings after the song and dies away`() {
        val r = DjReverb(rate, 2)
        val noise = Random(1)
        var peak = 0f
        repeat(rate) { for (c in 0 until 2) peak = maxOf(peak, abs(r.process(c, noise.nextFloat() * 2f - 1f))) }
        assertTrue("bounded: $peak", peak in 0.05f..2.5f)
        var ring = 0f
        repeat(rate / 10) { for (c in 0 until 2) ring = maxOf(ring, abs(r.process(c, 0f))) }
        assertTrue("a tail after the input stops: $ring", ring > 0.01f)
        repeat(rate * 8) { for (c in 0 until 2) r.process(c, 0f) }
        var late = 0f
        repeat(rate / 10) { for (c in 0 until 2) late = maxOf(late, abs(r.process(c, 0f))) }
        assertTrue("gone after seconds: $late", late < 1e-3f)
        assertTrue(r.matches(rate, 2))
    }

    @Test
    fun `the tape stop keeps one sample per sample, slows the song and ends silent`() {
        val ms = DjMixCurves.TAPE_STOP_MS
        val v = DjVarispeed.brake(rate, 1, ms)
        val n = rate * ms / 1_000
        val tone = FloatArray(n * 2) { sin(2.0 * PI * 1_000.0 * it / rate).toFloat() * 0.5f }
        val out = FloatArray(tone.size) { v.process(0, tone[it]) }
        // The first stretch still sounds, and slower: fewer zero crossings than the live 1 kHz tone.
        fun crossings(a: FloatArray, from: Int, to: Int) = (from + 1 until to).count { (a[it - 1] < 0f) != (a[it] < 0f) }
        val live = crossings(tone, n / 4, n / 2)
        val braked = crossings(out, n / 4, n / 2)
        assertTrue("slower: $braked < $live", braked in 1 until live)
        // Past its length: silence (never the song again).
        assertTrue(out.copyOfRange(n + 10, out.size).all { it == 0f })
    }

    @Test
    fun `row 2345 - a disc that slows keeps its highs clean`() {
        val hz = 9_000.0
        val v = DjVarispeed.brake(rate, 1, 4_000)
        val n = rate * 4
        val out = FloatArray(n) { v.process(0, sin(2.0 * PI * hz * it / rate).toFloat() * 0.5f) }
        // What is left once the tone it should be (its pitch falls in a straight line) is taken away, half way through the brake.
        val from = rate * 2
        var worst = 0.0
        for (i in from until from + rate / 2) {
            val at = i.toDouble() - i.toDouble() * (i - 1) / 2.0 / n
            worst = maxOf(worst, abs(out[i] - 0.5 * sin(2.0 * PI * hz * at / rate)))
        }
        assertTrue("$worst", worst < 0.005) // 40 dB under it; a straight line between samples left 0.08
    }

    @Test
    fun `row 2313 - the brake lasts as long at any playback speed`() {
        for (speed in listOf(0.5f, 1f, 2f)) {
            val dj = CrossfadeDjFilterAudioProcessor { true }
            dj.configure(androidx.media3.common.audio.AudioProcessor.AudioFormat(rate, 1, androidx.media3.common.C.ENCODING_PCM_FLOAT))
            dj.flush()
            dj.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.HIGH_PASS_END_HZ)
            dj.brake(DjMixCurves.TAPE_STOP_MS, speed)
            val n = rate * 6
            val buf = java.nio.ByteBuffer.allocateDirect(n * 4).order(java.nio.ByteOrder.nativeOrder())
            for (i in 0 until n) buf.putFloat(sin(2.0 * PI * 1_000.0 * i / rate).toFloat() * 0.5f)
            buf.flip()
            dj.queueInput(buf)
            val out = dj.output.order(java.nio.ByteOrder.nativeOrder())
            var last = 0
            for (i in 0 until n) if (abs(out.float) > 0.005f) last = i
            assertEquals("at $speed", DjMixCurves.TAPE_STOP_MS.toFloat(), last * 1_000f / rate / speed, 150f)
        }
    }

    @Test
    fun `the loop roll repeats the beat on the grid, then silence, and never runs off its clock`() {
        val beatMs = 100.0
        val beat = (beatMs * rate / 1_000).toInt()
        val startUs = 1_000_000L
        val v = DjVarispeed.roll(rate, 1, beatMs, startMediaUs = startUs, heardMediaUs = 900_000L)
        v.place(nowMediaUs = 900_000L) // the stream is 100 ms before the beat
        val wait = rate / 10
        val song = FloatArray(wait + beat * 5) { (it % 997) / 997f } // a ramp that never repeats inside a beat
        val out = FloatArray(song.size) { v.process(0, song[it]) }
        for (i in 0 until wait + beat) assertEquals("live until the beat is captured ($i)", song[i], out[i], 0f)
        // The first half-beat repeat replays the captured beat's start (past its short edge).
        val edge = DjVarispeed.EDGE_MS * rate / 1_000
        for (u in edge until beat / 2 - edge) assertEquals(song[wait + u], out[wait + beat + u], 1e-6f)
        // 2.5 beats of repeats, then silence.
        val end = wait + beat + beat * 5 / 2
        assertTrue(out.copyOfRange(end + 8, out.size).all { it == 0f })

        // A stream clock far from what the player reported, an unknown clock or a beat already past: untouched.
        for (now in listOf(5_000_000L, null)) {
            val s = DjVarispeed.roll(rate, 1, beatMs, startMediaUs = startUs, heardMediaUs = 900_000L)
            s.place(now)
            assertTrue((0 until rate).all { s.process(0, 0.25f) == 0.25f })
        }
        val past = DjVarispeed.roll(rate, 1, beatMs, startMediaUs = startUs, heardMediaUs = 1_200_000L)
        past.place(1_200_000L)
        assertTrue((0 until rate).all { past.process(0, 0.25f) == 0.25f })
    }
}
