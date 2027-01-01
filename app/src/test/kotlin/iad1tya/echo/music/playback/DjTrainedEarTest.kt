package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjBeatAnalysis
import iad1tya.echo.music.playback.audio.DjEar
import iad1tya.echo.music.playback.audio.DjSections
import iad1tya.echo.music.playback.audio.DjTrainedEar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** Rows 2401 to 2403: what is done with what the trained ear hears. The model itself needs a phone. */
class DjTrainedEarTest {

    /** The [ones] as the model says them: what each 20 ms are like the first of a bar. */
    private fun heard(beats: List<Double>, ones: List<Double>) = DjTrainedEar.Heard(
        beats.toDoubleArray(),
        DoubleArray(3_100) { -4.0 }.also { like -> ones.forEach { like[(it / 20.0).roundToInt()] = 4.0 } },
    )

    private fun DjTrainedEar.Heard.pulse(hops: Int) = pulse(listOf(0 until hops), hops, 10.0)

    @Test
    fun `the model is given what it was taught with`() {
        // Values of the same sound as the model's own front end (PyTorch's) gives them.
        val sound = ShortArray(24_000) {
            val t = it / 12_000.0
            (9_000.0 * sin(2.0 * PI * (200.0 + 600.0 * t) * t) + 6_000.0 * sin(2.0 * PI * 3_000.0 * t)).toInt().toShort()
        }
        val mel = DjTrainedEar.mel(sound, sound.size, 12_000.0)
        assertEquals(100, mel.size / 128)
        for ((at, value) in listOf((0 to 5) to 7.1708, (0 to 90) to 5.0339, (30 to 10) to 0.0634, (50 to 40) to 2.0263, (99 to 20) to 0.9947, (99 to 91) to 2.6104)) assertEquals("$at", value, mel[at.first * 128 + at.second].toDouble(), 0.01)
    }

    @Test
    fun `a stretch that is no whole number of parts is heard whole`() {
        fun mel(frames: Int) = FloatArray(frames * 128) { (it / 128).toFloat() }
        // A beat every 25 frames, as the frame itself says.
        fun run(part: FloatArray) = Array(750) { i ->
            val frame = part[i * 128].toInt()
            floatArrayOf(if (frame % 25 == 10) 1f else -1f, if (frame % 100 == 10) 1f else -1f)
        }
        for (frames in listOf(400, 752, 1_500, 2_000)) {
            val pulse = DjTrainedEar.heard(mel(frames), ::run).pulse(frames * 2)
            if (frames == 400) {
                assertNotNull("as in a mirror", pulse)
                continue
            }
            assertEquals(120.0, pulse!!.beat.bpm, 0.01)
            assertEquals(200.0, pulse.beat.firstBeatMs, 0.5)
            assertTrue(pulse.beat.bar)
        }
    }

    @Test
    fun `beats that were missed are counted all the same`() {
        val beats = MutableList(60) { 200.0 + 500.0 * it }
        val ones = beats.drop(2).filterIndexed { i, _ -> i % 4 == 0 }
        beats.removeAt(30)
        beats.removeAt(12)
        beats.add(20, beats[20] - 210.0)
        val pulse = heard(beats, ones).pulse(3_000)!!
        assertEquals(120.0, pulse.beat.bpm, 0.01)
        assertEquals(1_200.0, pulse.beat.firstBeatMs, 1.0)
        assertTrue(pulse.beat.bar && pulse.bend == null)
        assertFalse("in three, no bar of the other song fits over its own", heard(beats, List(20) { 200.0 + 1_500.0 * it }).pulse(3_000)!!.beat.bar)
        val slow = List(20) { 200.0 + 1_400.0 * it }
        val beat = heard(slow, slow.drop(1).filterIndexed { i, _ -> i % 4 == 0 }).pulse(3_000)!!.beat
        assertEquals("a very slow one is counted at twice its beat", 60_000.0 / 700.0, beat.bpm, 0.01)
        assertTrue(beat.bar)
        assertEquals(1_600.0, beat.firstBeatMs, 1.0)
        assertNull("strokes that keep no time", heard(List(40) { 700.0 * it + 300.0 * (it * it % 7) }, emptyList()).pulse(3_000))
    }

    @Test
    fun `the one is told from all four beats and not only from the clear ones`() {
        val beats = DoubleArray(60) { 200.0 + 500.0 * it }
        fun bar(vararg like: Double): Double? {
            val ones = DoubleArray(1_500) { -5.0 }
            beats.forEachIndexed { n, ms -> ones[(ms / 20.0).toInt()] = like[n % 4] }
            val whole = DjTrainedEar.Heard(beats, ones)
            val beat = whole.pulse(3_000)!!.beat
            // What is left of a stretch is counted from where it was cut.
            val part = whole.part(1_010.0, 30_000.0).pulse(2_899)!!.beat
            assertEquals(beat.bar, part.bar)
            if (beat.bar) assertEquals(0.0, DjBeatPlanning.wrap(part.firstBeatMs + 1_010.0 - beat.firstBeatMs, 2_000.0), 1.0)
            return beat.firstBeatMs.takeIf { beat.bar }
        }
        assertEquals("no beat is clearly the one, and the third is the likeliest all the same", 1_200.0, bar(-3.0, -4.0, -0.5, -4.0)!!, 1.0)
        assertNull("two that are as likely: nobody knows", bar(2.0, -4.0, 1.8, -4.0))
    }

    @Test
    fun `what is not compressed is read as it is`() {
        assertFalse(DjAheadMeasure.givesFloat("audio/raw"))
        assertTrue(listOf("audio/opus", "audio/mp4a-latm", "audio/flac", "audio/mpeg").all(DjAheadMeasure::givesFloat))
    }

    @Test
    fun `a beat that moves is followed`() {
        // It goes from 100 to 110 beats a minute.
        val beats = mutableListOf(400.0)
        while (beats.last() < 59_000.0) beats += beats.last() + 60_000.0 / (100.0 + beats.last() / 6_000.0)
        val ones = beats.filterIndexed { i, _ -> i % 4 == 0 }
        val pulse = heard(beats, ones).pulse(6_000)!!
        val bend = pulse.bend!!
        assertTrue(pulse.beat.bar)
        for (bar in 1 until 20) {
            val even = pulse.beat.firstBeatMs + bar * 4 * 60_000.0 / pulse.beat.bpm
            assertEquals("$bar", ones[bar], bend.real(even), 12.0)
        }
        assertEquals(108.3, bend.bpm(pulse.beat.bpm, 45_000.0, 55_000.0), 0.5)
    }

    @Test
    fun `who knows is believed over the levels, and keeps the bar`() {
        val loud = FloatArray(3_000) { if (it % 50 < 5) -10f else -40f } // 120 a minute, from 0
        val ear = heard(List(50) { 250.0 + 600.0 * it }, List(12) { 850.0 + 2_400.0 * it })
        val beat = DjBeatAnalysis.atEdge(loud, 10.0, loud, loud, tail = false, heard = ear)!!
        assertEquals(100.0, beat.bpm, 0.01)
        assertEquals(850.0, beat.firstBeatMs, 1.0)
        assertTrue(beat.bar)
        val bands = DjSections.Bands(loud, loud, loud, 10.0)
        assertEquals(850.0, DjSections.count(bands, beat).firstBeatMs, 1.0)
        val fast = DjSections.count(bands, DjBeatAnalysis.Beat(160.0, 300.0, true, 10.0))
        assertEquals(80.0, fast.bpm, 0.01)
        assertTrue("one of its two bars", listOf(300.0, 1_800.0).any { abs(fast.firstBeatMs - it) < 1.0 })
    }

    @Test
    fun `the last seconds of what plays are kept as sound, in their place`() {
        for (rate in listOf(44_100, 48_000)) {
            val ear = DjEar().apply { on = true }
            val block = rate / 100
            for (b in 0 until 4_000) { // 40 s, with a stroke every second
                val pcm = ByteBuffer.allocateDirect(block * 4).order(ByteOrder.nativeOrder())
                val x: Short = if (b % 100 == 0) 20_000 else 0
                repeat(block * 2) { pcm.putShort(x) }
                pcm.flip()
                ear.feed(pcm, isFloat = false, channels = 2, sampleRate = rate, atUs = 50_000_000L + b * 10_000L)
            }
            val last = ear.last()!!
            assertEquals(15.0, last.sound.size / last.soundRate, 0.01)
            val stroke = last.sound.indexOfFirst { it > 10_000 } * 1_000.0 / last.soundRate
            val inSong = last.endMs - last.bassDb.size * last.hopMs + last.soundMs + stroke
            assertEquals("$rate", 0.0, DjBeatPlanning.wrap(inSong, 1_000.0), 1.0)
        }
    }

    @Test
    fun `a beat that was heard is kept as such, and an older one of DJ Pro is measured again`() {
        val facts = mapOf("a" to DjTrackFactsStore.Facts(bpmA = 120.0, beatA = 10L, earA = 1, takeA = 40_000L))
        val line = DjTrackFactsStore.encode(facts)
        assertEquals(facts, DjTrackFactsStore.decode(line))
        val old = DjTrackFactsStore.decode(line.replace("pv=${DjTrackFactsStore.PRO_VERSION}", "pv=3").replace("\tearA=1", "")).getValue("a")
        assertEquals(-1L, old.takeA)
        assertEquals("kept until somebody who knows hears it", 120.0, old.bpmA, 0.0)
        assertEquals(0, old.earA)
    }
}
