package iad1tya.echo.music.playback

import org.junit.Assert.assertEquals
import org.junit.Test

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
        assertEquals(-1L, DjMixPlanning.anchoredTailUs(-1L, -1L))
        assertEquals(2_500_000L, DjMixPlanning.anchoredTailUs(2_500_000L, -1L))
        assertEquals(4_000_000L, DjMixPlanning.anchoredTailUs(2_500_000L, 4_000L))
        assertEquals(4_000_000L, DjMixPlanning.anchoredTailUs(-1L, 4_000L))
        assertEquals(6_000_000L, DjMixPlanning.anchoredTailUs(6_000_000L, 4_000L))
    }
}
