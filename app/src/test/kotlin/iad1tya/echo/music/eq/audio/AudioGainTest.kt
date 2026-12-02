package iad1tya.echo.music.eq.audio

import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.abs
import kotlin.math.log10

class AudioGainTest {

    // ── headroomPreampDb ──

    @Test fun headroomNoBoostKeepsUserPreamp() {
        assertEquals(0.0, headroomPreampDb(0.0, listOf(-3.0, -6.0, 0.0)), 1e-9)
    }

    @Test fun headroomSubtractsMaxPositiveGainPlusSafety() {
        // max boost +6 dB → -6 - 1 = -7
        assertEquals(-7.0, headroomPreampDb(0.0, listOf(6.0, 2.0, -3.0)), 1e-9)
    }

    @Test fun headroomKeepsUserPreampOnTop() {
        // user -2, max boost +4 → -2 - 4 - 1 = -7
        assertEquals(-7.0, headroomPreampDb(-2.0, listOf(4.0)), 1e-9)
    }

    @Test fun headroomEmptyBandsKeepsUserPreamp() {
        assertEquals(-1.5, headroomPreampDb(-1.5, emptyList()), 1e-9)
    }

    // ── normalizationMultiplier (attenuate-only) ──

    @Test fun normDisabledIsUnity() {
        assertEquals(1.0f, normalizationMultiplier(5.0, enabled = false), 1e-6f)
    }

    @Test fun normNullLoudnessIsUnity() {
        assertEquals(1.0f, normalizationMultiplier(null, enabled = true), 1e-6f)
    }

    @Test fun normQuietTrackIsNotBoosted() {
        // loudnessDb -6 (below reference) would boost → clamped to unity
        assertEquals(1.0f, normalizationMultiplier(-6.0, enabled = true), 1e-6f)
    }

    @Test fun normLoudTrackIsAttenuated() {
        // loudnessDb +6 → gain -6 dB → 10^(-0.3) ≈ 0.5012
        assertEquals(0.5012f, normalizationMultiplier(6.0, enabled = true), 1e-3f)
    }

    @Test fun normAttenuationIsFloored() {
        // loudnessDb +100 → clamped to -12 dB → 10^(-0.6) ≈ 0.2512
        assertEquals(0.2512f, normalizationMultiplier(100.0, enabled = true), 1e-3f)
    }



    // ── loudnessMakeupDb (target loudness, boost-only part) ──

    @Test fun makeupDisabledIsZero() {
        assertEquals(0.0, loudnessMakeupDb(-6.0, enabled = false), 1e-9)
    }

    @Test fun makeupNullLoudnessIsZero() {
        assertEquals(0.0, loudnessMakeupDb(null, enabled = true), 1e-9)
    }

    @Test fun makeupLoudTrackIsZero() {
        // loudnessDb +6 (above reference) → attenuation handles it, no boost here
        assertEquals(0.0, loudnessMakeupDb(6.0, enabled = true), 1e-9)
    }

    @Test fun makeupQuietTrackIsBoosted() {
        // loudnessDb -2 (just below reference) → +2 dB makeup, fully within the cap.
        assertEquals(2.0, loudnessMakeupDb(-2.0, enabled = true), 1e-9)
    }

    @Test fun makeupIsCappedAtMaxBoost() {
        // loudnessDb -20 would want +20 dB; the DEFAULT cap is +12 dB.
        assertEquals(12.0, loudnessMakeupDb(-20.0, enabled = true), 1e-9)
        // The cap is a parameter, not a constant baked into the maths.
        assertEquals(9.0, loudnessMakeupDb(-20.0, enabled = true, maxBoostDb = 9.0), 1e-9)
    }

    // ── consistency: tracks land at the SAME reference loudness, within the caps ──

    @Test fun everyTrackReachesTheSameReferenceWithinTheCaps() {
        // Net gain (attenuation dB + makeup dB) == -loudnessDb, so a loud master and a quiet track end up at
        // the same perceived volume. Attenuation reaches -12 dB, so the LOUD side is fully levelled; the
        // boost side is limited to +12 dB (see makeupIsCappedAtMaxBoost).
        for (l in -12..12) {
            val ld = l.toDouble()
            val net = 20.0 * log10(normalizationMultiplier(ld, enabled = true).toDouble()) +
                loudnessMakeupDb(ld, enabled = true)
            assertEquals("loudnessDb=$ld", -ld, net, 0.05)
        }
    }

    @Test fun aVeryQuietTrackIsBroughtUpButNotAllTheWay() {
        // The honest limit of the current design, asserted so it can't regress silently: a track more than
        // the cap below reference gets the cap, not full levelling — it ends up quieter than the rest.
        val net = 20.0 * log10(normalizationMultiplier(-20.0, enabled = true).toDouble()) +
            loudnessMakeupDb(-20.0, enabled = true)
        assertEquals(12.0, net, 0.05)   // wants +20, safely gets +12
    }

    // ── effectiveLoudnessDb (no track escapes normalization) ──


    @Test fun effectiveLoudnessPrefersRealThenPerceptualThenDefault() {
        assertEquals(3.0, effectiveLoudnessDb(3.0, 9.0), 1e-9)            // prefer real loudnessDb
        assertEquals(7.0, effectiveLoudnessDb(null, 7.0), 1e-9)          // fall back to perceptual
        assertEquals(DEFAULT_UNKNOWN_LOUDNESS_DB, effectiveLoudnessDb(null, null), 1e-9)
    }

    @Test fun unknownLoudnessIsAttenuatedNotBoosted() {
        // A track with no loudness metadata (common on non-YouTube sources) is treated as a loud master:
        // attenuated, never boosted, so it can't blast louder than the normalized tracks.
        val d = effectiveLoudnessDb(null, null)
        assertTrue("unknown track attenuated", normalizationMultiplier(d, enabled = true) < 1f)
        assertEquals("unknown track not boosted", 0.0, loudnessMakeupDb(d, enabled = true), 1e-9)
    }

    @Test fun playingLoudnessIsFrozenForTheSameTrack() {
        assertTrue(isPlayingLoudnessFrozen("abc", "abc"))
    }

    @Test fun playingLoudnessIsNotFrozenForANewTrack() {
        assertTrue(!isPlayingLoudnessFrozen("next", "abc"))
        assertTrue(!isPlayingLoudnessFrozen("abc", null))
        assertTrue(!isPlayingLoudnessFrozen(null, "abc"))
        assertTrue(!isPlayingLoudnessFrozen(null, null))
    }

    @Test fun likeDownloadLoudnessWouldRaiseVolumeIfAppliedLive() {
        val startedAt = effectiveLoudnessDb(null, null)
        val fromDownload = effectiveLoudnessDb(-2.0, null)
        assertTrue(isPlayingLoudnessFrozen("song", "song"))
        val liveGain = normalizationMultiplier(startedAt, enabled = true)
        val wouldJumpTo = normalizationMultiplier(fromDownload, enabled = true)
        assertTrue("download loudness would have raised volume", wouldJumpTo > liveGain + 1e-3f)
    }

    @Test fun aStoredMeasurementIsStillReadBeforeTheUnknownDefault() {
        // Row 791: nothing measures loudness any more, but a value already in the column is still honoured.
        assertEquals(-4.0, effectiveLoudnessDb(null, null, -4.0), 1e-9)
        assertEquals(3.0, effectiveLoudnessDb(3.0, null, -4.0), 1e-9)
    }

    // ── dbToLinear ──

    @Test fun dbToLinearUnityAtZero() {
        assertEquals(1.0f, dbToLinear(0.0), 1e-6f)
    }

    @Test fun dbToLinearMinusSixIsHalfish() {
        assertEquals(0.5012f, dbToLinear(-6.0), 1e-3f)
    }




}
