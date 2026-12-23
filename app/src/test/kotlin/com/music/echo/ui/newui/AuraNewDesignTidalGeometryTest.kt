package iad1tya.echo.music.ui.newui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.ui.component.tidalSliderSegments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 1020 (owner 2026-12-09, «quiero que en el reproductor en pantalla completa todo sea igual hasta esos mínimos
 * detalles»): the new design's player placed and drawn where TIDAL's is on his five screenshots (1080 × 2520 px, 2.625 px/dp).
 * The numbers are the measurements; a refactor that moves them moves the picture.
 */
class AuraNewDesignTidalGeometryTest {

    private fun near(expected: Float, actual: Dp, tolerance: Float = 0.6f) =
        assertTrue("expected ≈$expected dp, got $actual", kotlin.math.abs(actual.value - expected) <= tolerance)

    @Test
    fun `on his phone every block lands on Tidal's`() {
        // 411.4 × 960 dp window; the docked bar under the body is ~80 dp.
        val l = auraTidalPlayerLayout(411.43.dp, 960.dp, 880.dp, coverRoom = 20.dp, transportHeight = 64.dp)
        near(185f, l.slotTop)                  // cover top y 538 px = 205 dp, minus the 20 dp shadow room
        near(403.4f, l.slotHeight)             // the 363.4 dp cover (x 64–1017) plus the room above and below
        near(69.3f, l.coverToTitle)            // title capitals start at y 1739
        near(17.4f, l.titleToSlider)           // the rail's centre at y 1969
        near(-5.8f, l.timesShift)              // the times' digits centred at y 2035.5
        near(17.8f, l.timesToTransport)        // the transport centred at y 2202
        near(29.05f, l.transportSidePadding)   // five equal slots, centres x 169 … 911
    }

    @Test
    fun `a short window moves the stack up and the cover gives way, never under the title`() {
        val l = auraTidalPlayerLayout(411.43.dp, 960.dp, 700.dp, coverRoom = 20.dp, transportHeight = 64.dp)
        assertTrue(l.slotHeight < 403.dp)
        assertTrue("the shadow room never reaches the title", l.coverToTitle >= 0.dp)
        val small = auraTidalPlayerLayout(360.dp, 640.dp, 568.dp, coverRoom = 20.dp, transportHeight = 56.dp)
        assertTrue(small.titleToSlider >= 4.dp && small.timesToTransport >= 4.dp)
        assertTrue(small.slotHeight > 40.dp)
    }

    @Test
    fun `a larger font grows the text blocks and the stack still ends above the docked bar`() {
        // Review 2026-12-09 (registry 870, «nada cortado»): font scale 1.3 → title 31.2 + 7 + artist 26 dp, times 19.5 dp.
        val body = 880.dp
        val l = auraTidalPlayerLayout(
            411.43.dp, 960.dp, body, coverRoom = 20.dp, transportHeight = 64.dp,
            titleRowHeight = 64.2.dp, timesLineHeight = 19.5.dp,
        )
        near(19.5f, l.timesHeight, 0.01f)
        val stackBottom = l.slotTop + l.slotHeight + l.coverToTitle + 64.2.dp + l.titleToSlider + 48.dp +
            l.timesHeight + l.timesToTransport + 64.dp + 6.dp
        assertTrue("the stack ends at $stackBottom, past the body", stackBottom.value <= body.value + 0.5f)
        // Never smaller than Tidal's blocks, and equal inputs give an equal layout (the CompositionLocal compares by value).
        assertEquals(
            auraTidalPlayerLayout(411.43.dp, 960.dp, body, coverRoom = 20.dp, transportHeight = 64.dp),
            auraTidalPlayerLayout(411.43.dp, 960.dp, body, coverRoom = 20.dp, transportHeight = 64.dp, titleRowHeight = 40.dp, timesLineHeight = 10.dp),
        )
    }

    /** A pane [w] × [h] dp: status bar 28 + header 58, docked row 65 + navigation bar 24, title block 51 + the chips row 48. */
    private fun pane(w: Dp, h: Dp, lyrics: Boolean = false, video: Boolean = false) = auraPanePlayerLayout(
        paneWidth = w, bodyHeight = h - 89.dp, headerBottom = 86.dp, coverRoom = 20.dp, transportHeight = 64.dp,
        titleRowHeight = 99.dp, timesLineHeight = 15.dp, lyricsOpen = lyrics, video = video,
    )

    private fun AuraTidalPlayerLayout.end() = slotTop + slotHeight + coverToTitle + 99.dp + titleToSlider + 48.dp +
        timesHeight + timesToTransport + 64.dp + 6.dp + spareHeight

    @Test
    fun `row 2090 - no hole anywhere in the player pane of a foldable or a tablet, in any posture`() {
        // The owner's Fold open and upright, tablets on their side and upright, a small tablet, a desktop window.
        for ((w, h) in listOf(832 to 750, 750 to 832, 1280 to 800, 800 to 1280, 1480 to 924, 924 to 1480, 600 to 960, 1920 to 1080)) {
            val width = auraWidePlayerPaneWidth(w.dp, h.dp, 52.dp, 114.dp)
            for (video in listOf(false, true)) {
                val l = pane(width, h.dp, video = video)
                val what = "$w x $h video=$video: $l"
                // A shared rest leaves its last part under the transport.
                near((h - 89).toFloat(), l.end() + if (l.spareHeight > 0.dp) 0.dp else l.coverToTitle, 0.6f)
                assertTrue(what, l.slotTop + 20.dp - 86.dp <= 34.dp)
                assertTrue(what, l.coverToTitle <= 24.dp && l.titleToSlider <= 28.dp && l.timesToTransport <= 32.dp)
                assertTrue(what, l.spareHeight == 0.dp || l.spareHeight >= AURA_PANE_SPARE_MIN)
                if (!video) assertTrue("the cover fills the pane, $what", l.slotHeight - 40.dp >= width - 48.dp - 12.dp)
            }
        }
    }

    @Test
    fun `row 2090 - a tall pane shows the next songs, the lyrics take all the room, and nothing overlaps in a short one`() {
        assertTrue(pane(304.dp, 1280.dp).spareHeight > 500.dp)
        val lyrics = pane(304.dp, 1280.dp, lyrics = true)
        near(86f, lyrics.slotTop)
        near(0f, lyrics.spareHeight)
        near(1191f, lyrics.end())
        // The last song with no lyrics card: nothing to show there, so the blocks share the room and nothing is left blank under them.
        val last = auraPanePlayerLayout(300.dp, 743.dp, 86.dp, 20.dp, 64.dp, 99.dp, 15.dp, lyricsOpen = false, canFillSpare = false)
        assertEquals(0.dp, last.spareHeight)
        assertTrue("$last", last.coverToTitle <= 28.dp)
        // Dragged wide on a short window: the cover gives way, the buttons stay above the docked row.
        val short = pane(620.dp, 700.dp)
        near(611f, short.end())
        assertTrue(short.slotHeight > 40.dp)
    }

    @Test
    fun `the times read like Tidal's`() {
        assertEquals("00:08", auraTidalTime(8_000))
        assertEquals("05:06", auraTidalTime(306_000))
        assertEquals("00:00", auraTidalTime(0))
        assertEquals("1:02:05", auraTidalTime(3_725_000))
    }

    @Test
    fun `the centre label says everything Aura knows about the stream, and nothing it does not`() {
        assertEquals("MAX · FLAC · 24 BIT · 96 KHZ · 2100 KBPS", auraStreamQualityLabel("FLAC", 24, "96 kHz", 2_100_000, "MAX"))
        assertEquals("AAC · 44.1 KHZ · 96 KBPS", auraStreamQualityLabel("MP4A-LATM", null, "44.1 kHz", 96_000, "AAC"))
        assertEquals("CD · FLAC · 16 BIT · 44.1 KHZ", auraStreamQualityLabel("FLAC", 16, "44.1 kHz", null, "CD"))
        assertEquals("OPUS", auraStreamQualityLabel("OPUS", null, null, 0, "OPUS"))
        assertNull(auraStreamQualityLabel(null, null, null, null, null))
    }

    @Test
    fun `the bar clears a gap round the thumb and runs end to end`() {
        // 6 dp clear on each side of the 8 dp thumb: 10 dp from its centre.
        val mid = tidalSliderSegments(1000f, 0.5f, 26f)
        assertEquals(0f, mid[0]); assertEquals(474f, mid[1]); assertEquals(526f, mid[2]); assertEquals(1000f, mid[3])
        val start = tidalSliderSegments(1000f, 0f, 26f)
        assertTrue("at 0 nothing is played", start[1] <= start[0])
        assertEquals(26f, start[2])
    }
}
