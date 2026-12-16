package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.CrossfadeDjFilterAudioProcessor.FilterType
import iad1tya.echo.music.playback.audio.CrossfadeDjSweep
import iad1tya.echo.music.playback.audio.DjOutStyle
import iad1tya.echo.music.playback.audio.DjOutStyles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 1587 (owner, 2.0.76-beta5: «el efecto DJ es muy repetitivo»): the outgoing styles and their filters. */
class DjOutStyleTest {

    @Test
    fun `each style sets the right filter on each side`() {
        assertEquals(FilterType.LOW_PASS, DjOutStyles.outgoingFilter(DjOutStyle.LOW_PASS))
        assertEquals(FilterType.HIGH_PASS, DjOutStyles.outgoingFilter(DjOutStyle.HIGH_PASS))
        // Clean and echo: an open low-pass, the sweep's own start (transparent).
        for (s in listOf(DjOutStyle.CLEAN, DjOutStyle.ECHO)) {
            assertEquals(FilterType.LOW_PASS, DjOutStyles.outgoingFilter(s))
            assertEquals(CrossfadeDjSweep.LOW_PASS_START_HZ, DjOutStyles.outgoingCutoffHz(s, 0.9f), 0f)
        }
        assertEquals(CrossfadeDjSweep.lowPassCutoffHz(0.6f), DjOutStyles.outgoingCutoffHz(DjOutStyle.LOW_PASS_ECHO, 0.6f), 0f)
        // The bright high-pass keeps the bass until the swap, then thins out to 1 kHz.
        assertEquals(20f, DjOutStyles.highPassOutCutoffHz(0f), 0.01f)
        assertTrue(DjOutStyles.highPassOutCutoffHz(0.5f) < 60f)
        assertEquals(DjOutStyles.HIGH_PASS_OUT_END_HZ, DjOutStyles.highPassOutCutoffHz(1f), 0.5f)
        // Never both thin: with the bright high-pass and the clean mix the incoming comes in full band.
        assertEquals(CrossfadeDjSweep.HIGH_PASS_END_HZ, DjOutStyles.incomingCutoffHz(DjOutStyle.HIGH_PASS, 0f), 0f)
        assertEquals(CrossfadeDjSweep.HIGH_PASS_END_HZ, DjOutStyles.incomingCutoffHz(DjOutStyle.CLEAN, 0f), 0f)
        assertEquals(CrossfadeDjSweep.highPassCutoffHz(0f), DjOutStyles.incomingCutoffHz(DjOutStyle.LOW_PASS, 0f), 0f)
    }

    @Test
    fun `the rotation never repeats the last style and uses them all`() {
        val r = DjStyleRotation(kotlin.random.Random(7))
        var prev: DjOutStyle? = null
        val seen = HashSet<DjOutStyle>()
        repeat(200) {
            val s = r.next(hardEnding = false, energetic = false)
            assertNotEquals(prev, s)
            seen += s
            prev = s
        }
        assertEquals(DjOutStyle.values().toSet(), seen)
    }

    @Test
    fun `an abrupt ending always leaves on an echo, and an energetic song is never mixed clean`() {
        val r = DjStyleRotation(kotlin.random.Random(3))
        repeat(100) { assertTrue(r.next(hardEnding = true, energetic = false).echo) }
        repeat(100) { assertNotEquals(DjOutStyle.CLEAN, r.next(hardEnding = false, energetic = true)) }
    }
}
