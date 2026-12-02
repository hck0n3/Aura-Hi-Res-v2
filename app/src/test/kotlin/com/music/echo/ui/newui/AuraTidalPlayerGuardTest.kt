package iad1tya.echo.music.ui.newui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-02 («reproductor estilo Tidal»): one quality badge for every track and a calmer ground. */
class AuraTidalPlayerGuardTest {

    private fun badge(codec: String?, bits: Int?, rate: Int?): String? =
        auraQualityBadge(codec, bits, rate, hiRes = (bits != null && bits >= 24) || (rate != null && rate > 48_000))

    @Test
    fun `MAX is the old hi-res verdict`() {
        assertEquals("MAX", badge("FLAC", 24, 96_000))
        assertEquals("MAX", badge("FLAC", 24, 44_100))
        assertEquals("MAX", badge("FLAC", 16, 96_000))
        assertEquals("MAX", badge(null, null, 192_000))
    }

    @Test
    fun `CD only for lossless at a known 16 bit and 44_1 to 48 kHz`() {
        assertEquals("CD", badge("FLAC", 16, 44_100))
        assertEquals("CD", badge("FLAC", 16, 48_000))
        assertEquals("CD", badge("ALAC", 16, 44_100))
        assertEquals("CD", badge("RAW", 16, 44_100))
        assertEquals("a depth not reported yet is not claimed", "FLAC", badge("FLAC", null, 44_100))
        assertEquals("a lossy codec is never CD", "OPUS", badge("OPUS", 16, 48_000))
    }

    @Test
    fun `anything else says its codec, so the badge is always there`() {
        assertEquals("OPUS", badge("OPUS", null, 48_000))
        assertEquals("AAC", badge("MP4A", null, 44_100))
        assertEquals("AAC", badge("MP4A-LATM", null, 44_100))
        assertEquals("MP3", badge("MPEG", null, 44_100))
        assertNull("nothing known, nothing invented", badge(null, null, null))
    }

    @Test
    fun `the player ground keeps a third of the motion and loops more slowly`() {
        assertTrue(AURA_PLAYER_GROUND_MOTION > 0f && AURA_PLAYER_GROUND_MOTION < 1f)
        assertEquals(28_000, auraGroundMotionPeriodMs(28_000, 1f))
        assertEquals(80_000, auraGroundMotionPeriodMs(28_000, 0.35f))
        assertTrue(auraGroundMotionPeriodMs(90_000, AURA_PLAYER_GROUND_MOTION) > 90_000)
        assertEquals("never divides by zero", 900_000, auraGroundMotionPeriodMs(90_000, 0f))
    }
}
