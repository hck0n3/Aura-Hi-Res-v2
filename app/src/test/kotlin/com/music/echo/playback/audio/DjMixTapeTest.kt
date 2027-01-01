package iad1tya.echo.music.playback.audio

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Row 2404: the last mix is kept as it was heard: each song at its moment and its volume, and only if there was a mix. */
class DjMixTapeTest {
    @get:Rule val folder = TemporaryFolder()

    private val ms = 1_000_000L
    @Volatile private var now = 0L
    private val worker = Executors.newSingleThreadScheduledExecutor()
    private val kept by lazy { File(folder.root, "logs/mix.wav") }
    private val tape by lazy { DjMixTape(File(folder.root, "raw"), kept, { now }, worker) }

    private fun settle() = worker.submit {}.get(20, TimeUnit.SECONDS)

    /** A click of 1 ms every half second of the song, which is [rate] frames a second long. */
    private fun clicks(rate: Int, fromMs: Int, lastsMs: Int, isFloat: Boolean = false, channels: Int = 2): ByteBuffer {
        val n = rate * lastsMs / 1000
        val b = ByteBuffer.allocateDirect(n * channels * if (isFloat) 4 else 2).order(ByteOrder.nativeOrder())
        for (i in 0 until n) {
            val at = (i + rate.toLong() * fromMs / 1000) % (rate / 2)
            val v = if (at < rate / 1000) 0.5f else 0f
            repeat(channels) { if (isFloat) b.putFloat(v) else b.putShort((v * 32767).toInt().toShort()) }
        }
        b.flip()
        return b
    }

    /** Two songs of a mix of 12 s; the second begins to sound at 3 s, and its clicks fall [lateMs] after those of the first. */
    private fun mix(rateA: Int = 44_100, rateB: Int = 48_000, lateMs: Long = 0L, floatB: Boolean = false, volumeB: Float = 1f) {
        now = 100 * ms
        tape.start()
        val t = tape.current()!!
        val a = tape.song(t, rateA, 2, false, rateA * 10L, 1f) // kept from 10 s of the track on
        var b: DjMixTape.Feed? = null
        tape.mixing()
        for (k in 0 until 1_200) {
            now = (100L + 10 * k) * ms
            if (k % 10 == 0) clicks(rateA, 10_000 + k * 10, 100).let { a.wrote(it, 0, it.limit()) }
            // 100 ms are heard after they are written; the clock reads a little off each time
            a.song.heard(now + (k % 7 - 3) * ms / 2, (rateA * (10_000L + 10 * k - 100) / 1000))
            if (k >= 300) {
                val f = b ?: tape.song(t, rateB, 2, floatB, 0L, volumeB).also { b = it }
                if (k % 10 == 0) clicks(rateB, (k - 300) * 10, 100, floatB).let { f.wrote(it, 0, it.limit()) }
                f.song.heard(now + (k % 5 - 2) * ms / 2, rateB * maxOf(0L, 10L * (k - 300) - 100 - lateMs) / 1000)
            }
        }
        settle()
    }

    private fun end() {
        now += 10 * ms
        tape.start() // the next one being made ready saves the one that was going on
        settle()
    }

    private fun sound(): FloatArray {
        val b = ByteBuffer.wrap(kept.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(44_100, b.getInt(24))
        assertEquals(kept.length() - 44, b.getInt(40).toLong())
        return FloatArray(((kept.length() - 44) / 4).toInt()) { b.getShort(44 + 4 * it) / 32767f }
    }

    /** Where the clicks are, in ms. */
    private fun clicksOf(s: FloatArray, over: Float = 0.2f): List<Double> {
        val at = ArrayList<Double>()
        for (i in 1 until s.size) if (abs(s[i]) > over && (at.isEmpty() || i / 44.1 - at.last() > 20)) at += i / 44.1
        return at
    }

    @Test
    fun `two songs whose beats fell together are kept together`() {
        mix()
        end()
        val s = sound()
        assertEquals(12.0, s.size / 44_100.0, 0.3)
        val at = clicksOf(s)
        at.zipWithNext { a, b -> assertEquals(500.0, b - a, 2.0) }
        assertEquals("only the old song before the new one", 0.5f, s.take(44_100 * 2).max(), 0.02f)
        assertTrue("both at once", s.drop(44_100 * 5).max() > 0.95f)
    }

    @Test
    fun `beats that fell apart are kept apart, as much as they were`() {
        mix(lateMs = 70)
        end()
        val late = clicksOf(sound()).filter { it > 5_000 }.zipWithNext { a, b -> b - a }.filter { it < 250 }
        assertTrue(late.size > 8)
        late.forEach { assertEquals(70.0, it, 2.5) }
    }

    @Test
    fun `a song in float at 96 kHz is as loud and as long, at the volume it had`() {
        mix(rateB = 96_000, floatB = true, volumeB = 0.5f)
        end()
        val s = sound().drop(44_100 * 5)
        assertEquals(0.75f, s.max(), 0.04f)
    }

    @Test
    fun `a change of volume is heard when it was made`() {
        now = 0L
        tape.start()
        tape.mixing()
        val rate = 44_100
        val f = tape.song(tape.current()!!, rate, 2, false, 0L, 1f)
        val tone = ByteBuffer.allocateDirect(rate * 4 * 4).order(ByteOrder.nativeOrder())
        for (i in 0 until rate * 4) repeat(2) { tone.putShort((16_000 * sin(i * 0.06)).toInt().toShort()) }
        f.wrote(tone, 0, tone.capacity())
        for (k in 0..400) {
            now = 10L * k * ms
            f.song.heard(now, rate * 10L * k / 1000)
            if (k == 200) f.song.volume(now, 0.25f)
        }
        end()
        val s = sound()
        fun peak(fromMs: Int, toMs: Int) = (fromMs * 441 / 10 until toMs * 441 / 10).maxOf { abs(s[it]) }
        assertEquals(0.488f, peak(1_500, 1_990), 0.01f)
        assertEquals(0.122f, peak(2_030, 3_000), 0.01f)
    }

    @Test
    fun `a pause and a first reading that was wrong move nothing that was heard`() {
        val rate = 48_000
        val at = ArrayList<LongArray>()
        for (k in 0 until 20) at += longArrayOf(k * 10 * ms, rate * 10L * k / 1000) // as if nothing came between
        for (k in 20 until 200) at += longArrayOf(k * 10 * ms, rate * (10L * k - 90) / 1000) // it sounds 90 ms later
        for (k in 200 until 300) at += longArrayOf(k * 10 * ms, rate * 1_910L / 1000) // paused for a second
        for (k in 300 until 500) at += longArrayOf(k * 10 * ms, rate * (10L * k - 1_090) / 1000)
        val runs = DjTapeMix.runs(at, rate)
        assertTrue("first readings: ${runs.map { it.offsetNs / ms }}", runs.any { abs(it.offsetNs / ms - 90) < 1 })
        assertEquals(1_090.0, runs.last().offsetNs / ms, 1.0)
        assertEquals(1.91, runs.last().frame / rate.toDouble(), 0.05)
    }

    @Test
    fun `a change undone before it was mixed leaves the last mix as it was, and what was let go unheard is not in it`() {
        mix()
        end()
        val before = kept.readBytes()
        val rate = 44_100
        fun play(lastsMs: Int, feed: DjMixTape.Feed, from: Long) {
            clicks(rate, 0, lastsMs).let { feed.wrote(it, 0, it.limit()) }
            for (k in 0..100) {
                now = from + 10L * k * ms
                feed.song.heard(now, rate * 10L * k / 1000)
            }
        }
        play(1_000, tape.song(tape.current()!!, rate, 2, false, 0L, 1f), now)
        tape.over()
        settle()
        assertEquals(null, tape.current())
        assertTrue(before.contentEquals(kept.readBytes()))

        tape.start()
        tape.mixing()
        val feed = tape.song(tape.current()!!, rate, 2, false, 0L, 1f)
        play(3_000, feed, now) // three seconds given, one heard
        feed.song.cut(now)
        now += 2_000 * ms
        end()
        assertEquals(0f, sound().drop(rate + 50).max(), 0f)
        assertEquals("nothing is left behind", 0, File(folder.root, "raw").listFiles().orEmpty().size)
    }

    @Test
    fun `no mix, nothing kept, and what was taken is thrown away`() {
        now = 0L
        tape.start()
        tape.song(tape.current()!!, 44_100, 2, false, 0L, 1f).let { f -> clicks(44_100, 0, 500).let { f.wrote(it, 0, it.limit()) } }
        settle()
        tape.start()
        settle()
        assertFalse(kept.exists())
        now += 300_000 * ms
        assertEquals("a pause of minutes is no mix", null, tape.current())
        settle()
        assertTrue(File(folder.root, "raw").listFiles().orEmpty().isEmpty())
    }

    @Test
    fun `the app keeps it only where DJ Pro is offered, around each mix, and shares it with the log`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        fun code(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
        assertTrue(code("playback/DjTapeEngine.kt").contains("if (!DJ_PRO_OFFERED) {"))
        assertTrue(code("playback/MusicService.kt").contains("tapeOutput?.let { setAudioOutputProvider(it) }"))
        val fade = code("playback/CrossfadeEngine.kt")
        listOf("djTape?.start()", "if (djOn && !outHeld) djTape?.mixing()", "if (djOn) djTape?.mixing()", "djTape?.discard()", "djTape?.over()").forEach { assertTrue(it, fade.contains(it)) }
        assertTrue(code("playback/ManualCrossfadeEngine.kt").contains("djTape?.start()"))
        val logs = code("ui/screens/settings/LogsScreen.kt")
        assertEquals("shared and saved", 2, logs.split("lastDjMix(context)").size - 1)
    }
}
