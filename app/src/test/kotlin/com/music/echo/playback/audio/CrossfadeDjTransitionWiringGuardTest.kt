package iad1tya.echo.music.playback.audio

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1180 («Transición DJ») — wiring, as a source guard. Pins what makes the filter reach the speaker: it sits in
 * BOTH sink routes (the int16 chain and the float takeover), the fade loop drives it on each player's own clock and
 * always lets go, it is armed before the incoming player decodes, it sits before the EQ's limiter, it is never armed under «Modo Fidelidad», the switch defaults ON, and the fade itself (gains,
 * timing, the album-in-order and gapless skips) is untouched.
 */
class CrossfadeDjTransitionWiringGuardTest {

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun source(path: String): String =
        File(repoRoot, path).also { assertTrue("$path moved: update this test", it.isFile) }.readText()

    private val service by lazy { source("app/src/main/kotlin/com/music/echo/playback/MusicService.kt") }
    private val engine by lazy { source("app/src/main/kotlin/com/music/echo/playback/CrossfadeEngine.kt") }

    @Test
    fun `one filter per player, before the EQ and its limiter, in the int16 chain and in the float route`() {
        // Review: the gate is Modo Fidelidad only, so the switch and the crossfade toggle are read when a fade arms
        // the filter, not once per track when the player is built.
        assertTrue(service.contains("CrossfadeDjFilterAudioProcessor { !fidelityModeHint }"))
        assertTrue(service.contains("createRenderersFactory(silenceProcessor, eqProcessor, normProcessor, limiterProcessor, djFilter),"))
        assertTrue(service.contains("playerDjFilters[player] = djFilter"))
        // Review: the filter feeds the EQ, whose -1 dBFS limiter (eq/, protected) must come after it.
        assertTrue(
            service.contains(
                "silenceProcessor,\n                            djFilter, // row 1180: before the EQ, whose -1 dBFS limiter must follow the filter\n" +
                    "                            eqProcessor,",
            ),
        )
        assertTrue(
            service.contains(
                "ToFloatPcmAudioProcessor(),\n" +
                    "                                    djFilter, // row 1180: the same filter on the float route, before the EQ's limiter\n" +
                    "                                    eqProcessor,",
            ),
        )
        assertTrue(service.contains("it[iad1tya.echo.music.constants.CrossfadeDjTransitionKey] ?: true"))
    }

    @Test
    fun `the incoming filter is armed before the secondary player decodes anything`() {
        val prepare = engine.substringAfter("val sec = createExoPlayer(isSecondary = true)")
        val arm = prepare.indexOf("playerDjFilters[sec]?.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.highPassCutoffHz(0f))")
        assertTrue("the incoming filter must be armed in the secondary's preparation", arm >= 0)
        for (decode in listOf("sec.prepare()", "sec.setMediaItems(", "sec.seekTo(")) {
            val at = prepare.indexOf(decode)
            assertTrue("$decode must come after the filter is armed", at < 0 || at > arm)
        }
        assertTrue(prepare.substring(0, arm).contains("if (crossfadeDjHint && !fidelityModeHint) {"))
    }

    @Test
    fun `the fade loop sweeps each side on its own clock and always lets go`() {
        assertTrue(engine.contains("val djOn = crossfadeDjHint && !fidelityModeHint"))
        assertTrue(engine.contains("val djOut = fadingPlayer?.let { playerDjFilters[it] }"))
        assertTrue(engine.contains("val djIn = playerDjFilters[player]"))
        val sweeps = engine.substringAfter("if (djOn) {").substringBefore("}")
        assertTrue(sweeps.contains("djOut?.sweep(CrossfadeDjFilterAudioProcessor.FilterType.LOW_PASS, CrossfadeDjSweep.lowPassCutoffHz(outP))"))
        assertTrue(sweeps.contains("djIn?.sweep(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, CrossfadeDjSweep.highPassCutoffHz(inP))"))
        // Switched off at fade time: an incoming filter armed during preparation is released (with its ramp).
        val off = engine.substringAfter("if (!djOn) {").substringBefore("}")
        assertTrue(off.contains("djOut?.stop()") && off.contains("djIn?.stop()"))
        val cleanup = engine.substringAfter("djIn?.sweep(").substringAfter("} finally {").substringBefore("runCatching {")
        assertTrue(cleanup.contains("djOut?.stop()") && cleanup.contains("djIn?.stop()"))
        // Volume only: no tempo or pitch is ever touched by the transition.
        val loop = engine.substringAfter("val djIn = ").substringBefore("runCatching { cleanupCrossfade() }")
        assertTrue(!loop.contains("playbackParameters") && !loop.contains("setPlaybackSpeed"))
    }

    @Test
    fun `the switch lives under the crossfade settings and defaults on`() {
        val keys = source("app/src/main/kotlin/com/music/echo/constants/PreferenceKeys.kt")
        assertEquals(1, Regex("""val CrossfadeDjTransitionKey = booleanPreferencesKey\("crossfadeDjTransition"\)""").findAll(keys).count())
        val settings = source("app/src/main/kotlin/com/music/echo/ui/screens/settings/PlayerSettings.kt")
        assertTrue(settings.contains("iad1tya.echo.music.constants.CrossfadeDjTransitionKey,\n        defaultValue = true"))
        val crossfadeBlock = settings.substringAfter("if (crossfadeEnabled) {").substringBefore("// Smooth entry on MANUAL track changes.")
        assertTrue(crossfadeBlock.contains("stringResource(R.string.crossfade_dj_transition)"))
        for (dir in listOf("values", "values-es")) {
            val strings = source("app/src/main/res/$dir/crossfade_dj_strings.xml")
            assertTrue(strings.contains("name=\"crossfade_dj_transition\"") && strings.contains("name=\"crossfade_dj_transition_desc\""))
        }
    }
}
