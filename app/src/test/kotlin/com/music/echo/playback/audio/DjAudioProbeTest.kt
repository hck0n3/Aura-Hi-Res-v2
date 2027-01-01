package iad1tya.echo.music.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Row 1470 (punto 1): the once-per-song measures behind «empezar la mezcla donde la canción termina de verdad»: the
 * incoming song's leading DIGITAL silence (never a quiet intro) and the outgoing song's music end relative to its level.
 */
class DjAudioProbeTest {

    private val rate = 48_000

    private fun pcm16(samples: DoubleArray, channels: Int = 2): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(samples.size * channels * 2).order(ByteOrder.nativeOrder())
        for (s in samples) repeat(channels) { buf.putShort((s * 32768).roundToInt().coerceIn(-32768, 32767).toShort()) }
        buf.flip()
        return buf
    }

    private fun feedSeconds(probe: DjAudioProbe, seconds: Double, level: (Int) -> Double) {
        val total = (seconds * rate).toInt()
        var t = 0
        while (t < total) {
            val len = minOf(1024, total - t)
            val start = t
            val block = pcm16(DoubleArray(len) { level(start + it) })
            val before = block.position()
            probe.feed(block, isFloat = false, channels = 2, rate = rate)
            assertEquals("the probe never moves the buffer", before, block.position())
            t += len
        }
    }

    private fun sine(amp: Double, hz: Double = 220.0): (Int) -> Double = { i -> amp * sin(2 * PI * hz * i / rate) }

    @Test
    fun `the lead silence is the digital silence before the first sound, dither included`() {
        val probe = DjAudioProbe()
        probe.arm(DjAudioProbe.Mode.INTRO)
        // 0.6 s of zeros with +-3 LSB of dither, then music.
        feedSeconds(probe, 0.6) { i -> if (i % 2 == 0) 3.0 / 32768 else -3.0 / 32768 }
        assertNull("nothing until the first sound", probe.result)
        feedSeconds(probe, 0.5, sine(0.3))
        val r = probe.result!!
        assertEquals(probe.generation, r.generation)
        assertEquals(600L, r.leadSilenceMs)
        assertEquals(-1L, r.relativeTailMs)
        assertTrue("measured once: it stops", !probe.wants())
    }

    @Test
    fun `a quiet but real intro is not silence`() {
        val probe = DjAudioProbe()
        probe.arm(DjAudioProbe.Mode.INTRO)
        // -50 dBFS from the first sample: the kind of intro the owner did not want skipped (2026-08-18).
        feedSeconds(probe, 0.2, sine(0.00316))
        assertEquals(0L, probe.result!!.leadSilenceMs)
    }

    @Test
    fun `a seek during the intro measure leaves the song unmeasured`() {
        val probe = DjAudioProbe()
        probe.arm(DjAudioProbe.Mode.INTRO)
        probe.onFlush() // the stream's own first flush, before any audio: kept
        feedSeconds(probe, 0.3) { 0.0 }
        probe.onFlush()
        feedSeconds(probe, 0.3, sine(0.3))
        assertNull(probe.result)
    }

    @Test
    fun `the tail measure finds where the music ends under the song's own level`() {
        val probe = DjAudioProbe()
        probe.arm(DjAudioProbe.Mode.TAIL)
        // 20 s of song at -16 dBFS RMS, 4 s of a -50 dBFS noise floor (over the -42 dBFS silence threshold in peak, but
        // 34 dB under the body), then the end of the stream.
        feedSeconds(probe, 20.0, sine(0.2))
        feedSeconds(probe, 4.0, sine(0.0045))
        assertNull(probe.result)
        probe.onEndOfStream()
        val tail = probe.result!!.relativeTailMs
        assertTrue("about 4 s: $tail", tail in 3_980L..4_020L)
    }

    @Test
    fun `a later arm never takes an older measure`() {
        val probe = DjAudioProbe()
        probe.arm(DjAudioProbe.Mode.INTRO)
        feedSeconds(probe, 0.1, sine(0.3))
        val first = probe.result!!
        probe.arm(DjAudioProbe.Mode.TAIL)
        assertTrue(first.generation != probe.generation)
    }

    @Test
    fun `row 1479 - the measure says the stream's rate and whether it came as float`() {
        val probe = DjAudioProbe()
        probe.arm(DjAudioProbe.Mode.INTRO)
        feedSeconds(probe, 0.1, sine(0.3))
        val r = probe.result!!
        assertEquals(rate, r.sampleRate)
        assertTrue(!r.floatInput)
        val f = DjAudioProbe()
        f.arm(DjAudioProbe.Mode.INTRO)
        val buf = ByteBuffer.allocateDirect(4800 * 8).order(ByteOrder.nativeOrder())
        repeat(4800) { i -> val v = (0.3 * sin(2 * PI * 220.0 * i / 96_000)).toFloat(); buf.putFloat(v); buf.putFloat(v) }
        buf.flip()
        f.feed(buf, isFloat = true, channels = 2, rate = 96_000)
        assertEquals(96_000, f.result!!.sampleRate)
        assertTrue(f.result!!.floatInput)
        // Row 2406: float made of 16 bits by «Procesado en 32 bits».
        buf.rewind()
        f.arm(DjAudioProbe.Mode.INTRO)
        f.feed(buf, isFloat = true, channels = 2, rate = 96_000, floatSource = false)
        assertTrue(!f.result!!.floatInput)
    }
}
