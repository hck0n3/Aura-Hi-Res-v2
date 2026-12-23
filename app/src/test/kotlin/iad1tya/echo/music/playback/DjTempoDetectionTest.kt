package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjAudioProbe
import iad1tya.echo.music.playback.audio.DjBeatAnalysis
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2101 (owner 2026-12-22, «verifica los efectos de las transiciones DJ»): his beta12 log had no steady tempo in 24 of
 * 58 readings, and readings of the same song that disagreed (86 against 129). The detector read a syncopated bass line at 3/4 or
 * 2/3 of its beat and lost hits played a few ms off the grid; the mix used only the reading of the song's end, almost never known
 * at the transition. Synthetic bars, measured the way the app does (the probe, then the analysis).
 */
class DjTempoDetectionTest {
    private val rate = 44_100

    private enum class Hit { KICK, SNARE, BASS }

    /** Bars of [hits] (beat within the bar, amplitude, kind) at [bpm]; each hit [jitterMs] off the grid at random. */
    private fun track(bpm: (Double) -> Double, hits: List<Triple<Double, Double, Hit>>, jitterMs: Double = 0.0, seed: Long = 1): DoubleArray {
        val seconds = 32.0
        val n = (seconds * rate).toInt()
        val out = DoubleArray(n)
        val rnd = Random(seed)
        for (i in 0 until n) out[i] = 0.01 * (rnd.nextDouble() * 2 - 1)
        var t = 0.3
        while (t < seconds) {
            for ((beat, amp, kind) in hits) {
                val start = ((t + beat * 60.0 / bpm(t) + rnd.nextGaussian() * jitterMs / 1000) * rate).toInt()
                if (start < 0) continue
                val len = (rate * if (kind == Hit.BASS) 0.4 else 0.2).toInt()
                for (j in 0 until len) {
                    if (start + j >= n) break
                    val s = j.toDouble() / rate
                    out[start + j] += when (kind) {
                        Hit.KICK -> amp * exp(-s / 0.05) * sin(2 * PI * 55 * s)
                        Hit.SNARE -> amp * exp(-s / 0.03) * (rnd.nextDouble() * 2 - 1)
                        Hit.BASS -> amp * min(1.0, s / 0.01) * exp(-s / 0.3) * sin(2 * PI * 73 * s)
                    }
                }
            }
            t += 4 * 60.0 / bpm(t)
        }
        return out
    }

    private fun tempo(samples: DoubleArray): Double? {
        val probe = DjAudioProbe()
        probe.arm(DjAudioProbe.Mode.INTRO, withBeats = true)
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
        val r = probe.result!!
        return DjBeatAnalysis.analyse(r.bassDb!!, hopMs = r.hopMs)?.bpm
    }

    private val fourOnTheFloor = listOf(
        Triple(0.0, 0.6, Hit.KICK), Triple(1.0, 0.3, Hit.KICK), Triple(2.0, 0.3, Hit.KICK), Triple(3.0, 0.3, Hit.KICK),
        Triple(1.0, 0.3, Hit.SNARE), Triple(3.0, 0.3, Hit.SNARE),
    )

    /** Reggaeton: a kick on every beat, the snare and the bass on the dembow's 3+3+2. */
    private val dembow = listOf(0.0, 1.0, 2.0, 3.0).map { Triple(it, 0.5, Hit.KICK) } +
        listOf(0.75, 1.5, 2.75, 3.5).map { Triple(it, 0.4, Hit.SNARE) } +
        listOf(0.0, 0.75, 1.5, 2.0, 2.75, 3.5).map { Triple(it, 0.3, Hit.BASS) }

    /** A tumbao-like bass on the «and» of two and four, a light kick, a backbeat. */
    private val latin = listOf(0.0, 1.5, 2.0, 3.5).map { Triple(it, 0.3, Hit.BASS) } +
        listOf(Triple(0.0, 0.15, Hit.KICK), Triple(2.0, 0.15, Hit.KICK), Triple(1.0, 0.2, Hit.SNARE), Triple(3.0, 0.2, Hit.SNARE))

    @Test
    fun `a syncopated bass line is read on its beat, not at three quarters or two thirds of it`() {
        // Before row 2101: 120, 133.3, 128 and 85.3 BPM.
        for ((bpm, pattern) in listOf(90.0 to dembow, 100.0 to dembow, 96.0 to dembow, 128.0 to latin)) {
            val got = tempo(track({ bpm }, pattern))
            assertNotNull("$bpm", got)
            assertEquals("$bpm", bpm, got!!, bpm * 0.002)
        }
        for (seed in 1L..3L) {
            val got = tempo(track({ 92.0 }, dembow, jitterMs = 8.0, seed = seed))
            assertEquals("seed $seed", 92.0, got ?: 0.0, 92.0 * 0.002)
        }
    }

    @Test
    fun `hits played a few ms off the grid still give the tempo, a drifting one still gives none`() {
        // Before row 2101: no tempo (the two halves seemed to drift).
        assertEquals(100.0, tempo(track({ 100.0 }, fourOnTheFloor, jitterMs = 15.0, seed = 1)) ?: 0.0, 0.2)
        assertEquals(100.0, tempo(track({ 100.0 }, latin, jitterMs = 8.0, seed = 1)) ?: 0.0, 0.2)
        for (seed in 1L..4L) assertNull("seed $seed", tempo(track({ t -> 100.0 * (1 + 0.02 * t / 32) }, fourOnTheFloor, seed = seed)))
    }

    @Test
    fun `a fast steady kick reads on its beat or at half of it, as before row 2101`() {
        // Review: the bar-aware pick must not move a fast tempo. Measured before and after row 2101: the same readings.
        val kick = listOf(0.0, 1.0, 2.0, 3.0).map { Triple(it, 0.3, Hit.KICK) }
        for ((bpm, expected) in listOf(140.0 to 140.0, 150.0 to 75.0, 155.0 to 155.0, 170.0 to 170.0, 174.0 to 87.0)) {
            assertEquals("$bpm", expected, tempo(track({ bpm }, kick)) ?: 0.0, expected * 0.002)
        }
    }

    @Test
    fun `a no-tempo reading of the older analysis is measured again, a tempo is kept`() {
        val old = "a\tdur=1\tbpmA=0.0000\tbpmZ=0.0000\nb\tdur=1\tbpmA=96.0000\tbpmZ=0.0000\nc\tdur=1\tbpmA=-1\tbpmZ=120.5000"
        val read = DjTrackFactsStore.decode(old)
        assertEquals(-1.0, read.getValue("a").bpmA, 0.0)
        assertEquals(-1.0, read.getValue("a").bpmZ, 0.0)
        assertEquals(96.0, read.getValue("b").bpmA, 0.0)
        assertEquals(-1.0, read.getValue("b").bpmZ, 0.0)
        assertEquals(120.5, read.getValue("c").bpmZ, 0.0)
        // Review: two older readings that clash (a 3/4 or 2/3 misread) are both measured again; a double tempo is the same beat.
        val clash = DjTrackFactsStore.decode("e\tbpmA=86.0000\tbeatA=412\tbarA=1\tbpmZ=128.9800\tbeatZ=900\nf\tbpmA=90.0000\tbpmZ=180.0200\ng\tbpmA=105.0000\tbpmZ=106.0000")
        assertEquals(DjTrackFactsStore.Facts(), clash.getValue("e"))
        assertEquals(180.02, clash.getValue("f").bpmZ, 0.0)
        assertEquals(105.0, clash.getValue("g").bpmA, 0.0)
        // Measured by this analysis: a «no steady beat» stays, so a song is measured again only once.
        val now = mapOf("d" to DjTrackFactsStore.Facts(bpmA = 0.0, bpmZ = 0.0))
        val line = DjTrackFactsStore.encode(now)
        assertTrue(line, line.endsWith("\tbv=${DjTrackFactsStore.BEAT_VERSION}"))
        assertEquals(now, DjTrackFactsStore.decode(line))
    }

    @Test
    fun `the echo uses the song's other reading when the near one is unknown, the pair does not`() {
        assertEquals(128.0, DjMixPlanning.steadyTempo(128.0, 90.0), 0.0)
        assertEquals(90.0, DjMixPlanning.steadyTempo(-1.0, 90.0), 0.0)
        assertEquals(90.0, DjMixPlanning.steadyTempo(0.0, 90.0), 0.0)
        assertEquals(0.0, DjMixPlanning.steadyTempo(null, -1.0), 0.0)
        assertEquals(0.0, DjMixPlanning.steadyTempo(0.0, null), 0.0)

        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val dj = File(root, "app/src/main/kotlin/com/music/echo/playback/DjMixEngine.kt").readText()
        // Review: the pair keeps the near readings, so an unknown pair stays unknown (the styles keep their spread).
        assertEquals(2, Regex("""bpmOut = outFacts\?\.bpmZ, // row 2101 review""").findAll(dj).count())
        assertEquals(2, Regex("""bpmIn = inId\?\.let \{ djMix\.facts\[it] }\?\.bpmA,""").findAll(dj).count())
        assertEquals(2, Regex("""val outBpm = DjMixPlanning\.steadyTempo\(outFacts\?\.bpmZ, outFacts\?\.bpmA\)\.toFloat\(\) // row 2101""").findAll(dj).count())
        for (start in listOf("internal fun MusicService.djMixOnFadeStart(", "internal fun MusicService.djMixManualFadePlan(")) {
            val body = dj.substringAfter(start).substringBefore("\n}\n")
            assertTrue(start, body.indexOf("val outBpm = ") in 0 until body.indexOf("val flavor = djMix.styles.flavorFor("))
        }
        // The beat grid still needs the reading of the end it places (row 1474).
        assertTrue(dj.contains("if (out.bpmZ <= 0.0 || out.beatZ < 0L || inc.bpmA <= 0.0 || inc.beatA < 0L) return delayMs"))
    }
}
