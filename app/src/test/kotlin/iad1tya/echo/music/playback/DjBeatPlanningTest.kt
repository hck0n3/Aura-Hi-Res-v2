package iad1tya.echo.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Row 1474 (punto 4, beat matching): which songs are stretched and by how much, where the incoming one starts so its
 * downbeat lands on the outgoing one's, how a small phase error is pulled in, and the way back to 1.0.
 */
class DjBeatPlanningTest {

    @Test
    fun `the stretch is the tempo ratio within 15 percent (row 2396), half or double included, else none`() {
        assertEquals(120.0 / 123.0, DjBeatPlanning.stretchRatio(120.0, 123.0)!!, 1e-9)
        assertEquals("a grid read at half tempo", 1.0, DjBeatPlanning.stretchRatio(120.0, 60.0)!!, 1e-9)
        assertEquals(172.0 / (88.0 * 2), DjBeatPlanning.stretchRatio(172.0, 88.0)!!, 1e-9)
        assertEquals("inaudible: none", 1.0, DjBeatPlanning.stretchRatio(120.0, 120.1)!!, 0.0)
        assertEquals("9 % apart", 128.0 / 140.0, DjBeatPlanning.stretchRatio(128.0, 140.0)!!, 1e-9)
        assertEquals("11 % apart", 128.0 / 144.0, DjBeatPlanning.stretchRatio(128.0, 144.0)!!, 1e-9)
        assertNull("17 % apart", DjBeatPlanning.stretchRatio(125.0, 150.0))
        assertNull("unknown", DjBeatPlanning.stretchRatio(0.0, 120.0))
        assertNull("analysed, no beat", DjBeatPlanning.stretchRatio(120.0, 0.0))
    }

    @Test
    fun `the incoming first downbeat lands on an outgoing downbeat, moved by at most half a bar`() {
        val bar = 4 * 60_000.0 / 124.0
        val ratio = 124.0 / 121.0
        for (t0 in listOf(181_000.0, 181_333.0, 182_900.0)) {
            for (inStart in listOf(0.0, 540.0)) {
                val shift = DjBeatPlanning.triggerShiftMs(
                    t0Ms = t0, outAnchorMs = 200_123.0, alignPeriodMs = bar,
                    inStartMs = inStart, inAnchorMs = 412.0, inPeriodMs = 4 * 60_000.0 / 121.0, ratio = ratio,
                )
                assertTrue("at most half a bar: $shift", abs(shift) <= bar / 2 + 1e-9)
                // The first incoming downbeat at or after its start, heard at outgoing time:
                var firstIn = 412.0
                while (firstIn < inStart) firstIn += 4 * 60_000.0 / 121.0
                val heardAt = t0 + shift + (firstIn - inStart) / ratio
                val offGrid = DjBeatPlanning.wrap(heardAt - 200_123.0, bar)
                assertEquals("on the outgoing bar grid", 0.0, offGrid, 1e-6)
            }
        }
    }

    @Test
    fun `the phase error reads how far ahead the incoming beat is, on the finer grid`() {
        val ratio = 0.98
        val outBeat = 500.0
        val inBeatMedia = outBeat * ratio // same tempo once stretched
        // The incoming hit its anchor beat 20 ms (real) before the outgoing hit one of its beats.
        val outPos = 100_000.0 + 2 * outBeat + 130.0 // 130 ms after an outgoing beat
        val inPos = 1_000.0 + (130.0 + 20.0) * ratio // 150 real ms after an incoming beat
        assertEquals(20.0, DjBeatPlanning.phaseErrorMs(outPos, 100_000.0, outBeat, inPos, 1_000.0, inBeatMedia, ratio), 1e-6)
        assertEquals(-20.0, DjBeatPlanning.phaseErrorMs(outPos + 40.0, 100_000.0, outBeat, inPos, 1_000.0, inBeatMedia, ratio), 1e-6)
        // An incoming grid read at half tempo is compared on the outgoing beat.
        assertEquals(20.0, DjBeatPlanning.phaseErrorMs(outPos, 100_000.0, outBeat, inPos, 1_000.0, 2 * inBeatMedia, ratio), 1e-6)
    }

    @Test
    fun `a small phase error is pulled in by a short, small tempo nudge, a large one is left alone`() {
        assertNull(DjBeatPlanning.nudge(5.0))
        val (factor, ms) = DjBeatPlanning.nudge(24.0)!!
        assertEquals("ahead: slower", 1.0 - DjBeatPlanning.NUDGE_SHARE, factor, 1e-9)
        assertEquals(-24.0, (factor - 1.0) * ms, 0.5)
        val (f2, ms2) = DjBeatPlanning.nudge(-50.0)!!
        assertTrue("behind: faster", f2 > 1.0)
        assertEquals(50.0, (f2 - 1.0) * ms2, 0.5)
        assertTrue(ms2 <= DjBeatPlanning.NUDGE_MAX_MS)
        assertNull("too far to pull in", DjBeatPlanning.nudge(120.0))
    }

    @Test
    fun `row 2405, a song not heard yet is put on the beat well before it is heard`() {
        assertNull(DjBeatPlanning.silentNudge(5.0, DjBeatPlanning.LEAD_MS))
        assertNull("no time for it", DjBeatPlanning.silentNudge(100.0, 1_400L))
        for (error in listOf(121.0, -208.0, 300.0)) {
            val (factor, ms) = DjBeatPlanning.silentNudge(error, DjBeatPlanning.LEAD_MS)!!
            if (error < 220.0) assertEquals("all of it goes", -error, (factor - 1.0) * ms, 1.0)
            val done = DjBeatPlanning.LEAD_CHECK_MS + (DjBeatPlanning.PHASE_READINGS - 1) * DjBeatPlanning.PHASE_READING_GAP_MS + ms
            assertTrue("$error is done at $done", done + ManualDjTransition.SINK_LATENCY_MS <= DjBeatPlanning.LEAD_MS)
        }
    }

    @Test
    fun `row 2405, the time unheard comes before the start, or is made up with whole bars`() {
        assertEquals(30_229.0 - 2_000 * .9448, DjBeatPlanning.silentStartMs(30_229.0, .9448, 2_181.8), 1e-6)
        val bar = 2_000.0
        for (start in listOf(0.0, 300.0, 1_999.0)) for (ratio in listOf(.9, 1.0, 1.12)) {
            val at = DjBeatPlanning.silentStartMs(start, ratio, bar)
            val bars = (at + DjBeatPlanning.LEAD_MS * ratio - start) / bar
            assertTrue("it exists: $at", at in 0.0..bar)
            assertEquals("on the same beat of the bar", Math.rint(bars), bars, 1e-9)
            assertTrue("no more bars than needed", at < bar && bars <= 2.0)
        }
    }

    @Test
    fun `the tempo goes back to 1 in steps of at most 2 percent`() {
        var s = 1.072f
        var steps = 0
        while (s != 1f) {
            val next = DjBeatPlanning.easeStep(s)
            assertTrue(abs(next - s) <= DjBeatPlanning.EASE_STEP + 1e-6f)
            s = next
            steps++
        }
        assertEquals("row 1483: few steps, each a drain", 4, steps)
        assertEquals(1f, DjBeatPlanning.easeStep(0.985f), 0f)
        assertEquals(0.95f, DjBeatPlanning.easeStep(0.93f), 1e-6f)
        assertEquals(1_000L, DjBeatPlanning.EASE_STEP_MS)
    }
}
