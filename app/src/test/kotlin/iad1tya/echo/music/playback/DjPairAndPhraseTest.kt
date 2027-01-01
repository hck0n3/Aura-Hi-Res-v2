package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.DjOutStyle
import iad1tya.echo.music.playback.audio.DjTail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/**
 * Owner 2026-12-21 («investiga si tenemos lo mejor de lo mejor en las transiciones … sin ser repetitiva», option «Pareja +
 * frases»): the DJ transition chooses its effect by how the two songs' beats meet, and a beat-matched blend starts on a
 * phrase of the outgoing song, never cutting its ending.
 */
class DjPairAndPhraseTest {

    private val energetic = DjOutStyle.values().toSet() // row 2313: the picker itself, over every style

    private fun shares(pair: DjPairFit, seed: Int): Map<DjOutStyle, Double> {
        val p = DjStylePicker(Random(seed))
        val picks = (0 until 2_000).map {
            p.next(energetic, hardEnding = false, manual = false, nowMs = it * 200_000L, loopRollPossible = true, energetic = true, pair = pair)
        }
        for (i in 1 until picks.size) assertNotEquals("never the same twice ($pair, seed $seed, at $i)", picks[i - 1], picks[i])
        assertEquals("every style still comes up ($pair)", DjOutStyle.values().toSet(), picks.toSet())
        return picks.groupingBy { it }.eachCount().mapValues { it.value / picks.size.toDouble() }
    }

    @Test
    fun `the pair is matched only when the stretch arrived on time, clashing when both tempos are steady`() {
        assertEquals(DjPairFit.MATCHED, DjPairFit.of(beatMatched = true, bpmOut = 120.0, bpmIn = 122.0))
        assertEquals(DjPairFit.CLASH, DjPairFit.of(beatMatched = false, bpmOut = 120.0, bpmIn = 95.0))
        assertEquals(DjPairFit.UNKNOWN, DjPairFit.of(beatMatched = false, bpmOut = 0.0, bpmIn = 95.0)) // no steady beat
        assertEquals(DjPairFit.UNKNOWN, DjPairFit.of(beatMatched = false, bpmOut = 120.0, bpmIn = -1.0)) // not measured
        assertEquals(DjPairFit.UNKNOWN, DjPairFit.of(beatMatched = false, bpmOut = null, bpmIn = null))
    }

    @Test
    fun `clashing beats leave on an echo, reverb or stop more often and rarely blend clean`() {
        for (seed in listOf(1, 7, 2026)) {
            val unknown = shares(DjPairFit.UNKNOWN, seed)
            val clash = shares(DjPairFit.CLASH, seed)
            val hide = setOf(DjOutStyle.ECHO, DjOutStyle.LOW_PASS_ECHO, DjOutStyle.REVERB, DjOutStyle.TAPE_STOP) + DjTail.STYLES // row 2317
            fun sum(m: Map<DjOutStyle, Double>, s: Set<DjOutStyle>) = s.sumOf { m[it] ?: 0.0 }
            assertTrue("clean $clash vs $unknown", (clash[DjOutStyle.CLEAN] ?: 0.0) < 0.6 * (unknown[DjOutStyle.CLEAN] ?: 0.0))
            assertTrue("hiding styles", sum(clash, hide) > sum(unknown, hide) + 0.08)
        }
    }

    @Test
    fun `matched beats lean to the long blends where both grooves run together`() {
        for (seed in listOf(1, 7, 2026)) {
            val unknown = shares(DjPairFit.UNKNOWN, seed)
            val matched = shares(DjPairFit.MATCHED, seed)
            val blends = setOf(DjOutStyle.CLEAN, DjOutStyle.LOW_PASS, DjOutStyle.HIGH_PASS)
            assertTrue((matched[DjOutStyle.CLEAN] ?: 0.0) > (unknown[DjOutStyle.CLEAN] ?: 0.0))
            assertTrue("${blends.sumOf { matched[it] ?: 0.0 }} vs ${blends.sumOf { unknown[it] ?: 0.0 }}", blends.sumOf { matched[it] ?: 0.0 } > blends.sumOf { unknown[it] ?: 0.0 } + 0.015) // row 2360: two more styles to share with (was 0.02)
        }
    }

    @Test
    fun `an unknown pair chooses exactly as before`() {
        val a = DjStylePicker(Random(11))
        val b = DjStylePicker(Random(11))
        repeat(300) {
            val x = a.next(energetic, hardEnding = it % 7 == 0, manual = false, nowMs = it * 200_000L, loopRollPossible = true, energetic = true)
            val y = b.next(energetic, hardEnding = it % 7 == 0, manual = false, nowMs = it * 200_000L, loopRollPossible = true, energetic = true, pair = DjPairFit.UNKNOWN)
            assertEquals(x, y)
        }
    }

    // 120 BPM: a beat is 500 ms, a bar 2 s, a phrase 16 s. The outgoing song's last downbeat is at 200 s.
    private fun early(landsAtMs: Double, roomMs: Long = 16_000L, shiftMs: Double = 0.0) = DjBeatPlanning.phraseEarlyMs(
        t0Ms = landsAtMs - shiftMs, outAnchorMs = 200_000.0, barMs = 2_000.0,
        inStartMs = 0.0, inAnchorMs = 0.0, inBarMediaMs = 2_000.0, ratio = 1.0, shiftMs = shiftMs, roomMs = roomMs,
    )

    @Test
    fun `a blend lands on the outgoing phrase, at most half a phrase earlier and never later`() {
        assertEquals("already on a phrase (8 bars before the end)", 0L, early(184_000.0))
        assertEquals("6 bars before: 2 bars earlier", 4_000L, early(188_000.0))
        assertEquals("5 bars before: 3 bars earlier", 6_000L, early(190_000.0))
        assertEquals("4 bars before: 4 bars earlier", 8_000L, early(192_000.0))
        assertEquals("3 bars before: 5 bars is too far, the bar stays", 0L, early(194_000.0))
        assertEquals("after the last downbeat: nothing", 0L, early(201_000.0))
        assertEquals("14 bars before: 2 bars earlier, to 16", 4_000L, early(172_000.0))
    }

    @Test
    fun `the move earlier never exceeds the room to stretch the blend to the end`() {
        assertEquals(0L, early(188_000.0, roomMs = 3_999L))
        assertEquals(4_000L, early(188_000.0, roomMs = 4_000L))
        // The bar alignment already moved it 500 ms earlier: that counts against the room too.
        assertEquals(0L, early(188_000.0, roomMs = 4_200L, shiftMs = -500.0))
        assertEquals(4_000L, early(188_000.0, roomMs = 4_500L, shiftMs = -500.0))
        assertEquals("no room, no phrase", 0L, early(188_000.0, roomMs = 0L))
        assertEquals(0L, DjBeatPlanning.phraseEarlyMs(0.0, 200_000.0, 0.0, 0.0, 0.0, 2_000.0, 1.0, 0.0, 16_000L))
    }

    @Test
    fun `a stretched incoming song is placed by its own bar length`() {
        // The incoming song's first downbeat is 1 s into it; at 1.04× that is about 962 ms of real time after it starts.
        val e = DjBeatPlanning.phraseEarlyMs(
            t0Ms = 188_000.0 - 1_000.0 / 1.04, outAnchorMs = 200_000.0, barMs = 2_000.0,
            inStartMs = 0.0, inAnchorMs = 1_000.0, inBarMediaMs = 2_080.0, ratio = 1.04, shiftMs = 0.0, roomMs = 16_000L,
        )
        assertEquals(4_000L, e)
    }

    @Test
    fun `phrases count from the last downbeat of the music, not from the grid's point in a silent tail`() {
        // A 2 s bar whose last grid point sits at 199.5 s of a 200 s file; the music ends at 195 s (5 s quiet tail).
        assertEquals(193_500.0, DjBeatPlanning.lastGridPointAtOrBefore(199_500.0, 2_000.0, 195_000.0), 1e-6)
        assertEquals("already before the end of the music", 199_500.0, DjBeatPlanning.lastGridPointAtOrBefore(199_500.0, 2_000.0, 199_800.0), 1e-6)
        assertEquals("exactly on it", 195_500.0, DjBeatPlanning.lastGridPointAtOrBefore(199_500.0, 2_000.0, 195_500.0), 1e-6)
        assertEquals(-1.0, DjBeatPlanning.lastGridPointAtOrBefore(199_500.0, 0.0, 195_000.0), 0.0)
        assertEquals(-1.0, DjBeatPlanning.lastGridPointAtOrBefore(199_500.0, 2_000.0, 0.0), 0.0)
    }

    @Test
    fun `the room is what the stretch has left after the learned tail and the early start`() {
        assertEquals(8_000L, CrossfadePlanning.phraseRoomMs(8_000L, 0L, 0L))
        assertEquals(5_000L, CrossfadePlanning.phraseRoomMs(8_000L, 3_000L, 0L))
        assertEquals(2_000L, CrossfadePlanning.phraseRoomMs(8_000L, 3_000L, 3_000L))
        assertEquals(0L, CrossfadePlanning.phraseRoomMs(5_000L, 4_000L, 3_000L))
    }

    private fun main(path: String): String {
        val candidates = listOf(File("src/main/kotlin/com/music/echo/$path"), File("app/src/main/kotlin/com/music/echo/$path"))
        return candidates.first { it.isFile }.readText()
    }

    private fun fn(src: String, start: String) = src.substringAfter(start).substringBefore("\n}\n")

    @Test
    fun `the engine passes the pair to both pickers and logs it`() {
        val dj = main("playback/DjMixEngine.kt")
        for (start in listOf("internal fun MusicService.djMixOnFadeStart(", "internal fun MusicService.djMixManualFadePlan(")) {
            val body = fn(dj, start)
            assertTrue(start, body.contains("val pair = DjPairFit.of("))
            assertTrue(start, body.contains("pair = pair,"))
            assertTrue(start, body.contains("pair=\${pair.log}"))
        }
        val auto = fn(dj, "internal fun MusicService.djMixOnFadeStart(")
        assertTrue("matched only on time, read before djMixStartTempo clears it", auto.contains("djMix.swapVia == \"preloaded\""))
        assertTrue(auto.indexOf("val pair = DjPairFit.of(") < auto.indexOf("djMixStartTempo(outId, inId, leadMs)"))
        assertTrue("matched only with the incoming at the planned tempo", auto.contains("(plan.ratio == 1.0 || djMix.tempoOwned?.let { player.playbackParameters == it } == true)"))
        assertTrue("a manual change is matched only when it was cued (row 2338)", fn(dj, "internal fun MusicService.djMixManualFadePlan(").contains("DjPairFit.of(beatMatched = matched,"))
    }

    @Test
    fun `a phrase start only comes with the stretch to the end, and only from the schedule`() {
        val dj = main("playback/DjMixEngine.kt")
        val plan = fn(dj, "internal fun MusicService.djMixAlignedDelayMs(delayMs: Long): Long {")
        // Read once and cleared before anything else, so the fade-out recheck (which sets none) never moves to a phrase.
        assertTrue(plan.indexOf("djMix.phraseRoomMs = 0L") in 0 until plan.indexOf("if (isCrossfading) return delayMs"))
        assertTrue(plan.contains("val phraseEarly = if (phraseAnchor < 0.0) 0L else DjBeatPlanning.phraseEarlyMs("))
        assertTrue(plan.contains("roomMs = phraseRoomMs,"))
        // Review: counted from the music's last downbeat (measured end needed), never for a song known to be soft (row 1586).
        assertTrue(plan.contains("val phraseAnchor = if (!bars || out.relTailMs < 0L || djMixGenreOf(outId) == DjGenreTable.GenreClass.SOFT) -1.0"))
        assertTrue(plan.contains("DjBeatPlanning.lastGridPointAtOrBefore(outAnchor, 4 * outBeat, (dur - out.relTailMs).toDouble())"))
        assertTrue(plan.contains("outAnchorMs = phraseAnchor,"))
        val engine = main("playback/CrossfadeEngine.kt")
        val schedule = engine.substringAfter("djMix.phraseRoomMs = CrossfadePlanning.phraseRoomMs(crossfadeDuration.toLong(), tailHint, earlyStartMs, blendRoomMs(crossfadeDuration))")
        assertTrue("set right before the planner", schedule.trimStart().startsWith("val delayMs = djMixAlignedDelayMs("))
        assertTrue(engine.contains("if (earlyStartMs > 0L || phraseStretch) tailEarlyStartFiredId = targetMediaId"))
        assertTrue(engine.contains("val phraseStretch = (djMix.beatPlan?.takeIf { it.outId == targetMediaId }?.phraseEarlyMs ?: 0L) > 0L"))
        assertEquals("only scheduleCrossfade gives room", 1, Regex("djMix\\.phraseRoomMs = CrossfadePlanning").findAll(engine).count())
    }
}
