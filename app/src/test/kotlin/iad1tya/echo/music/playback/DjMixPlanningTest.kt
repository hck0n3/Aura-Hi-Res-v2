package iad1tya.echo.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** Row 1470 (punto 1): where the incoming song starts, and the tail the crossfade anchors to. */
class DjMixPlanningTest {

    @Test
    fun `the incoming starts just before its first sound, only past a real lead silence`() {
        assertEquals(0L, DjMixPlanning.incomingStartMs(-1L))
        assertEquals(0L, DjMixPlanning.incomingStartMs(0L))
        assertEquals(0L, DjMixPlanning.incomingStartMs(299L))
        assertEquals(200L, DjMixPlanning.incomingStartMs(300L))
        assertEquals(1_900L, DjMixPlanning.incomingStartMs(2_000L))
        assertEquals(10_000L, DjMixPlanning.incomingStartMs(60_000L))
    }

    @Test
    fun `the anchored tail is the longer of the silent tail and the measured music end`() {
        assertEquals(-1L, DjMixPlanning.anchoredTailUs(-1L, -1L, 0L))
        assertEquals(2_500_000L, DjMixPlanning.anchoredTailUs(2_500_000L, -1L, 0L))
        assertEquals(4_000_000L, DjMixPlanning.anchoredTailUs(2_500_000L, 4_000L, 0L))
        assertEquals(4_000_000L, DjMixPlanning.anchoredTailUs(-1L, 4_000L, 0L))
        assertEquals(6_000_000L, DjMixPlanning.anchoredTailUs(6_000_000L, 4_000L, 9_000L))
        // Row 1476: no exact reading and a measure shorter than the learned tail: the memory stays as it is.
        assertEquals(-1L, DjMixPlanning.anchoredTailUs(-1L, 4_000L, 5_000L))
        assertEquals(4_000_000L, DjMixPlanning.anchoredTailUs(-1L, 4_000L, 4_000L))
    }

    @Test
    fun `a louder incoming song enters at the outgoing level only when nothing else levels them`() {
        val unknown = 7.0
        assertEquals("4 dB louder: 4 dB quieter", -4f, DjMixPlanning.incomingTrimDb(2.0, 6.0, levelled = false, unknownDb = unknown), 1e-5f)
        assertEquals("capped", -DjMixPlanning.MAX_TRIM_DB, DjMixPlanning.incomingTrimDb(-9.0, 5.0, levelled = false, unknownDb = unknown), 1e-5f)
        assertEquals("never boosted", 0f, DjMixPlanning.incomingTrimDb(6.0, 2.0, levelled = false, unknownDb = unknown), 0f)
        assertEquals("small differences left alone", 0f, DjMixPlanning.incomingTrimDb(2.0, 2.8, levelled = false, unknownDb = unknown), 0f)
        assertEquals("Volumen seguro already levels both", 0f, DjMixPlanning.incomingTrimDb(2.0, 6.0, levelled = true, unknownDb = unknown), 0f)
        assertEquals("unknown loudness", 0f, DjMixPlanning.incomingTrimDb(null, 6.0, levelled = false, unknownDb = unknown), 0f)
        assertEquals("the app's guess is not a measure", 0f, DjMixPlanning.incomingTrimDb(1.0, unknown, levelled = false, unknownDb = unknown), 0f)
    }

    @Test
    fun `the trim holds through the shared part of the blend and eases back to the song's own level`() {
        val trim = -4f
        val full = 10f.pow(trim / 20f)
        assertEquals(full, DjMixPlanning.trimGain(trim, 0f), 1e-6f)
        assertEquals(full, DjMixPlanning.trimGain(trim, 0.5f), 1e-6f)
        assertEquals(1f, DjMixPlanning.trimGain(trim, 1f), 1e-6f)
        var last = 0f
        var p = 0f
        while (p <= 1f) {
            val g = DjMixPlanning.trimGain(trim, p)
            assertTrue("never above the song's own level", g <= 1f + 1e-6f)
            assertTrue("no step down", g >= last - 1e-6f)
            last = g
            p += 0.01f
        }
        assertEquals(1f, DjFadePlan().incomingGain(0.2f), 0f)
    }

    @Test
    fun `row 1475 - a near-zero trailing silence left by the engine's own speed change is ignored`() {
        assertTrue(DjMixPlanning.drainedTrailing(speedChanged = true, trailingUs = 0L, relTailMs = -1L))
        assertTrue(DjMixPlanning.drainedTrailing(speedChanged = true, trailingUs = 1_900_000L, relTailMs = -1L))
        assertTrue("a real long silent tail still counts", !DjMixPlanning.drainedTrailing(true, 2_000_000L, -1L))
        assertTrue("no speed change: the reading is the song's end", !DjMixPlanning.drainedTrailing(false, 0L, -1L))
        assertTrue("a measured music end backs it", !DjMixPlanning.drainedTrailing(true, 0L, 3_000L))
        assertTrue(!DjMixPlanning.drainedTrailing(true, -1L, -1L))
    }

    @Test
    fun `row 1479 - only a song known to play 16-bit at up to 48 kHz is stretched, and never with 32-bit processing on`() {
        assertTrue(DjMixPlanning.stretchAllowedFormat(hiResA = 0, float32Processing = false))
        assertTrue("hi-res or a float route", !DjMixPlanning.stretchAllowedFormat(1, false))
        assertTrue("not measured", !DjMixPlanning.stretchAllowedFormat(-1, false))
        assertTrue("«Procesado en 32 bits»", !DjMixPlanning.stretchAllowedFormat(0, true))
    }

    @Test
    fun `row 1480 - a measured lead silence belongs to the stream of that duration`() {
        assertTrue(DjMixPlanning.sameStream(213_600L, 214))
        assertTrue(DjMixPlanning.sameStream(213_400L, 214))
        assertTrue("another version of the same id", !DjMixPlanning.sameStream(213_600L, 230))
        assertTrue("unknown duration", !DjMixPlanning.sameStream(213_600L, null))
        assertTrue(!DjMixPlanning.sameStream(213_600L, 0))
        assertTrue("not measured", !DjMixPlanning.sameStream(0L, 214))
    }

    @Test
    fun `the intro beats of a song started on the main player are measured once, only from its first frame`() {
        assertTrue(DjMixPlanning.measureIntroOnMainPlayer(flushedStart = true, positionMs = 0L, naturalSpeed = true, bpmA = null))
        assertTrue(DjMixPlanning.measureIntroOnMainPlayer(flushedStart = true, positionMs = 0L, naturalSpeed = true, bpmA = -1.0))
        assertTrue("measured, a tempo found", !DjMixPlanning.measureIntroOnMainPlayer(true, 0L, true, 128.0))
        assertTrue("measured, no steady beat", !DjMixPlanning.measureIntroOnMainPlayer(true, 0L, true, 0.0))
        assertTrue("an automatic advance does not flush", !DjMixPlanning.measureIntroOnMainPlayer(false, 0L, true, null))
        assertTrue("resumed mid-song", !DjMixPlanning.measureIntroOnMainPlayer(true, 45_000L, true, null))
        assertTrue("the user's speed is not 1.0", !DjMixPlanning.measureIntroOnMainPlayer(true, 0L, false, null))
    }
}
