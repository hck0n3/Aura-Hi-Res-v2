package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.CrossfadePlanning.TailDecision
import iad1tya.echo.music.playback.audio.FadeOutTracker
import java.io.File
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1586 (owner, 2.0.76-beta5, «punto medio»): automatic mixes start earlier and last longer ONLY over a mastered
 * fade-out of full-energy music; soft endings keep row 208 (the quiet tier fires only inside the fade window).
 */
class FadeOutTierTest {

    private val fade = 6_000L

    // ── the tracker ─────────────────────────────────────────────────────────────────────────────────────────────

    /** One second of music around [levelDb]: blocks alternate 2 dB under and 1 dB over it (a beat every 200 ms). */
    private fun FadeOutTracker.beatSecond(levelDb: Float): Boolean {
        var started = false
        repeat(FadeOutTracker.BLOCKS_PER_SEGMENT) { i ->
            val db = if (i % 2 == 0) levelDb - 2f else levelDb + 1f
            if (onBlock(10f.pow(db / 10f))) started = true
        }
        return started
    }

    /** One second of a smooth level (a sustained chord: no beat). */
    private fun FadeOutTracker.smoothSecond(startDb: Float, endDb: Float): Boolean {
        var started = false
        repeat(FadeOutTracker.BLOCKS_PER_SEGMENT) { i ->
            val db = startDb + (endDb - startDb) * i / FadeOutTracker.BLOCKS_PER_SEGMENT
            if (onBlock(10f.pow(db / 10f))) started = true
        }
        return started
    }

    @Test
    fun `a mastered fade-out of a song with beats is detected a few seconds into the fade`() {
        val t = FadeOutTracker()
        repeat(40) { assertFalse(t.beatSecond(-10f)) }
        var detectedAt = -1
        for (k in 1..20) {
            if (t.beatSecond(-10f - 1.5f * k) && detectedAt < 0) detectedAt = k
        }
        assertTrue("detected at $detectedAt s", detectedAt in 3..6)
        assertTrue(t.fadingOut)
    }

    @Test
    fun `a soft section that is quiet but flat is not a fade-out`() {
        val t = FadeOutTracker()
        repeat(40) { t.beatSecond(-10f) }
        // A sudden drop to a quiet verse, then flat: one big step, not a steady fall.
        repeat(20) { assertFalse(t.beatSecond(-22f)) }
        assertFalse(t.fadingOut)
    }

    @Test
    fun `a final chord ringing out (no beats) is a soft farewell, not a fade-out - row 208`() {
        val t = FadeOutTracker()
        repeat(40) { t.beatSecond(-10f) }
        var db = -10f
        repeat(12) {
            assertFalse(t.smoothSecond(db, db - 2f))
            db -= 2f
        }
        assertFalse(t.fadingOut)
    }

    @Test
    fun `a quiet ballad ending that never was at full level is not a fade-out`() {
        val t = FadeOutTracker()
        repeat(40) { t.beatSecond(-10f) }
        repeat(10) { t.beatSecond(-20f) }
        for (k in 1..15) assertFalse(t.beatSecond(-20f - 1.5f * k))
    }

    @Test
    fun `the episode ends when the music comes back, and a new song starts from nothing`() {
        val t = FadeOutTracker()
        repeat(40) { t.beatSecond(-10f) }
        for (k in 1..8) t.beatSecond(-10f - 1.5f * k)
        assertTrue(t.fadingOut)
        repeat(3) { t.beatSecond(-10f) }
        assertFalse("a dip, not the end", t.fadingOut)
        t.reset()
        for (k in 1..8) assertFalse(t.beatSecond(-10f - 1.5f * k))
    }

    @Test
    fun `a decrescendo into a quiet coda that stays is no longer a fade-out - review of row 1586`() {
        val t = FadeOutTracker()
        repeat(40) { t.beatSecond(-10f) }
        for (k in 1..6) t.beatSecond(-10f - 1.5f * k)
        assertTrue(t.fadingOut)
        repeat(6) { t.beatSecond(-19f) }
        assertFalse("the level settled: a soft ending, row 208", t.fadingOut)
    }

    @Test
    fun `a song known as soft never mixes early - review of row 1586`() {
        val engine = File(root, "app/src/main/kotlin/com/music/echo/playback/CrossfadeEngine.kt").readText()
        assertTrue(engine.contains("djMixGenreOf(player.currentMediaItem?.mediaId) != DjGenreTable.GenreClass.SOFT"))
    }

    // ── the planning decision ───────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `the fade-out tier fires up to twice the fade plus its margin from the end`() {
        assertEquals(12_000L, CrossfadePlanning.fadeOutAimMs(fade))
        assertEquals(14_000L, CrossfadePlanning.fadeOutFireWindowMs(fade))
        val inside = CrossfadePlanning.tailTierDecision(
            silentNow = false, isPlaying = true, durationMs = 240_000L, currentPositionMs = 227_000L,
            silenceDurationMs = 0L, crossfadeDurationMs = fade, fadeOutNow = true,
        )
        assertEquals(TailDecision.Fire, inside)
        // The same moment without a fade-out (a soft ending under −25 dBFS): row 208, it waits for the fade window.
        val soft = CrossfadePlanning.tailTierDecision(
            silentNow = false, isPlaying = true, durationMs = 240_000L, currentPositionMs = 227_000L,
            silenceDurationMs = 0L, crossfadeDurationMs = fade,
        )
        assertEquals(TailDecision.Recheck(7_000L), soft)
        assertEquals(0L, CrossfadePlanning.QUIET_TIER_EXTRA_WINDOW_MS)
    }

    @Test
    fun `an early fade-out rechecks at twice the fade from the end`() {
        val early = CrossfadePlanning.tailTierDecision(
            silentNow = false, isPlaying = true, durationMs = 240_000L, currentPositionMs = 210_000L,
            silenceDurationMs = 0L, crossfadeDurationMs = fade, fadeOutNow = true,
        )
        assertEquals(TailDecision.Recheck(18_000L), early)
        val paused = CrossfadePlanning.tailTierDecision(
            silentNow = false, isPlaying = false, durationMs = 240_000L, currentPositionMs = 230_000L,
            silenceDurationMs = 0L, crossfadeDurationMs = fade, fadeOutNow = true,
        )
        assertEquals(TailDecision.Hold, paused)
    }

    @Test
    fun `the stretched blend follows the music left, between the fade and twice it`() {
        assertEquals(fade, CrossfadePlanning.automaticBlendMs(fade, 13_000L, fadeOutTier = false))
        assertEquals(12_000L, CrossfadePlanning.automaticBlendMs(fade, 14_000L, fadeOutTier = true))
        assertEquals(9_750L, CrossfadePlanning.automaticBlendMs(fade, 10_000L, fadeOutTier = true))
        assertEquals(fade, CrossfadePlanning.automaticBlendMs(fade, 3_000L, fadeOutTier = true))
        assertEquals(fade, CrossfadePlanning.automaticBlendMs(fade, null, fadeOutTier = true))
    }

    // ── the wiring ──────────────────────────────────────────────────────────────────────────────────────────────

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
    }

    private fun main(path: String): String = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the fade-out tier reaches the automatic blend and never a manual one`() {
        val engine = main("playback/CrossfadeEngine.kt")
        val handler = engine.substringAfter("internal fun MusicService.onTailSilenceDetected() {").substringBefore("\n}\n")
        assertTrue(handler.contains("val fadeOutNow = !silentNow && proc.isCurrentlyFadingOut()"))
        assertTrue(handler.contains("fadeOutNow = fadeOutNow,"))
        assertTrue(handler.contains("tailFadeOutFiredId = if (fadeOutNow) player.currentMediaItem?.mediaId else null"))
        assertTrue(handler.contains("\"tier=\${if (silentNow) \"silence\" else if (fadeOutNow) \"fadeout\" else \"quiet\"}"))
        // The tail memory still learns from the silent tier only.
        assertTrue(handler.contains("    if (silentNow) {\n        val dur = player.duration"))
        val schedule = engine.substringAfter("internal fun MusicService.scheduleCrossfade() {")
        assertTrue(schedule.indexOf("tailFadeOutFiredId = null") in 0 until schedule.indexOf("if (highPerformanceModeHint) return"))
        val swap = engine.substringAfter("internal fun MusicService.performCrossfadeSwap() {")
        assertTrue(swap.contains("val fadeOutBlend = !manualSwap && tailFadeOutFiredId != null"))
        assertTrue(swap.indexOf("val fadeOutBlend") < swap.indexOf("crossfadeJob = scope.launch {"))
        assertTrue(swap.contains("var configured = CrossfadePlanning.automaticBlendMs(crossfadeDurationOf(fadingPlayer).toLong(), fpRemaining, fadeOutTier = fadeOutBlend, roomMs = blendRoomMs(crossfadeDurationOf(fadingPlayer)))"))
        assertTrue(swap.contains("fun durInNow() = if (djOn) maxOf(if (outDurMs != null) earlyLeftMs else durOut, crossfadeSettingMs.toLong()).coerceAtMost(configured) else configured"))
        val detector = main("playback/audio/SilenceDetectorAudioProcessor.kt")
        assertTrue(detector.contains("fun isCurrentlyFadingOut(): Boolean = fadeOut.fadingOut"))
        assertTrue(detector.contains("fadeOut.reset() // row 1586"))
    }
}
