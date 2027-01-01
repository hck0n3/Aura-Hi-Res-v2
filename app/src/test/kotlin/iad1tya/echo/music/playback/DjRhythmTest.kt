package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjRhythm
import iad1tya.echo.music.playback.audio.DjTropicalEar
import iad1tya.echo.music.sound.SoundFrontend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Row 2416: «DJ Pro» keeps two songs together for long only when they are danced alike. */
class DjRhythmTest {
    private val rate = 11_025.0
    private val sixteenth = 0.125 // at 120 beats a minute

    /** A kick, a snare and a hat on the sixteenths of every bar given for each. */
    private fun drums(kick: Set<Int>, snare: Set<Int>, hat: Set<Int>): ShortArray {
        val noise = Random(7)
        return ShortArray((40 * rate).toInt()) {
            val t = it / rate
            val at = (t / sixteenth).toInt() % 16
            fun hit(on: Set<Int>, fall: Double) = if (at in on) exp(-(t % sixteenth) * fall) else 0.0
            val x = 0.6 * hit(kick, 25.0) * sin(2 * PI * 60 * t) + 0.4 * hit(snare, 40.0) * sin(2 * PI * 500 * t) + 0.3 * hit(hat, 60.0) * (noise.nextDouble() - 0.5)
            (x * 20_000).toInt().toShort()
        }
    }

    private fun figure(sound: ShortArray, from: Double) = DjRhythm.figure(sound, sound.size, rate) { from + it * sixteenth }

    private val house = drums(setOf(0, 4, 8, 12), setOf(4, 12), setOf(2, 6, 10, 14))
    private val byHand = drums(setOf(3, 6, 11, 14), setOf(0, 3, 6, 10, 12), setOf(0, 3, 4, 7, 8, 11, 12, 15))

    @Test
    fun `the drums of a song are told from those of another`() {
        val one = figure(house, 2.0)
        assertEquals(48, one.length)
        assertTrue(DjRhythm.alike(one, figure(house, 4.0))!! > 0.9)
        // The first of a bar was taken for the third beat of it.
        assertTrue(DjRhythm.alike(one, figure(house, 5.0))!! > 0.9)
        assertTrue(DjRhythm.alike(one, figure(byHand, 2.0))!! < 0.4)
        // With less than four bars left nobody knows.
        assertEquals("", figure(house, 33.5))
        assertEquals(48, figure(house, 31.5).length)
        assertEquals("", figure(house, -1.0))
        assertNull(DjRhythm.alike(one, ""))
        assertNull(DjRhythm.alike(one, "z".repeat(48)))
    }

    /** Aura for PC draws the same one: its `rhythm.rs` has this very text. */
    @Test
    fun `a figure is the same in both apps`() {
        val sound = ShortArray((40 * rate).toInt()) { i ->
            val t = i / rate
            val at = (t / sixteenth).toInt() % 16
            fun hit(every: Int, hz: Double, loud: Double) = (if (at % every == 0) loud else 0.1 * loud) * exp(-(t % sixteenth) * 30.0) * sin(2 * PI * hz * t)
            ((hit(4, 60.0, 0.5) + hit(3, 600.0, 0.3) + hit(2, 4_000.0, 0.2)) * 20_000).toInt().toShort()
        }
        assertEquals("8f288f298f288f28d929d83e3e947f297c2f7b2f2f7b2f2f", figure(sound, 1.9))
    }

    @Test
    fun `two songs danced apart are together only for a moment`() {
        val nobody = DjGenreTable.Kind(null, null)
        fun song(bpm: Double, drums: ShortArray?, latin: Double): DjTrackFactsStore.Facts {
            val figure = drums?.let { figure(it, 2.0) }.orEmpty()
            return DjTrackFactsStore.Facts(takeBpmA = bpm, exitBpmZ = bpm, takesA = figure, leavesZ = figure, latinA = latin, latinZ = latin)
        }
        fun brief(a: DjTrackFactsStore.Facts?, b: DjTrackFactsStore.Facts?) =
            DjRhythm.brief(a, nobody, b, nobody).also { assertEquals(it, DjRhythm.brief(b, nobody, a, nobody)) }
        val club = song(124.0, house, 0.0)
        assertFalse(brief(club, song(128.0, house, 0.05)))
        assertTrue("another figure", brief(club, song(128.0, byHand, 0.0)))
        assertTrue("no speed suits both", brief(club, song(90.0, house, 0.0)))
        assertTrue("one is tropical", brief(club, song(124.0, house, 0.6)))
        assertFalse("both are", brief(song(126.0, house, 0.7), song(130.0, house, 0.5)))
        assertFalse("nobody is sure", brief(club, song(124.0, house, 0.2)))
        // Nothing clashes with a song without drums, nor with one that nobody heard.
        assertFalse(brief(club, song(124.0, null, -1.0)))
        assertFalse(brief(club, DjTrackFactsStore.Facts()))
        assertFalse(brief(club, null))
        // The tempo of an end that only keeps that of the other one.
        assertTrue(brief(club, song(0.0, null, -1.0).copy(takeBpmA = 0.0, exitBpmZ = 90.0, keptA = 1, bpmZ = 90.0, bpmA = 90.0)))
        // What is known of their genre still counts.
        assertTrue(DjRhythm.brief(club, DjGenreTable.Kind("salsa", "tropical"), club, nobody))
    }

    @Test
    fun `what was heard of a song is kept, and an older reading is heard again`() {
        val f = DjTrackFactsStore.Facts(takeA = 40_000L, takesA = figure(house, 2.0), leavesZ = figure(byHand, 2.0), latinA = 0.125, latinZ = 0.5)
        val line = DjTrackFactsStore.encode(mapOf("a" to f))
        assertEquals(f, DjTrackFactsStore.decode(line)["a"])
        val old = DjTrackFactsStore.decode(line.replace("pv=${DjTrackFactsStore.PRO_VERSION}", "pv=4")).getValue("a")
        assertEquals(DjTrackFactsStore.Facts(), old)
    }

    /** Straight from 11 kHz, the model is given what it would be from the sound at the rate it was taught with. */
    @Test
    fun `the ear for tropical music hears a sound at 11 kHz as the one it was taught with`() {
        fun sound(hz: Double) = DoubleArray((11 * hz).toInt()) { i -> (1..30).sumOf { 0.02 * sin(2 * PI * 170.0 * it * i / hz + it * it) } }
        val mine = DjTropicalEar.Front(rate).mel(sound(rate).let { s -> ShortArray(s.size) { (s[it] * 32_768).toInt().toShort() } }, 0)
        val whole = sound(32_000.0).let { s -> SoundFrontend.EfficientAt.mel(FloatArray(320_000) { s[it].toFloat() }) }
        val frames = 1_000
        // Up to 5 kHz, on average over a second: the windows do not fall on the same places.
        for (band in 0 until 100) {
            fun mean(mel: FloatArray) = (400 until 500).sumOf { mel[band * frames + it].toDouble() } / 100
            assertTrue("$band: ${mean(mine)} ${mean(whole)}", abs(mean(mine) - mean(whole)) < 0.1)
        }
    }
}
