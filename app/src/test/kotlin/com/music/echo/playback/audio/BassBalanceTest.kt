package iad1tya.echo.music.playback.audio

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 2347: a song short of bass is balanced by lowering the rest; a full one, and one with no bass at all, are not touched. */
class BassBalanceTest {

    private val rate = 48_000

    /** An 80 Hz bass and a 1 kHz body, [bassDb] apart, stereo. */
    private fun song(bassDb: Double, seconds: Int = 50, level: Double = 0.2): DoubleArray {
        val bass = level * Math.pow(10.0, bassDb / 20)
        return DoubleArray(seconds * rate * 2) {
            val t = (it / 2).toDouble() / rate
            bass * sin(2 * PI * 80 * t) + level * sin(2 * PI * 1_000 * t)
        }
    }

    private fun run(b: BassBalance, x: DoubleArray, on: Boolean = true): DoubleArray {
        val y = DoubleArray(x.size)
        val block = 2_048
        for (at in 0 until x.size - block + 1 step block) {
            val part = x.copyOfRange(at, at + block)
            b.process(part, block / 2, on)
            part.copyInto(y, at)
        }
        return y
    }

    /** Change of the tone at [hz] between [x] and [y], over the last second but one, in dB. */
    private fun change(x: DoubleArray, y: DoubleArray, hz: Double): Double {
        fun level(s: DoubleArray): Double {
            var a = 0.0
            var b = 0.0
            val from = s.size / 2 - 2 * rate
            for (i in from until from + rate) {
                a += s[2 * i] * sin(2 * PI * hz * i / rate)
                b += s[2 * i] * kotlin.math.cos(2 * PI * hz * i / rate)
            }
            return 10 * log10(a * a + b * b)
        }
        return level(y) - level(x)
    }

    @Test
    fun `a full song is left exactly as it was`() {
        val b = BassBalance(rate, 2)
        val x = song(6.0)
        val y = run(b, x)
        assertEquals(0.0, b.thin, 0.0)
        val whole = x.size / 2_048 * 2_048
        assertTrue((0 until whole).all { x[it] == y[it] })
    }

    @Test
    fun `a thin song keeps its bass and lowers the rest, so nothing gets louder`() {
        val b = BassBalance(rate, 2)
        val x = song(-6.0)
        val y = run(b, x)
        assertEquals(1.0, b.thin, 0.03)
        assertTrue("bass ${change(x, y, 80.0)}", abs(change(x, y, 80.0)) < 0.5)
        assertEquals(-BassBalance.TILT_MAX_DB, change(x, y, 1_000.0), 0.15)
    }

    @Test
    fun `a voice with no bass behind it is not touched`() {
        val b = BassBalance(rate, 2)
        run(b, song(-40.0))
        assertEquals(0.0, b.thin, 1e-9)
    }

    @Test
    fun `it settles over seconds, never in a jump`() {
        val b = BassBalance(rate, 2)
        val x = song(-6.0, seconds = 30)
        var last = 0.0
        var largest = 0.0
        for (at in 0 until x.size - 2_048 step 2_048) {
            b.process(x.copyOfRange(at, at + 2_048), 1_024, true)
            largest = maxOf(largest, abs(b.thin - last))
            last = b.thin
        }
        assertTrue("$largest", largest < 0.003)
    }

    @Test
    fun `the arrangement does not move it, only the song does`() {
        // A long intro without bass, the drop, a breakdown, the drop again: a full song all the way.
        for (intro in listOf(-40.0, -14.0)) {
            val b = BassBalance(rate, 2)
            for ((db, seconds) in listOf(intro to 9, 7.0 to 20, -30.0 to 30, -8.0 to 30, 7.0 to 20)) {
                run(b, song(db, seconds))
                assertEquals("$intro $db", 0.0, b.thin, 0.0)
            }
        }
    }

    @Test
    fun `one full passage lets go of it for good`() {
        val b = BassBalance(rate, 2)
        run(b, song(-8.0, 40))
        assertTrue(b.thin > 0.9)
        run(b, song(7.0, 60))
        assertTrue("${b.thin}", b.thin < 0.01)
        run(b, song(-8.0, 40))
        assertTrue("${b.thin}", b.thin < 0.01)
    }

    @Test
    fun `a new song starts without it`() {
        val b = BassBalance(rate, 2)
        run(b, song(-6.0))
        b.newSong()
        run(b, song(6.0, 3))
        assertTrue("${b.thin}", b.thin < 0.01)
    }

    @Test
    fun `a clipped master never comes out past its own peak`() {
        val x = song(3.0, 50, level = 1.2).let { s -> DoubleArray(s.size) { s[it].coerceIn(-0.99, 0.99) } }
        val b = BassBalance(rate, 2)
        val y = run(b, x)
        assertTrue("engaged ${b.thin}", b.thin > 0.02)
        assertTrue("${y.maxOf { abs(it) }}", y.maxOf { abs(it) } <= 0.9901)
    }

    @Test
    fun `the treble lift is smaller on a thin song`() {
        val rnd = Random(4)
        val x = DoubleArray(rate * 2 * 8) { rnd.nextGaussian() * 0.05 }
        val full = TrebleAir(rate, 2)
        val thin = TrebleAir(rate, 2)
        for (at in 0 until x.size - 2_048 step 2_048) {
            full.process(x.copyOfRange(at, at + 2_048), 1_024, true, 0.0)
            thin.process(x.copyOfRange(at, at + 2_048), 1_024, true, 1.0)
        }
        assertTrue("${full.liftDb} ${thin.liftDb}", thin.liftDb < full.liftDb * 0.6 && thin.liftDb > 0.3)
    }
}
