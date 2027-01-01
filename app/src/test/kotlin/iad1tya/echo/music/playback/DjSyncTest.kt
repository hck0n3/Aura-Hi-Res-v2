package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjAudioProbe
import iad1tya.echo.music.playback.audio.DjBeatAnalysis
import iad1tya.echo.music.playback.audio.DjEdgeAnalysis
import iad1tya.echo.music.playback.audio.DjFlavor
import iad1tya.echo.music.playback.audio.DjMixCurves
import iad1tya.echo.music.playback.audio.DjMixShape
import iad1tya.echo.music.playback.audio.DjOutStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import kotlin.random.Random

/** Row 2338 (owner 2026-12-28: «siento que las transiciones no quedan sincronizadas»). */
class DjSyncTest {

    /** The levels of 90 s of kicks and strokes, 100 a minute at [beat]. */
    private fun strokes(beat: (Double) -> Double): Array<FloatArray> {
        fun levels(fall: Double, top: Double) = FloatArray(9_000) { (top - fall * beat(it / 100.0).mod(1.0) * 0.6).coerceAtLeast(-70.0).toFloat() }
        return arrayOf(levels(150.0, -10.0), levels(150.0, -14.0), levels(500.0, -20.0))
    }

    @Test
    fun `row 2393 - the beat of a song played by hand is followed`() {
        // Up to 3 % faster and slower, over and over.
        val beat = { t: Double -> (t - 0.03 * 8.0 * kotlin.math.cos(t / 8.0)) * 100.0 / 60.0 }
        val (all, bass, high) = strokes(beat)
        val pulse = DjBeatAnalysis.pulse(all, bass, high, 10.0)!!
        val bend = pulse.bend!!
        for (k in 10 until 130) {
            val at = beat(bend.real(pulse.beat.firstBeatMs + k * 60_000.0 / pulse.beat.bpm) / 1_000.0)
            assertEquals("beat $k", 0.0, at - Math.round(at), 0.06)
        }
        // Fastest around 62.8 s, slowest around 37.7.
        assertTrue(bend.bpm(pulse.beat.bpm, 60_800.0, 64_800.0) > bend.bpm(pulse.beat.bpm, 35_700.0, 39_700.0) + 4.0)
        // Its last beats, at their own tempo.
        val last = DjBeatAnalysis.atEdge(bass, 10.0, all, high, tail = true)!!
        assertEquals(0.0, beat(last.firstBeatMs / 1_000.0).let { it - Math.round(it) }, 0.08)
        assertEquals(60.0 * (beat(90.0) - beat(74.0)) / 16.0, last.bpm, 1.0)
        // One that goes down by itself from second 45 on is left sooner: the beats of there.
        fun fading(levels: FloatArray) = FloatArray(levels.size) { (levels[it] - maxOf(0.0, it / 100.0 - 45.0) * 0.8).toFloat() }
        val sooner = DjBeatAnalysis.atEdge(fading(bass), 10.0, fading(all), fading(high), tail = true)!!
        assertTrue("${sooner.firstBeatMs}", sooner.bent && sooner.firstBeatMs in 55_000.0..70_000.0)
        assertEquals(0.0, beat(sooner.firstBeatMs / 1_000.0).let { it - Math.round(it) }, 0.08)
        val (steadyAll, steadyBass, steadyHigh) = strokes { it * 100.0 / 60.0 }
        assertNull("one that never moves is left as it is", DjBeatAnalysis.pulse(steadyAll, steadyBass, steadyHigh, 10.0)!!.bend)
    }

    @Test
    fun `row 2393 - strokes that keep no time are not given a beat by following them`() {
        for (seed in 1..6) {
            val random = Random(seed)
            val at = generateSequence(0.0) { it + 0.15 - 0.3 * kotlin.math.ln(1.0 - random.nextDouble()) }.takeWhile { it < 60.0 }.toList()
            val levels = FloatArray(6_000) { i -> at.lastOrNull { it <= i / 100.0 }.let { (-10.0 - 100.0 * (i / 100.0 - it!!)).coerceAtLeast(-70.0) }.toFloat() }
            assertNull("seed $seed", DjBeatAnalysis.pulse(levels, levels, levels, 10.0)?.bend)
        }
    }

    @Test
    fun `row 2392 - a song that goes down by itself is left while it is still heard`() {
        fun falls(db: (Double) -> Double): Int =
            FloatArray(6_000) { i -> (-12.0 - (i % 50) * 0.3 + db(i / 100.0)).toFloat() }.let { iad1tya.echo.music.playback.audio.DjEdgeAnalysis.fallsHop(it, it.size) }
        assertTrue(falls { t -> if (t < 38.0) 0.0 else -(t - 38.0) * 2.0 } in 3_900..4_300)
        assertEquals("steady to the end", -1, falls { 0.0 })
        assertEquals("it just stops", -1, falls { t -> if (t < 52.0) 0.0 else -80.0 })
        assertEquals("a farewell that holds its level", -1, falls { t -> if (t < 40.0) 0.0 else -9.0 })
        assertEquals("one whose last chord dies away", -1, falls { t -> if (t < 35.0) 0.0 else -9.0 - maxOf(0.0, t - 52.0) * 6.0 })
        assertEquals("one the music comes back in", -1, falls { t -> if (t < 40.0) 0.0 else if (t > 50.0) -10.0 else -20.0 })

        fun earlier(fallsMs: Long) = DjMixPlanning.fallsEarlierMs(181_500L, 200_000L, fallsMs, 16_000L)
        assertEquals("whole for two thirds of the mix", 16_900L, earlier(25_000L))
        assertEquals("short of its end only", 0L, earlier(6_000L))
        assertEquals("never too much of it", 25_000L, earlier(55_000L))
        assertEquals(0L, earlier(0L))
        assertEquals("not measured", 0L, earlier(-1L))
        val f = DjTrackFactsStore.Facts(durationMs = 200_000L, fallsZ = 25_000L)
        assertEquals(f, DjTrackFactsStore.decode(DjTrackFactsStore.encode(mapOf("a" to f)))["a"])
        assertTrue(main("CrossfadeEngine.kt").contains(").let { it - djMixFallsEarlierMs(targetMediaId, it) } // row 2392"))
    }

    @Test
    fun `row 2363 - a long soft start is given up in whole bars, so the full song comes in where the old one leaves`() {
        fun loud(db: (Double) -> Double) = DjEdgeAnalysis.loudStartHop(FloatArray(3_000) { db(it / 100.0).toFloat() })
        assertEquals(1_600.0, loud { if (it < 16) -20.0 else -12.0 }.toDouble(), 50.0)
        assertEquals(-1, loud { -12.0 })
        assertEquals(-1, loud { if (it < 16) -15.0 else -12.0 })
        assertEquals("it had been loud before", -1, loud { if (it in 4.0..16.0) -25.0 else -12.0 })
        assertEquals("only for a moment", -1, loud { if (it in 16.0..17.0) -12.0 else -20.0 })
        assertEquals("silence", -1, loud { -100.0 })
        assertEquals(-1, DjEdgeAnalysis.loudStartHop(FloatArray(0)))

        // Bars of 1.92 s, as in Aura for PC.
        assertEquals(5_760L, DjMixPlanning.softStartSkipMs(15_500L, 0L, 15_360.0, 125.0))
        assertEquals("heard whole", 0L, DjMixPlanning.softStartSkipMs(12_000L, 0L, 15_360.0, 125.0))
        assertEquals("not worth it", 0L, DjMixPlanning.softStartSkipMs(13_600L, 0L, 15_360.0, 125.0))
        assertEquals("no more than 16.5 s", 15_360L, DjMixPlanning.softStartSkipMs(28_000L, 0L, 10_000.0, 125.0))
        assertEquals("no beat", 9_400L, DjMixPlanning.softStartSkipMs(20_000L, 1_000L, 16_000.0, 0.0))
        for (none in listOf(0L, -1L)) assertEquals(0L, DjMixPlanning.softStartSkipMs(none, 0L, 15_360.0, 125.0))

        val dj = java.io.File("src/main/kotlin/com/music/echo/playback/DjMixEngine.kt").readText()
        assertTrue("the plan and the player start at the same point", dj.contains("inStartMs = inStart + djMixSoftStartMs(outId, inId)"))
        assertTrue(dj.contains("djMixLeadSkipMs(incomingId, itemSeconds) + djMixSoftStartMs(player.currentMediaItem?.mediaId, incomingId)"))
        val engine = java.io.File("src/main/kotlin/com/music/echo/playback/CrossfadeEngine.kt").readText()
        assertTrue("a plain crossfade starts at the beginning", engine.contains("secondaryPlayer != null && djMixSoftStartGone()"))
        assertTrue(engine.contains("djMixPlanSoftStart()"))
        assertTrue(dj.contains("if (loudLearnt) djMixPut(id, before.copy(loudA = loudMs))"))
    }

    private val chosen = setOf(
        DjOutStyle.LOW_PASS, DjOutStyle.LOW_PASS_ECHO, DjOutStyle.TAPE_STOP, DjOutStyle.SPACE, DjOutStyle.TAPE_ECHO,
        DjOutStyle.BRAKE_ECHO, DjOutStyle.DECKS, DjOutStyle.CURTAIN, DjOutStyle.WAVE, DjOutStyle.AIR, DjOutStyle.SWIRL,
    )

    // A 200 s song in bars of 2 s from 0.3 s on, to its end.
    private val steady = DjTrackFactsStore.Facts(durationMs = 200_000L, bpmA = 120.01, beatA = 300L, barA = 1, bpmZ = 119.99, beatZ = 1_700L, barZ = 1)

    @Test
    fun `a change by hand lands on the beat anywhere in a steady song`() {
        val next = DjBeatPlanning.pulse(DjTrackFactsStore.Facts(bpmA = 125.0, beatA = 200L, barA = 1), 0L, 0.0)!!
        for (at in listOf(12_000.0, 47_130.0, 101_900.0, 190_000.0)) {
            val out = DjBeatPlanning.pulse(steady, 200_000L, at)!!
            val ratio = DjBeatPlanning.stretchRatio(60_000.0 / out.beatMs, 60_000.0 / next.beatMs)!!
            val skip = DjBeatPlanning.skipToBeatMs(out, at, next, 0.0, ratio, mostMs = 5_000.0)
            assertTrue("$at: $skip", skip in 0.0..1_920.0)
            assertEquals(0.0, DjBeatPlanning.phaseErrorMs(at, out.anchorMs, out.beatMs, skip, next.anchorMs, next.beatMs, ratio), 1e-6)
            val bar = DjBeatPlanning.wrap((skip - 200.0) / ratio - (at - 300.0), 2_000.0)
            assertEquals("on the bar at $at", 0.0, bar, 1.0)
            // With little of the new song loaded, the beat is enough.
            assertTrue(DjBeatPlanning.skipToBeatMs(out, at, next, 0.0, ratio, mostMs = 0.0) < next.beatMs)
        }
    }

    @Test
    fun `a song that changes tempo is only known near its ends`() {
        val live = steady.copy(bpmA = 117.0)
        assertNull(DjBeatPlanning.pulse(live, 200_000L, 100_000.0))
        assertNull("almost the same tempo, another number of beats", DjBeatPlanning.pulse(steady.copy(bpmA = 120.3), 200_000L, 100_000.0))
        assertNotNull(DjBeatPlanning.pulse(live, 200_000L, 20_000.0))
        assertNotNull(DjBeatPlanning.pulse(live, 200_000L, 150_000.0))
        val byHand = steady.copy(bentA = 1, bentZ = 1)
        for (at in listOf(10_000.0, 190_000.0)) assertNotNull("$at", DjBeatPlanning.pulse(byHand, 200_000L, at))
        for (at in listOf(30_000.0, 100_000.0, 150_000.0)) assertNull("$at", DjBeatPlanning.pulse(byHand, 200_000L, at))
        assertEquals(byHand, DjTrackFactsStore.decode(DjTrackFactsStore.encode(mapOf("a" to byHand)))["a"])
        assertNull("a length nobody knows", DjBeatPlanning.pulse(live, 0L, 150_000.0))
        assertNull("the end of another version", DjBeatPlanning.pulse(live, 230_000L, 220_000.0))
        assertNull(DjBeatPlanning.pulse(DjTrackFactsStore.Facts(), 200_000L, 0.0))
    }

    @Test
    fun `a new song that is hardly heard yet is pulled in from further away`() {
        assertNull(DjBeatPlanning.nudge(200.0))
        val (factor, ms) = DjBeatPlanning.nudge(200.0, quiet = true)!!
        assertEquals(-200.0, (factor - 1.0) * ms, 1.0)
        assertTrue(1.0 - factor <= DjBeatPlanning.NUDGE_QUIET_SHARE + 1e-9)
        assertNull(DjBeatPlanning.nudge(300.0, quiet = true))
        // A start that is always 90 ms late ends up on the beat.
        var lag = 0.0
        repeat(8) { lag = DjBeatPlanning.learnLag(lag, errorMs = -(90.0 - lag)) }
        assertEquals(90.0, lag, 1.0)
        assertEquals("a wild reading teaches nothing", lag, DjBeatPlanning.learnLag(lag, 400.0), 0.0)
    }

    @Test
    fun `only a pair whose beats cannot meet waits`() {
        assertFalse(DjPairFit.apart(DjPairFit.of(beatMatched = true, bpmOut = 120.0, bpmIn = 121.0)))
        assertTrue(DjPairFit.apart(DjPairFit.of(beatMatched = false, bpmOut = 120.0, bpmIn = 95.0)))
        assertTrue("never measured: it may well have a beat", DjPairFit.apart(DjPairFit.of(beatMatched = false, bpmOut = null, bpmIn = -1.0)))
        assertTrue("none found (row 2396): so may it", DjPairFit.apart(DjPairFit.of(beatMatched = false, bpmOut = 120.0, bpmIn = 0.0)))
        val p = DjStylePicker(Random(3))
        val picks = (0 until 300).map {
            p.next(chosen, hardEnding = false, manual = false, nowMs = it * 200_000L, loopRollPossible = false, energetic = false, fadeMs = 12_000L, apart = true)
        }
        assertEquals("the new turntable would start over the old beat", chosen - DjOutStyle.DECKS, picks.toSet())
    }

    @Test
    fun `beats that cannot meet take turns without a silence`() {
        for (style in chosen - DjOutStyle.DECKS) {
            for (fade in listOf(10_000L, 12_000L, 16_000L)) {
                val brake = DjMixCurves.TAPE_STOP_AT * fade + DjFlavor.tapeStopMs(DjFlavor.STANDARD).toDouble()
                val gone = DjMixShape.drumsGone(style, (brake / fade).toFloat())
                val shape = DjMixShape.of(style, fade, brake)!!.apart(gone)
                for (n in 0..100) {
                    val p = n / 100f
                    assertTrue("$style $fade $p", maxOf(shape.outGain(p), shape.inGain(p)) > 0.6f)
                }
                assertTrue("both are there from early on", shape.inGain(0.35f) > 0.5f)
                assertTrue("and the new one whole with a good part to go: $style", shape.inGain(0.85f) > 0.95f)
                assertEquals("no drums while the old ones sound", DjMixShape.NO_DRUMS_HZ, shape.apartCutoffHz(gone - 0.1f), 1f)
                assertTrue("open at the end", shape.apartCutoffHz(gone + 0.12f) > 19_000f)
            }
        }
        val plain = DjFadePlan(style = DjOutStyle.LOW_PASS)
        val waits = DjFadePlan(style = DjOutStyle.LOW_PASS, apart = true)
        assertEquals("a matched pair keeps its volumes (row 2343: with one voice at a time)", DjMixShape.of(DjOutStyle.LOW_PASS, 16_000L)!!.copy(voiceAt = 0.61f), plain.shape(16_000L, 16_000L, 0L))
        assertTrue(waits.shape(12_000L, 12_000L, 0L)!!.inFrom > plain.shape(12_000L, 12_000L, 0L)!!.inFrom)
    }

    @Test
    fun `row 2345 - the loud effects are held at the level of the others`() {
        val quiet = chosen.filter { DjMixShape.of(it, 16_000L, 16_000.0 * 0.86)!!.level(1f) < 1f }
        assertEquals(setOf(DjOutStyle.BRAKE_ECHO, DjOutStyle.DECKS, DjOutStyle.CURTAIN), quiet.toSet())
        val long = DjMixShape.of(DjOutStyle.TAPE_STOP, 16_000L, 16_000.0 * 0.986)!!
        for ((shape, db) in listOf(
            DjMixShape.of(DjOutStyle.BRAKE_ECHO, 16_000L)!! to -1.8f,
            DjMixShape.of(DjOutStyle.DECKS, 16_000L)!! to -1f,
            long to -3.5f,
            DjMixShape.of(DjOutStyle.AIR, 16_000L)!! to 2.2f, // row 2398: what the effect takes is given back
            DjMixShape.of(DjOutStyle.SWIRL, 16_000L)!! to 2f,
        )) {
            assertEquals("whole as the mix starts", 1f, shape.level(0f), 0f)
            assertEquals(db, 20f * kotlin.math.log10(shape.level(0.8f)), 0.01f)
            for (n in 1..400) assertTrue("no step", abs(shape.level(n / 400f) - shape.level((n - 1) / 400f)) < 0.01f)
        }
        for (n in 0..100) assertTrue("the room given away is really free: nothing goes past full scale", long.level(n / 100f) <= long.heard(n / 100f) + 1e-3f)
        assertEquals("the new song does not wait for a disc that is nearly still", 0.78f, DjMixShape.drumsGone(DjOutStyle.TAPE_STOP, 0.986f), 0f)
        val engine = java.io.File("src/main/kotlin/com/music/echo/playback/CrossfadeEngine.kt").let { if (it.exists()) it else java.io.File("app/" + it.path) }.readText()
        assertTrue(engine.contains("val outRamp = outClimb * (shape?.level(outP) ?: 1f)"))
    }

    @Test
    fun `row 2345 - once both songs are heard a small error is left alone`() {
        assertNull(DjBeatPlanning.nudge(12.0, okMs = DjBeatPlanning.PHASE_STAY_MS))
        assertTrue(DjBeatPlanning.nudge(12.0) != null && DjBeatPlanning.nudge(20.0, okMs = DjBeatPlanning.PHASE_STAY_MS) != null)
    }

    @Test
    fun `a beat without a kick is found in the strokes`() {
        // A bass line that wanders under a steady hi-hat.
        val rate = 11_025
        val random = Random(9)
        val notes = DoubleArray(400) { random.nextDouble() }
        val pcm = ByteBuffer.allocateDirect(32 * rate * 2).order(ByteOrder.nativeOrder())
        for (i in 0 until 32 * rate) {
            val t = i / rate.toDouble()
            val since = (t + 0.25) % 0.5
            val hat = sin(t * 4_000.0 * 2 * PI) * exp(-since * 60.0)
            val at = t % 0.37
            val begins = notes[(t / 0.37).toInt()] * 0.3
            val bass = 0.3 + if (at > begins) exp(-(at - begins) * 9.0) else 0.0
            pcm.putShort(((hat * 0.4 + bass * 0.4 * sin(t * 70.0 * 2 * PI)) * 32_000.0).toInt().coerceIn(-32_768, 32_767).toShort())
        }
        pcm.flip()
        val probe = DjAudioProbe()
        probe.arm(DjAudioProbe.Mode.INTRO, withBeats = true)
        probe.feed(pcm, isFloat = false, channels = 1, rate = rate)
        val r = probe.result!!
        assertNull("the bass alone", DjBeatAnalysis.analyse(r.bassDb!!, hopMs = r.hopMs))
        val beat = DjBeatAnalysis.analyse(r.bassDb!!, hopMs = r.hopMs, allDb = r.allDb, highDb = r.highDb)!!
        assertEquals(120.0, beat.bpm, 0.3)
        assertTrue("${beat.firstBeatMs}", abs(DjBeatPlanning.wrap(beat.firstBeatMs - 250.0, 500.0)) < 20.0)
    }

    @Test
    fun `an intro that stops where the phone has no more of it is still measured`() {
        val rate = 11_025
        val pcm = ByteBuffer.allocateDirect(20 * rate * 2).order(ByteOrder.nativeOrder())
        for (i in 0 until 20 * rate) {
            val t = i / rate.toDouble()
            pcm.putShort((sin(t * 60.0 * 2 * PI) * exp(-(t % 0.5) * 14.0) * 28_000.0).toInt().toShort())
        }
        pcm.flip()
        val probe = DjAudioProbe()
        probe.arm(DjAudioProbe.Mode.INTRO, withBeats = true)
        probe.feed(pcm, isFloat = false, channels = 1, rate = rate)
        assertFalse(probe.result!!.final)
        probe.endIntro()
        val r = probe.result!!
        assertTrue(r.final && r.bassDb!!.size in DjBeatAnalysis.MIN_HOPS until DjAudioProbe.INTRO_BEAT_HOPS)
        assertEquals(120.0, DjBeatAnalysis.analyse(r.bassDb!!, hopMs = r.hopMs)!!.bpm, 0.3)
    }

    private fun main(path: String): String {
        val candidates = listOf(File("src/main/kotlin/com/music/echo/playback/$path"), File("app/src/main/kotlin/com/music/echo/playback/$path"))
        return candidates.first { it.isFile }.readText()
    }

    private fun fn(src: String, start: String) = src.substringAfter(start).substringBefore("\n}\n")

    @Test
    fun `both ends of a pair are measured before the mix, from the phone only, once and with the gates of every measure`() {
        val dj = main("DjMixEngine.kt")
        assertTrue(fn(dj, "internal fun MusicService.djMixOnSchedule(").contains("djMixMeasureAhead(currentId, triggerDelayMs) // row 2338"))
        val ahead = fn(dj, "private fun MusicService.djMixMeasureAhead(")
        assertTrue(ahead.contains("if (currentId == null || !djMixActive() || _videoMode.value) return"))
        assertTrue(ahead.contains("if (djMix.factsLoaded && djBeatAllowed()) {"))
        assertTrue("the mix is planned again with it", ahead.contains("scheduleCrossfade()"))
        assertTrue(fn(dj, "private suspend fun MusicService.djMixMeasureHead(").let {
            it.contains("djMix.aheadHeads[id] = bytes") && it.contains("if (reading != null && learnt) {")
        })
        assertTrue("where the music ends is used at once", main("CrossfadeEngine.kt").contains("?: targetMediaId?.let { djMixMeasuredTailMs(it) } // row 2338"))
        assertTrue(fn(dj, "private suspend fun MusicService.djMixMeasureTail(").contains("djMix.aheadTails += id"))
        val measure = main("DjAheadMeasure.kt")
        assertTrue("row 2410", measure.contains("Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE)"))
        assertFalse("never the network", measure.contains("http", ignoreCase = true) || measure.contains("OkHttp"))
        assertTrue(measure.contains("WaveSeekDecoder.CacheMediaDataSource(")) // a cache-only source (null upstream)
        assertTrue(main("waveseek/WaveSeekDecoder.kt").contains("CacheDataSource(cache, /* upstream = */ null, /* flags = */ 0)"))
    }

    @Test
    fun `row 2405, the new song is not heard until it is on the beat`() {
        val engine = main("CrossfadeEngine.kt")
        assertTrue("also while a change by hand waits", engine.contains("val fadeIn = if (outHeld || leadLeft > 0L) 0f else live?.gain("))
        assertTrue(engine.contains("(d - fp.currentPosition - djFade.leadMs).coerceAtLeast(0L) // row 2405"))
        val dj = main("DjMixEngine.kt")
        assertTrue("the mix stays where it was planned", dj.contains("return (delayMs + shiftMs - leadMs).coerceAtLeast(0L)"))
        assertTrue(main("DjProEngine.kt").contains("return (plan.startMs - leadMs - djMix.startLagMs - player.currentPosition)"))
        assertTrue("a player already prepared keeps what it was given", fn(dj, "internal fun MusicService.djMixLeadFor(").let {
            it.indexOf("secondaryPlayer != null ->") in 0 until it.indexOf("fits ->")
        })
        assertTrue("with its silence and its soft start skipped too", dj.contains("djMixSilentStart(incomingId, djMixLeadSkipMs(incomingId, itemSeconds) + djMixSoftStartMs("))
        val left = fn(dj, "private fun MusicService.djMixLeadLeftMs(")
        assertTrue("a DJ Pro mix whose beats are matched as it starts waits too", left.contains("it === djMix.pro && it.ratio == null"))
        assertTrue("never over a silence", left.indexOf("isCurrentlySilent() == true) return 0L") in 0 until left.indexOf("val left ="))
        assertTrue("an old song that stops does not leave it unheard", engine.contains("fp.playbackState == Player.STATE_IDLE || fp.playbackState == Player.STATE_ENDED ||"))
        assertTrue("the old song stays whole meanwhile", engine.contains("val holdUntilMs = maxOf(djMixProHoldMs(), djMixLeadHoldMs())"))
    }

    @Test
    fun `a change by hand is cued once, when the new song sounds, and only moved while nobody hears it`() {
        val engine = main("CrossfadeEngine.kt")
        val release = engine.substringAfter("if (outHeld && (outDone || ManualDjTransition.releasesHeldOutgoing(").substringBefore("traceCrossfade(\"manual-blend\"")
        assertTrue(release.indexOf("djMixManualCue(djOn && !outDone)") in 0 until release.indexOf("djFade = djMixManualFadePlan("))
        assertEquals(1, Regex("djMixManualCue\\(").findAll(engine).count())
        assertTrue("and while it is listened to, the old one goes on", engine.contains("incomingPlayedMs = inElapsed) && !djMixHearing(djOn))) {"))
        assertTrue(release.indexOf("djMixManualCue(") < release.indexOf("inElapsed = 0L // row 2396"))
        val cue = fn(main("DjMixEngine.kt"), "internal fun MusicService.djMixCue(inAt: Double): Boolean {")
        for (gate in listOf(
            "if (!djMixActive() || inListenRoom || _videoMode.value || !inP.isPlaying || !outP.isPlaying) return false",
            "if (outP.playbackParameters != PlaybackParameters.DEFAULT || inP.playbackParameters.let { it != PlaybackParameters.DEFAULT && it != djMix.tempoOwned }) return false",
            "if (!DjMixPlanning.stretchAllowedFormat(djMix.facts[inId]?.hiResA ?: -1, float32ProcessingOn) || !djBeatAllowed()) return false",
        )) {
            assertTrue(gate, cue.contains(gate))
        }
        assertTrue("not a seek of the user", cue.contains("internalSeek { inP.seekTo("))
    }

    /** Row 2343 («mucho relajo»): the new song's voice waits for the old one's to leave, with any effect, and is whole at the end. */
    @Test
    fun `the voice of the new song waits for the old one`() {
        for (style in listOf(DjOutStyle.LOW_PASS, DjOutStyle.LOW_PASS_ECHO, DjOutStyle.TAPE_STOP, DjOutStyle.SPACE, DjOutStyle.TAPE_ECHO, DjOutStyle.BRAKE_ECHO, DjOutStyle.DECKS, DjOutStyle.CURTAIN, DjOutStyle.WAVE)) {
            for (apart in listOf(false, true)) for (fade in listOf(10_000L, 16_000L)) {
                val shape = DjFadePlan(style = style, apart = apart).shape(fade, fade, 0L)!!
                for (p in listOf(0f, 0.3f, 0.5f)) assertEquals("$style $p", if (apart) DjMixShape.VOICE_APART_CUT_DB else DjMixShape.VOICE_CUT_DB, shape.voiceDb(p), 0.5f)
                assertEquals("$style", 0f, shape.voiceDb(0.97f), 0f)
                val faded = DjFadePlan(style = style, apart = apart).shape(fade, fade, 0L, fading = true)!!
                assertEquals("$style: nobody waits for a song that fades away by itself", 0f, faded.voiceDb(0.6f), 1e-3f)
                assertTrue(!apart || faded.inFull < 0.63f)
            }
        }
        assertTrue("only a real fade-out, not an early start on a phrase", java.io.File("src/main/kotlin/com/music/echo/playback/CrossfadeEngine.kt").readText().contains("fading = fadesByItself)"))
        assertEquals("not without the volumes of the effect", 0f, DjMixShape.of(DjOutStyle.LOW_PASS, 10_000L)!!.voiceDb(0f), 0f)
        val engine = java.io.File("src/main/kotlin/com/music/echo/playback/CrossfadeEngine.kt").readText()
        assertTrue(engine.contains("djIn?.voice(if (outHeld) DjMixShape.VOICE_CUT_DB else shape?.voiceDb(fxInP) ?: 0f)"))
    }

    /** Row 2358 («siento bastante espacio entre una y otra»): the new song makes up for the room of both as the songs change, and only there. */
    @Test
    fun `the new song is lifted as the songs change, and at its own level before the end`() {
        for (style in listOf(DjOutStyle.LOW_PASS, DjOutStyle.LOW_PASS_ECHO, DjOutStyle.TAPE_STOP, DjOutStyle.SPACE, DjOutStyle.TAPE_ECHO, DjOutStyle.BRAKE_ECHO, DjOutStyle.DECKS, DjOutStyle.CURTAIN, DjOutStyle.WAVE)) {
            for (apart in listOf(false, true)) for (fade in listOf(10_000L, 16_000L)) {
                val shape = DjFadePlan(style = style, apart = apart).shape(fade, fade, 0L)!!
                assertEquals("$style", DjMixShape.LIFT, (0..100).maxOf { shape.lift(it / 100f) }, 0.02f)
                for (p in listOf(0f, 0.3f, 0.5f, 0.94f, 1f)) assertEquals("$style $p", 1f, shape.lift(p), 1e-3f)
                // What is lifted takes its whole room: together the two never pass full scale.
                val top = (0..100).map { it / 100f }.maxByOrNull { shape.lift(it) }!!
                assertTrue("$style $top", shape.sum(0f, top, 1f, top) > shape.copy(voiceAt = null, voiceCutDb = 0f).sum(0f, top, 1f, top) * 0.8f)
            }
        }
        val engine = java.io.File("src/main/kotlin/com/music/echo/playback/CrossfadeEngine.kt").readText()
        assertTrue(engine.contains("djIn?.lift(if (outHeld) 1f else shape?.lift(fxInP) ?: 1f)"))
        // Row 2362 («siento que ya le falta poco»): and the leaving song until then.
        val shape = DjMixShape.of(DjOutStyle.LOW_PASS, 16_000L)!!
        assertEquals(DjMixShape.LIFT, shape.outLift(0.5f), 1e-4f)
        for (p in listOf(0f, 0.1f, 0.75f, 1f)) assertEquals("$p", 1f, shape.outLift(p), 1e-4f)
        // A song that fades out by itself (row 2343) makes room sooner.
        assertEquals(1f, shape.copy(voiceAt = DjMixShape.FADED).outLift(0.65f), 1e-4f)
        assertTrue(engine.contains("djOut?.lift(if (outHeld) 1f else shape?.outLift(fxOutP) ?: 1f)"))
    }
}
