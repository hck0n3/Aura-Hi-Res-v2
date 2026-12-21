package iad1tya.echo.music.playback

import iad1tya.echo.music.eq.audio.DEFAULT_UNKNOWN_LOUDNESS_DB
import iad1tya.echo.music.eq.audio.dbToLinear
import iad1tya.echo.music.eq.audio.loudnessMakeupDb
import iad1tya.echo.music.eq.audio.normalizationMultiplier
import iad1tya.echo.music.playback.audio.UpwardLeveling
import java.io.File
import kotlin.math.log10
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1760 (owner 2026-12-21): with «Volumen seguro» off, quiet songs are raised to the loud ones and loud songs are never touched.
 */
class UpwardLevelingTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    /** Volumen seguro's gain for a loudness, exactly as applyAndFreezeLoudness builds it. */
    private fun safeGain(loudnessDb: Double): Float =
        normalizationMultiplier(loudnessDb, enabled = true) * dbToLinear(loudnessMakeupDb(loudnessDb, enabled = true))

    private fun boostDbFor(loudnessDb: Double) = 20 * log10(UpwardLeveling.boostFromSafeVolumeGain(safeGain(loudnessDb)).toDouble())

    @Test
    fun `quiet songs are raised to the loud ones, loud songs are left alone`() {
        val t = UpwardLeveling.TARGET_LOUDNESS_DB
        assertEquals("a quiet song comes up to the target", t - 0.0, boostDbFor(0.0), 0.01)
        assertEquals(t - 4.1, boostDbFor(4.1), 0.01)
        assertEquals("very quiet: capped like Volumen seguro (row 152)", UpwardLeveling.MAX_BOOST_DB, boostDbFor(-20.0), 0.01)
        for (loud in listOf(t, 6.33, 6.92, 9.0, 14.0, 30.0)) {
            assertEquals("loud $loud: unity", 1f, UpwardLeveling.boostFromSafeVolumeGain(safeGain(loud)), 0f)
        }
        assertEquals("never below unity", 0.0, UpwardLeveling.boostDb(20.0), 0.0)
    }

    @Test
    fun `a song without a known loudness is never raised`() {
        assertTrue(DEFAULT_UNKNOWN_LOUDNESS_DB >= UpwardLeveling.TARGET_LOUDNESS_DB)
        assertEquals(1f, UpwardLeveling.boostFromSafeVolumeGain(safeGain(DEFAULT_UNKNOWN_LOUDNESS_DB)), 0f)
        assertEquals("the DJ trim still sees the guess as a guess", DEFAULT_UNKNOWN_LOUDNESS_DB,
            UpwardLeveling.levelledLoudnessDb(DEFAULT_UNKNOWN_LOUDNESS_DB), 0.0)
        assertEquals(1f, UpwardLeveling.boostFromSafeVolumeGain(0f), 0f)
        assertEquals(1f, UpwardLeveling.boostFromSafeVolumeGain(Float.NaN), 0f)
    }

    @Test
    fun `the boost matches the loudness for every value, past the 12 dB clamp too`() {
        var l = -30.0
        while (l <= 30.0) {
            assertEquals("loudness $l", UpwardLeveling.boostDb(l), boostDbFor(l), 0.01)
            l += 0.5
        }
    }

    @Test
    fun `every place that sets the level goes through applyLevel`() {
        val svc = main("playback/MusicService.kt")
        val xf = main("playback/CrossfadeEngine.kt")
        val apply = svc.substringAfter("internal fun applyLevel(").substringBefore("\n    }\n")
        assertTrue("Volumen seguro on: its gain, as before", apply.contains("eq.applySafeVolume(true, safeVolumeAppliedGain(safeGain))"))
        assertTrue("Modo Fidelidad levels nothing (row 902)", apply.contains("if (fidelityModeHint || !known) 1f"))
        assertTrue("a loud song keeps the stage off", apply.contains("eq.applySafeVolume(boost > 1f, boost)"))
        // Only the switch-off branch and Modo Fidelidad still write a fixed unity; nothing is gated on Volumen seguro alone.
        for (src in listOf(svc, xf)) {
            assertFalse(src.contains("if (safeVolumeEnabledHint) playerEqProcessors"))
            assertFalse(src.contains("applySafeVolume(true, safeVolumeAppliedGain(mult * makeup))"))
        }
        assertTrue(svc.contains("applyLevel(currentEqProcessor, safeVolumeEnabledHint, gain * makeup)"))
        assertEquals(2, Regex("applyLevel\\(playerEqProcessors\\[sec], safeVolumeEnabledHint, mult \\* makeup\\)").findAll(xf).count())
        assertEquals(2, Regex("known = lastNormalizedId == player\\.currentMediaItem\\?\\.mediaId\\)").findAll(svc).count())
        // The hidden «audioNormalization» key (no switch) cannot turn the levelling off.
        assertFalse(svc.contains("it[AudioNormalizationKey] ?: true"))
        assertFalse(xf.contains("it[AudioNormalizationKey] ?: true"))
        // Review fixes: a song not levelled yet never keeps the previous song's raise, a crossfade freezes only the incoming
        // song's own gain, and the stage vetoes offload outside Modo Fidelidad (the raise would be inaudible otherwise).
        assertTrue(svc.contains("applyLevel(currentEqProcessor, false, 1f, known = false)"))
        assertTrue(xf.contains("            lastNormalizedId = incomingIdNow\n        }\n    }"))
        assertTrue(svc.contains("(it[SafeVolumeEnabledKey] ?: true) || !(it[iad1tya.echo.music.constants.FidelityModeKey] ?: false)"))
        assertTrue(svc.contains("if (safeVolumeEnabledHint || fidelityModeHint || !normalizationEnabledHint) loudnessDb"))
        val dj = main("playback/DjMixEngine.kt")
        assertEquals(2, Regex("inLoudnessDb = inId\\?\\.let \\{ loudnessHintCache\\[it] }\\?\\.let\\(::heardLoudnessDb\\),").findAll(dj).count())
    }
}
