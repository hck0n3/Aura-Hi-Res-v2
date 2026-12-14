package iad1tya.echo.music.playback.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log10

/**
 * Row 1229 — the maths of the phone-speaker cap: which index is «80 %», how many dB come off above it (exactly the
 * platform's own dB between the two indices, never a guess), and that at or below it nothing changes.
 */
class SpeakerVolumeCapTest {

    @Test
    fun `the 80 percent index is the highest whose position is at most 80 percent`() {
        assertEquals(80, SpeakerVolumeCap.CAP_PERCENT)
        assertEquals(12, SpeakerVolumeCap.capIndex(0, 15)) // 12/15 = 80 % exactly
        assertEquals(12, SpeakerVolumeCap.capIndex(0, 16)) // 12/16 = 75 %; 13/16 = 81.25 % is over
        assertEquals(20, SpeakerVolumeCap.capIndex(0, 25))
        assertEquals(24, SpeakerVolumeCap.capIndex(0, 30))
        assertEquals(120, SpeakerVolumeCap.capIndex(0, 150))
        assertEquals(13, SpeakerVolumeCap.capIndex(1, 16)) // 1 + floor(15 · 0.8) = 13
        // Brute force over every range: the rule, stated as a position.
        for (min in 0..3) for (max in min + 1..200) {
            val cap = SpeakerVolumeCap.capIndex(min, max)
            assertTrue("$min..$max → $cap", (cap - min) * 100 <= 80 * (max - min))
            assertTrue("$min..$max → $cap is not the highest", (cap + 1 - min) * 100 > 80 * (max - min))
        }
        // An empty or inverted range cuts nothing (no index is above the max).
        assertEquals(0, SpeakerVolumeCap.capIndex(0, 0))
        assertEquals(3, SpeakerVolumeCap.capIndex(5, 3))
    }

    @Test
    fun `above the 80 percent index the cut is the platform's own dB difference`() {
        // e.g. a speaker curve that reads -5.5 dB at index 12 and 0 dB at 15.
        assertEquals(5.5, SpeakerVolumeCap.attenuationDb(15, 12, 0.0, -5.5), 1e-12)
        assertEquals(2.0, SpeakerVolumeCap.attenuationDb(13, 12, -3.5, -5.5), 1e-12)
        // So the level the system applies plus the cut is the 80 % level, at every index above it.
        val curve = doubleArrayOf(-60.0, -40.0, -30.0, -24.0, -19.0, -15.0, -12.0, -10.0, -8.0, -6.5, -5.5, -4.0, -3.0, -2.0, -1.0, 0.0)
        val cap = SpeakerVolumeCap.capIndex(0, 15)
        for (i in cap + 1..15) {
            assertEquals(curve[cap], curve[i] - SpeakerVolumeCap.attenuationDb(i, cap, curve[i], curve[cap]), 1e-12)
        }
    }

    @Test
    fun `at or below the 80 percent index nothing changes`() {
        assertEquals(0.0, SpeakerVolumeCap.attenuationDb(12, 12, -5.5, -5.5), 0.0)
        assertEquals(0.0, SpeakerVolumeCap.attenuationDb(3, 12, -30.0, -5.5), 0.0)
        assertEquals(1f, SpeakerVolumeCap.gainFor(0.0), 0f)
    }

    @Test
    fun `no figure, no cut - never a guessed value`() {
        assertEquals(0.0, SpeakerVolumeCap.attenuationDb(15, 12, null, -5.5), 0.0)
        assertEquals(0.0, SpeakerVolumeCap.attenuationDb(15, 12, 0.0, null), 0.0)
        // A muted 80 % index reads -infinity: no cut rather than silence.
        assertEquals(0.0, SpeakerVolumeCap.attenuationDb(1, 0, -50.0, Double.NEGATIVE_INFINITY), 0.0)
        assertEquals(0.0, SpeakerVolumeCap.attenuationDb(15, 12, Double.NaN, -5.5), 0.0)
        // A flat (fixed-volume) curve, or one that does not rise: nothing to take off, never a boost.
        assertEquals(0.0, SpeakerVolumeCap.attenuationDb(15, 12, 0.0, 0.0), 0.0)
        assertEquals(0.0, SpeakerVolumeCap.attenuationDb(15, 12, -6.0, -5.5), 0.0)
    }

    @Test
    fun `the gain is the cut in linear terms and never above 1`() {
        assertEquals(-5.5, 20 * log10(SpeakerVolumeCap.gainFor(5.5).toDouble()), 1e-5)
        assertEquals(0.5011872f, SpeakerVolumeCap.gainFor(6.0), 1e-6f)
        assertEquals(1f, SpeakerVolumeCap.gainFor(-3.0), 0f)
        assertEquals(1f, SpeakerVolumeCap.gainFor(Double.NaN), 0f)
        assertEquals(1f, SpeakerVolumeCap.gainFor(Double.POSITIVE_INFINITY), 0f)
        for (db in 0..120) {
            val g = SpeakerVolumeCap.gainFor(db.toDouble())
            assertTrue("$db dB → $g", g in 0f..1f)
        }
        assertEquals(1f, SpeakerVolumeCap.sanitize(Float.NaN), 0f)
        assertEquals(1f, SpeakerVolumeCap.sanitize(1.7f), 0f)
        assertEquals(0f, SpeakerVolumeCap.sanitize(-0.2f), 0f)
        assertEquals(0.5f, SpeakerVolumeCap.sanitize(0.5f), 0f)
        assertEquals(5.5, SpeakerVolumeCap.roundedDb(5.4987), 0.0)
    }
}
