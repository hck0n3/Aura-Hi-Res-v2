package iad1tya.echo.music.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Row 1474 (punto 4, beat matching): tempo, beat and downbeat of synthetic click tracks, measured the way the app does
 * (the probe's bass level per hop, then the analysis), and no tempo at all where there is no steady beat.
 */
class DjBeatAnalysisTest {

    private val rate = 44_100

    /**
     * A kick (a 55 Hz burst with a fast decay) on every beat from [firstBeatS], twice as loud on the first of each bar,
     * hi-hats between them and a little broadband noise; [bpmAt] gives the tempo at a time (s).
     */
    private fun track(
        seconds: Double,
        firstBeatS: Double,
        bpmAt: (Double) -> Double,
        noise: Double = 0.01,
        seed: Long = 1,
        accent: Boolean = true,
    ): DoubleArray {
        val n = (seconds * rate).toInt()
        val out = DoubleArray(n)
        val rnd = Random(seed)
        for (i in 0 until n) out[i] = noise * (rnd.nextDouble() * 2 - 1)
        var t = firstBeatS
        var k = 0
        while (t < seconds) {
            val start = (t * rate).toInt()
            val amp = if (accent && k % 4 == 0) 0.6 else 0.3
            for (j in 0 until (0.2 * rate).toInt()) {
                if (start + j >= n) break
                val s = j.toDouble() / rate
                out[start + j] += amp * exp(-s / 0.05) * sin(2 * PI * 55 * s)
            }
            val beat = 60.0 / bpmAt(t)
            val hat = ((t + beat / 2) * rate).toInt()
            for (j in 0 until (0.03 * rate).toInt()) {
                if (hat + j >= n) break
                out[hat + j] += 0.1 * exp(-j / (0.005 * rate)) * (rnd.nextDouble() * 2 - 1)
            }
            t += beat
            k++
        }
        return out
    }

    private fun measureIntro(samples: DoubleArray): DjAudioProbe.Result {
        val probe = DjAudioProbe()
        probe.arm(DjAudioProbe.Mode.INTRO, withBeats = true)
        var t = 0
        while (t < samples.size) {
            val len = minOf(2048, samples.size - t)
            val buf = ByteBuffer.allocateDirect(len * 4).order(ByteOrder.nativeOrder())
            for (i in 0 until len) {
                val v = (samples[t + i] * 32768).roundToInt().coerceIn(-32768, 32767).toShort()
                buf.putShort(v)
                buf.putShort(v)
            }
            buf.flip()
            probe.feed(buf, isFloat = false, channels = 2, rate = rate)
            t += len
        }
        return probe.result!!
    }

    @Test
    fun `steady click tracks give their tempo, first downbeat and bar`() {
        for (bpm in listOf(92.0, 123.5, 140.0)) {
            val first = 0.5 + 0.137
            val r = measureIntro(track(32.0, first, { bpm }))
            assertTrue("final", r.final)
            val beat = DjBeatAnalysis.analyse(r.bassDb!!, hopMs = r.hopMs)
            assertNotNull("$bpm", beat)
            beat!!
            assertEquals("$bpm", bpm, beat.bpm, bpm * 0.001)
            assertTrue("$bpm downbeat", beat.bar)
            assertEquals("$bpm first downbeat ms", first * 1000, beat.firstBeatMs, 15.0)
        }
        // Drum and bass is read at half tempo: the same grid every other beat, which the mix accepts (half/double).
        val dnb = measureIntro(track(32.0, 0.4, { 174.0 }))
        assertEquals(87.0, DjBeatAnalysis.analyse(dnb.bassDb!!, hopMs = dnb.hopMs)!!.bpm, 0.1)
    }

    @Test
    fun `noise, a drifting tempo or too little audio give no tempo`() {
        val rnd = Random(7)
        val noise = FloatArray(3000) { (-30 + rnd.nextGaussian() * 3).toFloat() }
        assertNull(DjBeatAnalysis.analyse(noise, hopMs = 10.0))
        val drift = measureIntro(track(32.0, 0.2, { t -> 100.0 + t * 1.0 })) // 100 -> 132 BPM
        assertNull(DjBeatAnalysis.analyse(drift.bassDb!!, hopMs = drift.hopMs))
        assertNull(DjBeatAnalysis.analyse(FloatArray(800) { if (it % 50 == 0) -10f else -40f }, hopMs = 10.0))
    }

    @Test
    fun `a flat bar (no accented one) still gives the beat, not a bar`() {
        val r = measureIntro(track(32.0, 0.31, { 120.0 }, seed = 3, accent = false))
        val beat = DjBeatAnalysis.analyse(r.bassDb!!, hopMs = r.hopMs)!!
        assertEquals(120.0, beat.bpm, 0.12)
        assertTrue(!beat.bar)
        val phaseMs = ((beat.firstBeatMs - 310.0) % 500.0 + 500.0) % 500.0
        assertTrue("on a beat: $phaseMs", phaseMs < 15.0 || phaseMs > 485.0)
    }

    @Test
    fun `the outgoing grid is anchored to the end of the stream`() {
        val bpm = 126.0
        val seconds = 70.0
        val first = 0.25
        val samples = track(seconds, first, { bpm })
        val probe = DjAudioProbe()
        probe.arm(DjAudioProbe.Mode.TAIL, withBeats = true)
        var t = 0
        while (t < samples.size) {
            val len = minOf(4096, samples.size - t)
            val buf = ByteBuffer.allocateDirect(len * 4).order(ByteOrder.nativeOrder())
            for (i in 0 until len) {
                val v = (samples[t + i] * 32768).roundToInt().coerceIn(-32768, 32767).toShort()
                buf.putShort(v)
                buf.putShort(v)
            }
            buf.flip()
            probe.feed(buf, isFloat = false, channels = 2, rate = rate)
            t += len
        }
        probe.onEndOfStream()
        val r = probe.result!!
        assertEquals(seconds * 1000, r.measuredMs.toDouble(), 1.0)
        val beat = DjBeatAnalysis.analyse(r.bassDb!!, hopMs = r.hopMs)!!
        assertEquals(bpm, beat.bpm, bpm * 0.001)
        assertTrue(beat.bar)
        val beforeEnd = iad1tya.echo.music.playback.DjBeatPlanning.lastBeatBeforeEndMs(beat, r.bassDb!!.size, r.hopMs, r.endAfterLastHopMs)
        // That point, in media time from the start, sits on a true downbeat (first + k bars).
        val atMs = seconds * 1000 - beforeEnd
        val bar = 4 * 60_000.0 / bpm
        val off = ((atMs - first * 1000) % bar + bar) % bar
        assertTrue("on a downbeat: $off", off < 15.0 || off > bar - 15.0)
    }

    @Test
    fun `a speed change mid-sweep (drain, then flush) does not restart the filter`() {
        // Row 1474: media3 drains the chain to the end of the stream and flushes it on every speed change; the audio
        // goes on, so the high-pass must too (a restart from rest is a step in the output, a click).
        val dj = CrossfadeDjFilterAudioProcessor { true }
        dj.configure(androidx.media3.common.audio.AudioProcessor.AudioFormat(rate, 2, androidx.media3.common.C.ENCODING_PCM_FLOAT))
        dj.flush()
        dj.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, 120f)
        fun feed(from: Int, len: Int): DoubleArray {
            val buf = ByteBuffer.allocateDirect(len * 8).order(ByteOrder.nativeOrder())
            for (i in 0 until len) {
                val v = (0.5 * sin(2 * PI * 1000.0 * (from + i) / rate)).toFloat()
                buf.putFloat(v)
                buf.putFloat(v)
            }
            buf.flip()
            dj.queueInput(buf)
            val o = dj.output.order(ByteOrder.nativeOrder())
            return DoubleArray(len) { o.float.toDouble().also { o.float } }
        }
        val a = feed(0, 4812) // ends near a crest of the sine: a restart from rest would drop to 0
        dj.queueEndOfStream()
        dj.flush()
        val b = feed(4812, 4800)
        // At 1 kHz the high-pass is transparent: the output follows the sine across the flush with no jump.
        val expectedStep = 0.5 * (sin(2 * PI * 1000.0 * 4812 / rate) - sin(2 * PI * 1000.0 * 4811 / rate))
        assertTrue("a crest: ${a[4811]}", abs(a[4811]) > 0.3)
        assertEquals(expectedStep, b[0] - a[4811], 0.02)
    }
}
