package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjBeatAnalysis
import iad1tya.echo.music.playback.audio.DjEar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/** Row 2396: the beat of each song, heard right where they are mixed. */
class DjHearingTest {

    private val rate = 11_025

    /** [seconds] of a kick every [beatMs] of the song, whose first sample is at [fromMs] of it, in blocks as playback gives them. */
    private fun DjEar.play(fromMs: Double, seconds: Int, beatMs: Double) {
        val block = 441
        for (b in 0 until seconds * rate / block) {
            val pcm = ByteBuffer.allocateDirect(block * 4).order(ByteOrder.nativeOrder())
            for (i in 0 until block) {
                val t = fromMs / 1_000 + (b * block + i) / rate.toDouble()
                val x = (sin(t * 60.0 * 2 * PI) * exp(-(t % (beatMs / 1_000)) * 14.0) * 28_000.0).toInt().toShort()
                pcm.putShort(x)
                pcm.putShort(x)
            }
            pcm.flip()
            feed(pcm, isFloat = false, channels = 2, sampleRate = rate, atUs = (fromMs * 1_000).toLong() + b * block * 1_000_000L / rate)
        }
    }

    private fun DjEar.beat(): DjHeardBeat = last()!!.let { h ->
        DjHeardBeat.of(DjBeatAnalysis.atEdge(h.bassDb, h.hopMs, h.allDb, h.highDb, tail = true)!!, h.endMs - h.bassDb.size * h.hopMs, h.endMs)
    }

    @Test
    fun `a song left in the middle is left on its beat`() {
        val ear = DjEar()
        ear.play(fromMs = 91_234.0, seconds = 45, beatMs = 500.0)
        assertEquals(136_234.0, ear.last()!!.endMs, 50.0)
        val heard = ear.beat()
        assertEquals(500.0, heard.pulse.beatMs, 1.0)
        assertTrue("${heard.pulse.anchorMs}", abs(DjBeatPlanning.wrap(heard.pulse.anchorMs, 500.0)) < 20.0)
        assertTrue("near its end, not where it began to listen", heard.pulse.anchorMs > 134_000.0)
        assertTrue(heard.near(140_000.0))
        assertFalse(heard.near(20_000.0))
    }

    @Test
    fun `what was heard before a jump is forgotten, and a new speed is no jump`() {
        val ear = DjEar()
        assertNull(ear.last())
        ear.play(fromMs = 10_000.0, seconds = 15, beatMs = 500.0)
        ear.play(fromMs = 25_005.0, seconds = 1, beatMs = 500.0)
        assertTrue(ear.last()!!.bassDb.size > 1_550)
        ear.play(fromMs = 100_000.0, seconds = 5, beatMs = 500.0)
        assertNull("too little to tell", ear.last())
        ear.play(fromMs = 105_000.0, seconds = 10, beatMs = 600.0)
        assertEquals(115_000.0, ear.last()!!.endMs, 50.0)
    }

    @Test
    fun `tempos up to fifteen per cent away are matched`() {
        assertEquals(1.14, DjBeatPlanning.stretchRatio(114.0, 100.0)!!, 1e-9)
        assertEquals(0.86, DjBeatPlanning.stretchRatio(86.0, 200.0)!!, 1e-9)
        assertNull(DjBeatPlanning.stretchRatio(120.0, 100.0))
    }

    @Test
    fun `when both songs can be moved nearly any two tempos are matched, and each ends at its own`() {
        for (out in 70..180 step 5) for (inc in 70..180 step 5) {
            val ratio = DjBeatPlanning.stretchRatio(out.toDouble(), inc.toDouble(), both = true) ?: continue
            assertEquals("starts as the old song", 1.0, DjBeatPlanning.rideSpeed(ratio, 0.0, 0.6), 1e-9)
            assertEquals("$out $inc: ends as the new one", 1.0, ratio * DjBeatPlanning.rideSpeed(ratio, 0.95, 0.6), 1e-9)
            val old = DjBeatPlanning.rideSpeed(ratio, 0.6, 0.6)
            assertTrue("$out $inc: $old", maxOf(abs(old - 1), abs(ratio * old - 1)) < 0.18)
            for (i in 1..100) {
                val step = DjBeatPlanning.rideSpeed(ratio, i / 100.0, 0.6) / DjBeatPlanning.rideSpeed(ratio, (i - 1) / 100.0, 0.6)
                assertTrue("little by little", abs(step - 1) < 0.027)
            }
        }
        val pairs = (70..180).flatMap { a -> (70..180).map { b -> DjBeatPlanning.stretchRatio(a.toDouble(), b.toDouble(), both = true) != null } }
        assertTrue("${pairs.count { it }} of ${pairs.size}", pairs.count { it } > 0.8 * pairs.size)
        assertFalse(DjBeatPlanning.rides(1.03))
        assertTrue(DjBeatPlanning.rides(1.0 / 1.06))
    }

    @Test
    fun `it stays wired`() {
        fun main(path: String) = listOf("", "app/").map { File(it + "src/main/kotlin/com/music/echo/playback/$path") }.first { it.isFile }.readText()
        val engine = main("DjMixEngine.kt")
        assertTrue(engine.contains("djMixListen() // row 2396"))
        assertTrue(engine.contains("val cued = !onBeat && djMixCue((heardFrom ?: player.currentPosition).toDouble()) // row 2396"))
        assertEquals("unmatched is always apart", 2, Regex.fromLiteral("DjPairFit.apart(pair) // row 2338").findAll(engine).count())
        assertTrue(main("audio/CrossfadeDjFilterAudioProcessor.kt").contains("if (ear.on && streamTimeKnown) ear.feed("))
        val loop = main("CrossfadeEngine.kt")
        assertTrue("the mix is told in the old song's own time", loop.contains("val moved = dt * djMix.ride + rideRest"))
        assertTrue(loop.contains("djMix.mixShare = if (outHeld) 0f else maxOf(outP, inP) // row 2397"))
        assertTrue("a change undone gives the old song its speed back, little by little", main("ManualCrossfadeEngine.kt").contains("djMixComeBack(back) // rows 2396, 2397") && engine.contains("DjBeatPlanning.easeStep(back.playbackParameters.speed)"))
        val hearing = main("DjHearing.kt")
        assertTrue("nobody waits for long", hearing.contains("h.untouched() && (h.job?.isActive == true && h.inTime() || h.loads())) return true") && hearing.contains("while (isActive && h.inTime()"))
        assertTrue("row 2408: looked for again before the mix, not after it", hearing.contains("delay(if (known) HEAR_OLD_AGAIN_MS else HEAR_AHEAD_AGAIN_MS)"))
        assertFalse("row 2420: what is not on the phone comes from one place", hearing.contains("RemoteBytes"))
        val pro = main("DjProEngine.kt")
        val sources = pro.substringAfter("fun MusicService.djMixSources(").substringBefore("\n}\n")
        assertTrue("row 2420: only for DJ Pro, never with the data saver on, offline or for a download", sources.contains("if (!djMixProOn() || here.any { it.uri != null } || dataSaverEnabled || PlaybackOfflineSession.isActive || runCatching { downloadCache.isCached("))
        assertTrue("row 2420: the format is known with the start", pro.contains("hiRes?.let { djMixKnowFormat(id, it) }"))
        assertTrue("row 2421: a song nobody measured is let in where its rhythm is under way", hearing.contains("djMixFindEntrance(h, item)") && hearing.contains("internalSeek { p.seekTo(at) }"))
        val enters = pro.substringAfter("internal fun MusicService.djMixProEnter(").substringBefore("\n}\n")
        assertTrue("row 2427: where it comes in is looked for from the change on", enters.contains("scope.async { runCatching { djMixProEntrance(item) }.getOrDefault(-1L) }") && enters.contains("internalSeek { incoming.seekTo(found) }"))
        assertTrue("row 2427: and one change never gets what another one found", enters.contains("djMix.entrance?.found?.cancel()") && enters.contains("djMix.entrance !== entrance"))
        val gate = engine.substringAfter("internal fun MusicService.djBeatAllowed(): Boolean {").substringBefore("\n}\n")
        assertTrue(gate.contains("highPerformanceModeHint") && gate.contains("THERMAL_STATUS_SEVERE"))
    }

    @Test
    fun `row 2427 - the start of a song is brought at once and nothing is brought twice`() {
        val asked = mutableListOf<Long>()
        val song = ByteArray(1_000) { it.toByte() }
        val far = DjAheadMeasure.RemoteBytes(1_000L, 100L) { from, size ->
            asked += from
            song.copyOfRange(from.toInt(), (from + size).toInt())
        }
        // What is on the phone already, from 300 to 499, is not asked for.
        assertEquals(listOf(0L, 100L, 200L, 500L), far.lacks(550L) { from, size -> from >= 300L && from + size <= 500L })
        far.bring(0L)
        far.bring(900L)
        assertEquals(listOf(100L), far.lacks(200L) { _, _ -> false })
        assertEquals("never past its end", (1L..8L).map { it * 100L }, far.lacks(5_000L) { _, _ -> false })
        val out = ByteArray(50)
        assertEquals(50, far.readAt(25L, out, 0, 50))
        assertEquals(25.toByte(), out[0])
        assertEquals("read from what was brought", listOf(0L, 900L), asked)
    }

    @Test
    fun `row 2427 - a piece on its way is waited for and not asked for again`() {
        val asked = java.util.concurrent.atomic.AtomicInteger()
        val go = java.util.concurrent.CountDownLatch(1)
        val started = java.util.concurrent.CountDownLatch(1)
        val far = DjAheadMeasure.RemoteBytes(100L, 100L) { _, size ->
            asked.incrementAndGet()
            started.countDown()
            go.await()
            ByteArray(size.toInt())
        }
        val brings = kotlin.concurrent.thread { far.bring(0L) }
        started.await()
        assertEquals("nobody is kept waiting to be told", emptyList<Long>(), far.lacks(100L) { _, _ -> false })
        var read = 0
        val reads = kotlin.concurrent.thread { read = far.readAt(0L, ByteArray(10), 0, 10) }
        go.countDown()
        brings.join()
        reads.join()
        assertEquals(10, read)
        assertEquals(1, asked.get())
    }
}
