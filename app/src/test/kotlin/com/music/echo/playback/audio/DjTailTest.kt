package iad1tya.echo.music.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import iad1tya.echo.music.playback.DjMixPlanning
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 2317 (owner 2026-12-27: «no quiero que las transiciones se corten de golpe, las quiero lo más pro posible»): the four
 * effects chosen from the second sample go away little by little, leave their echo or their hall, and last longer.
 */
@Suppress("DEPRECATION")
class DjTailTest {

    private val rate = 48_000
    private val fadeMs = 8_000L
    private val frames = (fadeMs * rate / 1_000L).toInt()
    private val shares = 80 // 100 ms each

    private fun tone(hz: Double, i: Int) = 0.5f * sin(2.0 * PI * hz * i / rate).toFloat()

    /** What is heard of the leaving song: a tone through the filter and [style], with the volume of its mix. */
    private fun heard(style: DjOutStyle, hz: Double = 250.0, volume: Boolean = true, speed: Float = 1f): Array<FloatArray> {
        val fx = DjOutFx(style, rate, 2, fadeMs, leadMs = 0L, beatMs = 500.0, speed = speed)
        val shape = DjMixShape.of(style, fadeMs)!!
        return Array(2) { FloatArray((frames * speed).toInt()) }.also { out ->
            for (i in out[0].indices) {
                val v = if (volume) shape.outGain(i / (frames * speed)) else 1f
                for (c in 0..1) out[c][i] = v * fx.process(c, tone(hz, i))
            }
        }
    }

    private fun levels(a: FloatArray) = List(shares) { k ->
        val part = a.size / shares
        var sum = 0.0
        for (i in k * part until (k + 1) * part) sum += a[i] * a[i].toDouble()
        20f * log10(sqrt(sum / part).toFloat().coerceAtLeast(1e-4f))
    }

    /** Row 2360: two channels, [l] and [r], through [style] alone; the level of each tenth of the mix in the left ear, the right one and the middle. */
    private fun sides(style: DjOutStyle, l: (Int) -> Float, r: (Int) -> Float, r8: Int = rate): List<List<Double>> {
        val fx = DjOutFx(style, r8, 2, fadeMs, leadMs = 0L, beatMs = 500.0)
        val part = (fadeMs * r8 / 10_000L).toInt()
        return List(10) { k ->
            val sum = DoubleArray(3)
            for (i in k * part until (k + 1) * part) {
                val a = fx.process(0, l(i)).toDouble()
                val b = fx.process(1, r(i)).toDouble()
                sum[0] += a * a; sum[1] += b * b; sum[2] += (a + b) * (a + b) / 4
            }
            sum.map { 10 * log10((it / part).coerceAtLeast(1e-9)) }
        }
    }

    @Test
    fun `row 2360 - the curtain opens to both sides, leaves the middle to the new song and is as loud`() {
        val noise = kotlin.random.Random(5)
        var now = 0f
        val out = sides(DjOutStyle.CURTAIN, { (noise.nextFloat() - 0.5f).also { v -> now = v } }, { now })
        assertEquals("the song itself at first", out[1][0], out[1][2], 0.01)
        for (k in 6..9) {
            assertTrue("the middle is free at $k: ${out[k]}", out[k][2] < out[1][2] - 8) // only of its hall
            for (ear in 0..1) assertEquals("as loud in each ear at $k", out[1][ear], out[k][ear], 2.5)
        }
        // What was only at the sides grows by 6 dB.
        val apart = sides(DjOutStyle.CURTAIN, { tone(1_000.0, it) }, { -tone(1_000.0, it) })
        assertEquals(20 * log10(2.0), apart[8][0] - apart[1][0], 0.1)
    }

    @Test
    fun `row 2360 - neither clicks when it starts on a loud song that is already filtered`() {
        for (style in listOf(DjOutStyle.CURTAIN, DjOutStyle.WAVE)) for (r8 in listOf(44_100, 192_000)) {
            val fx = DjOutFx(style, r8, 2, fadeMs, leadMs = 0L, beatMs = 500.0)
            for (i in 0 until r8 / 10) {
                assertEquals("$style left at $i", 0.5f, fx.process(0, 0.5f), 0.01f)
                assertEquals("$style right at $i", -0.3f, fx.process(1, -0.3f), 0.01f)
            }
        }
    }

    @Test
    fun `row 2360 - the wave follows the level of the song, moves from side to side and goes back`() {
        fun wave(gain: Float, r8: Int = rate): List<List<Double>> {
            val a = kotlin.random.Random(5)
            val b = kotlin.random.Random(6)
            return sides(DjOutStyle.WAVE, { gain * (a.nextFloat() - 0.5f) }, { gain * (b.nextFloat() - 0.5f) }, r8)
        }
        val loud = wave(0.8f)
        val soft = wave(0.08f)
        for (k in 1..8) assertEquals("at $k", 20.0, loud[k][0] - soft[k][0], 0.5)
        assertTrue("row 2362: at its top it is heard, well under the song: $loud", maxOf(loud[6][0], loud[6][1]) in loud[1][0] - 15..loud[1][0] - 6)
        assertTrue("it goes back: $loud", loud[9].max() < loud[6].max() - 6)
        val sea = DjWave(rate, 2) // row 2364: under what is left of the song, its side is only heard in the sea itself
        val heard = Array(2) { DoubleArray(10) }
        for (i in 0 until 10 * rate) {
            sea.frame(i / (10f * rate))
            for (c in 0..1) heard[c][i / rate] += sea.sea(c, 0.4f).toDouble().let { it * it }
        }
        val moves = (3..8).map { 10 * kotlin.math.log10(heard[0][it] / heard[1][it]) }
        assertTrue("it moves: $moves", moves.max() > 1 && moves.min() < -1)
        assertEquals("nothing of it for a silent song", -90.0, wave(0f)[6][0], 0.1)
    }

    @Test
    fun `none of them is cut and none clicks`() {
        for (style in DjTail.STYLES) for (speed in listOf(1f, 1.06f)) {
            val out = heard(style, speed = speed)
            for (c in 0..1) {
                val db = levels(out[c])
                val start = db.first()
                assertTrue("$style ends gone: ${db.last()}", db.last() < -45f)
                // The last thing heard is far under the song, not the song itself.
                val last = db.indexOfLast { it > -50f }
                assertTrue("$style stops at $last while at ${db[last]}", db[last] < start - 18f)
                if (style != DjOutStyle.WAVE) for (k in 1..last) assertTrue("$style falls ${db[k - 1]} to ${db[k]} at $k", db[k - 1] < start - 24f || db[k] > db[k - 1] - 14f)
                var step = 0f
                for (i in 1 until out[c].size) step = maxOf(step, abs(out[c][i] - out[c][i - 1]))
                if (style != DjOutStyle.WAVE) assertTrue("$style clicks: $step", step < 0.04f) // the sea is noise; the tone itself moves 0.016
            }
        }
    }

    @Test
    fun `row 2365 - the curtain and the wave fade little by little to the end`() {
        for (style in listOf(DjOutStyle.CURTAIN, DjOutStyle.WAVE)) {
            val noise = kotlin.random.Random(5)
            val shape = DjMixShape.of(style, fadeMs)!!
            var now = 0f
            var i = 0
            val fx = DjOutFx(style, rate, 2, fadeMs, leadMs = 0L, beatMs = 500.0)
            val db = List(20) {
                var sum = 0.0
                repeat(frames / 20) {
                    now += 0.15f * (noise.nextFloat() - 0.5f - now) // no brighter than a song: the wave darkens it
                    for (c in 0..1) sum += (shape.outGain(i / frames.toFloat()) * fx.process(c, now)).toDouble().let { it * it }
                    i++
                }
                10 * log10((sum / (frames / 20)).coerceAtLeast(1e-9))
            }
            val heard = db.map { it - db[0] }
            for (k in 1..19) assertTrue("$style falls at once at $k: $heard", maxOf(heard[k - 1], -25.0) - maxOf(heard[k], -25.0) < 9)
            assertTrue("$style is still there near the end: $heard", heard[17] > -22 && heard[19] < -25)
        }
    }

    @Test
    fun `the brakes are not too long and leave something behind`() {
        assertEquals("row 2359: less than a quarter of the mix", 1_760f, DjTail.LONG_BRAKE_LENGTH * fadeMs, 1f)
        for (style in listOf(DjOutStyle.BRAKE_ECHO, DjOutStyle.DECKS)) {
            val out = heard(style, volume = false)[0]
            val end = if (style == DjOutStyle.BRAKE_ECHO) DjTail.LONG_BRAKE_AT + DjTail.LONG_BRAKE_LENGTH else DjTail.DECK_BRAKE_AT + DjTail.DECK_BRAKE_LENGTH
            val db = levels(out)
            assertTrue("$style after the stop ${db[(end * shares).toInt() + 1]}", db[(end * shares).toInt() + 1] > -45f)
        }
    }

    @Test
    fun `the tape goes from one ear to the other, each time further away`() {
        val out = heard(DjOutStyle.TAPE_ECHO, hz = 600.0, volume = false)
        val left = levels(out[0])
        val right = levels(out[1])
        val from = ((DjTail.TAPE_AT + 0.24f) * shares).toInt()
        val sides = (from until shares - 5).map { left[it] - right[it] }
        assertTrue("sides $sides", sides.max() > 2f && sides.min() < -2f)
        assertTrue("dies away", left[from] > left[shares - 3] + 10f)
    }

    @Test
    fun `the hall is as loud as what goes in and stays bounded`() {
        for (r in listOf(44_100, 48_000, 96_000)) {
            val hall = DjHall(r, 2)
            val noise = kotlin.random.Random(3)
            var sent = 0.0
            var back = 0.0
            for (i in 0 until 6 * r) for (c in 0..1) {
                val x = noise.nextFloat() - 0.5f
                val y = hall.process(c, x)
                if (i > 4 * r) { sent += x * x; back += y * y }
            }
            assertEquals("$r Hz", 0.0, 10 * log10(back / sent), 2.5)
        }
    }

    /** A click every [beat] frames over a quiet tone. */
    private fun song(beat: Int, i: Int): Float {
        val t = i % beat
        return 0.1f * sin(2.0 * PI * 220.0 * i / rate).toFloat() + if (t < 2_000) (1f - t / 2_000f) * 0.5f * sin(2.0 * PI * 900.0 * t / rate).toFloat() else 0f
    }

    @Test
    fun `the new turntable starts from a stop and lands on the song itself, on its beat`() {
        for ((beat, told) in listOf(24_000 to 500.0, 24_000 to 0.0, 21_600 to 0.0, 28_800 to 600.0)) {
            val spin = DjSpinUp(rate, 2, fadeMs, atMs = 540L, beatMs = told)
            val lead = 540 * rate / 1_000
            val out = FloatArray(frames)
            for (i in 0 until frames) for (c in 0..1) spin.process(c, song(beat, i)).let { if (c == 0) out[i] = it }
            val start = (DjSpinUp.SPIN_AT * frames).toInt() - lead
            val end = start + (DjSpinUp.SPIN_LENGTH * frames).toInt()
            assertTrue("silent before", (0 until start).all { out[it] == 0f })
            val part = out.copyOfRange(start, end)
            assertTrue("$beat $told starts softly", part.take(rate / 50).all { abs(it) < 0.02f })
            var step = 0f
            for (i in 1 until frames) step = maxOf(step, abs(out[i] - out[i - 1]))
            assertTrue("clicks: $step", step < 0.08f)
            // At the hand-over its clicks fall where the song's do: within 15 ms of the same beat.
            val join = end until end + (0.15f * rate).toInt()
            var like = 0.0; var a = 0.0; var b = 0.0
            for (i in end - beat / 8 until join.last) {
                val x = envelope(out, i); val y = envelope(FloatArray(0), i, beat)
                like += x * y; a += x * x; b += y * y
            }
            assertTrue("$beat $told on the beat: ${like / sqrt(a * b)}", like / sqrt(a * b) > 0.8)
            for (i in join.last + 2 until frames) assertEquals("the song itself after", song(beat, i), out[i], 0f)
        }
    }

    @Test
    fun `row 2326 - a change by hand leaves time to hear the beat, and nothing of the new song before its turntable`() {
        for (beat in listOf(18_000, 21_600, 24_000, 28_800)) { // 160 to 100 BPM, not measured
            val ms = DjMixPlanning.MIN_MANUAL_MIX_MS.toLong()
            val spin = DjSpinUp(rate, 1, ms, atMs = 540L, beatMs = 0.0)
            val out = FloatArray((ms * rate / 1_000).toInt()) { spin.process(0, song(beat, it)) }
            val end = ((DjSpinUp.SPIN_AT + DjSpinUp.SPIN_LENGTH) * out.size).toInt() - 540 * rate / 1_000
            var like = 0.0; var a = 0.0; var b = 0.0
            for (i in end - beat / 8 until end + rate / 10) {
                val x = envelope(out, i); val y = envelope(FloatArray(0), i, beat)
                like += x * y; a += x * x; b += y * y
            }
            assertTrue("$beat on the beat: ${like / sqrt(a * b)}", like / sqrt(a * b) > 0.8)
        }
        val shape = DjMixShape.of(DjOutStyle.DECKS, 5_000L)!!
        assertEquals(0f, shape.inGain(DjSpinUp.SPIN_AT - 0.01f), 0f)
    }

    private fun envelope(a: FloatArray, i: Int, beat: Int = 0): Double {
        var m = 0f
        for (k in i - 60..i + 60 step 6) m = maxOf(m, abs(if (beat > 0) song(beat, k) else a[k]))
        return m.toDouble()
    }

    @Test
    fun `rows 2318 and 2364 - every mix lasts the same, in whole bars of the song that comes, less in a short song`() {
        fun ms(setting: Float, song: Long, inBpm: Double = 0.0, outBpm: Double = 0.0) =
            DjMixPlanning.mixMs(setting, song, inBpm, outBpm)
        assertEquals("no tempo known", 16_000f, ms(5_000f, 200_000L), 0f)
        assertEquals("eight bars at 120", 16_000f, ms(5_000f, 200_000L, inBpm = 120.0), 1f)
        assertEquals("six bars at 95", 15_157.9f, ms(5_000f, 200_000L, inBpm = 95.0, outBpm = 97.0), 1f)
        assertEquals("beats that cannot meet too", 15_157.9f, ms(5_000f, 200_000L, inBpm = 95.0, outBpm = 120.0), 1f)
        assertEquals("the leaving song's when the new one is not measured", 15_157.9f, ms(5_000f, 200_000L, outBpm = 95.0), 1f)
        assertEquals("nor does it stretch", true, java.io.File("src/main/kotlin/com/music/echo/playback/MusicService.kt").readText().contains("if (djMixActive()) 0L else CrossfadePlanning.stretchRoomMs"))
        assertEquals("the crossfade's own when it is longer", 18_000f, ms(18_000f, 200_000L, inBpm = 120.0), 0f)
        assertEquals("a short song", 11_250f, ms(5_000f, 90_000L, inBpm = 120.0), 0f)
        assertEquals("into a short song", 7_500f, DjMixPlanning.mixMs(5_000f, 200_000L, inBpm = 120.0, nextMs = 30_000L), 0f)
        assertEquals("an interlude", 5_000f, ms(5_000f, 40_000L), 0f)
        assertEquals("length not known yet", 16_000f, ms(5_000f, C.TIME_UNSET), 0f)
    }

    @Test
    fun `a hurried turntable gives way softly wherever it is`() {
        for (at in listOf(1, 3, 5)) { // seconds: still stopped, just starting, almost there
            val spin = DjSpinUp(rate, 1, fadeMs, atMs = 0L, beatMs = 500.0)
            val out = FloatArray(6 * rate) {
                if (it == at * rate) spin.letGo = true
                spin.process(0, tone(250.0, it))
            }
            var step = 0f
            for (i in 1 until out.size) step = maxOf(step, abs(out[i] - out[i - 1]))
            assertTrue("$at clicks: $step", step < 0.04f)
            for (i in at * rate + rate / 5 until out.size) assertEquals("the song", tone(250.0, i), out[i], 0f)
        }
    }

    @Test
    fun `a turntable started late or in one channel does not break`() {
        val late = DjSpinUp(rate, 1, 4_000L, atMs = 3_900L, beatMs = 500.0)
        var peak = 0f
        for (i in 0 until 4 * rate) peak = maxOf(peak, abs(late.process(0, song(24_000, i))))
        assertTrue("$peak", peak < 0.7f)
        assertTrue(late.matches(rate, 1) && !late.matches(rate, 2))
    }

    @Test
    fun `the filter plays them on each song and lets go of them`() {
        fun filter() = CrossfadeDjFilterAudioProcessor { true }.also {
            it.configure(AudioProcessor.AudioFormat(rate, 2, C.ENCODING_PCM_FLOAT))
            it.flush()
            it.sweep(CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS, CrossfadeDjSweep.LOW_PASS_START_HZ)
        }

        /** The level of a tone in each second. */
        fun play(dj: CrossfadeDjFilterAudioProcessor, seconds: Int): List<Float> = List(seconds) { s ->
            var sum = 0.0
            for (b in 0 until 10) {
                val n = rate / 10
                val buf = ByteBuffer.allocateDirect(n * 8).order(ByteOrder.nativeOrder())
                for (i in 0 until n) repeat(2) { buf.putFloat(tone(250.0, (s * 10 + b) * n + i)) }
                buf.flip()
                dj.queueInput(buf)
                val out = dj.output.order(ByteOrder.nativeOrder()).asFloatBuffer()
                assertEquals("as much out as in", n * 2, out.remaining())
                while (out.hasRemaining()) out.get().let { sum += it * it.toDouble() }
            }
            sqrt(sum / (rate * 2)).toFloat()
        }
        val old = filter().apply { outFx(DjOutStyle.DECKS, fadeMs, 0L, 0L, 500.0, Double.NaN, 0L, 1f, 375.0) }
        val gone = play(old, 8)
        assertTrue("$gone", gone[0] > 0.3f && gone[7] < 0.1f)
        val new = filter().apply { spinUp(fadeMs, 0L, 500.0, 1f) }
        val came = play(new, 8)
        assertTrue("$came", came[0] < 0.15f && came[7] > 0.3f) // the filter itself comes on in 100 ms, before the song is heard
        val left = filter().apply { spinUp(fadeMs, 0L, 500.0, 1f); stop() }
        assertTrue("a turntable let go is the song at once", play(left, 1)[0] > 0.3f)
    }
}
