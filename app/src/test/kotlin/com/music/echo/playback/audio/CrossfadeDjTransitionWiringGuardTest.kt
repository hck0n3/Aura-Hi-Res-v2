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
        // Row 1200 adds «Recuperar agudos» as the factory's last argument; the DJ filter keeps its place.
        assertTrue(service.contains("createRenderersFactory(silenceProcessor, eqProcessor, normProcessor, limiterProcessor, djFilter, highFrequencyRestorer),"))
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
        assertTrue(service.contains("it[iad1tya.echo.music.constants.CrossfadeDjTransitionKey] ?: false"))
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
        // Review 3: the outgoing low-pass follows its own fade to the end; only the incoming side can be released.
        val outSweep = engine.substringAfter("if (djOn) {\n                    djOut?.sweep(").substringBefore("}")
        // Row 1256: on curve 4 the outgoing progress is mapped so the sweep runs while the song is still loud.
        // Row 1587 (owner: «el efecto es muy repetitivo»): the filter of each side follows the transition's rotated style
        // (DjOutStyles; LOW_PASS is the row-1180 sweep), still on the row-1256 mapped progress.
        assertTrue(outSweep.startsWith("DjOutStyles.outgoingFilter(djFade.style), DjOutStyles.outgoingCutoffHz(djFade.style, sweepP))"))
        // Row 2326: with the mix's own volumes the sweep waits until both songs have sounded together.
        assertTrue(engine.contains("val sweepP = if (shape != null) DjOutStyles.shapedSweep(djFade.style, shape.fx(fxOutP)) else CrossfadeMath.djOutgoingSweepProgress(curve, fxOutP)"))
        val inSweep = engine.substringAfter("if (!djInReleased) {").substringBefore("}")
        assertTrue(inSweep.contains("djIn?.sweep(DjOutStyles.incomingFilter(djFade.style), DjOutStyles.incomingCutoffHz(djFade.style, shape?.inFx(djFade.style, fxInP) ?: fxInP))"))
        assertEquals(CrossfadeDjFilterAudioProcessor.FilterType.HIGH_PASS, DjOutStyles.incomingFilter(DjOutStyle.LOW_PASS))
        assertEquals(CrossfadeDjSweep.lowPassCutoffHz(0.3f), DjOutStyles.outgoingCutoffHz(DjOutStyle.LOW_PASS, 0.3f), 0f)
        assertEquals(CrossfadeDjSweep.highPassCutoffHz(0.3f), DjOutStyles.incomingCutoffHz(DjOutStyle.LOW_PASS, 0.3f), 0f)
        assertTrue(!inSweep.contains("djOut"))
        // Switched off at fade time: an incoming filter armed during preparation is released (with its ramp).
        val off = engine.substringAfter("if (!djOn) {").substringBefore("}")
        assertTrue(off.contains("djOut?.stop()") && off.contains("djIn?.stop()"))
        val cleanup = engine.substringAfter("djIn?.sweep(").substringAfter("} finally {").substringBefore("runCatching { cleanupCrossfade() }")
        assertTrue(cleanup.contains("djOut?.stop()") && cleanup.contains("djIn?.stop()"))
        assertTrue(cleanup.contains("runCatching { djInPlayer.removeListener(djReleaseListener) }"))
        // Volume only: no tempo or pitch is ever touched by the transition.
        val loop = engine.substringAfter("val djIn = ").substringBefore("runCatching { cleanupCrossfade() }")
        assertTrue(!loop.contains("playbackParameters") && !loop.contains("setPlaybackSpeed"))
    }

    @Test
    fun `a song change or user seek on the incoming player mid-fade releases its filter only`() {
        // Review 2 of row 1180: nothing cancels the fade job on a skip, so without this the song the user picked
        // stayed high-passed for the rest of the fade. Review 3: only the incoming side lets go (the outgoing keeps its
        // low-pass to the end of its fade), the app's own seeks do not count, and the listener is in place before the
        // fade job starts.
        val swap = engine.substringAfter("internal fun MusicService.performCrossfadeSwap()")
        val added = swap.indexOf("if (djOn) djInPlayer.addListener(djReleaseListener)")
        assertTrue(added >= 0 && added < swap.indexOf("crossfadeJob = scope.launch {"))
        // Review 4: and before the service's own listener, so a skip turns the filter off as early as possible.
        assertTrue(added < swap.indexOf("nextPlayer.addListener(this)"))
        assertTrue(swap.contains("var djInReleased = !djOn"))
        val listener = swap.substringAfter("val djReleaseListener = object : Player.Listener {").substringBefore("if (djOn) djInPlayer.addListener")
        assertTrue(listener.contains("override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = release()"))
        assertTrue(listener.contains("val userSeek = reason == Player.DISCONTINUITY_REASON_SEEK && internalSeekDepth == 0"))
        for (reason in listOf("SKIP", "REMOVE", "AUTO_TRANSITION")) {
            assertTrue(reason, listener.contains("reason == Player.DISCONTINUITY_REASON_$reason"))
        }
        val release = listener.substringAfter("private fun release() {").substringBefore("override fun")
        assertTrue(release.contains("djInReleased = true") && release.contains("djIn?.stop()"))
        assertTrue("the outgoing is not released", !release.contains("djOut"))
        // The app's own seeks are flagged (SponsorBlock is on by default and seeks the live player). Review 4: the
        // flag drops on the next main-thread message, so a seek whose event media3 defers (seekTo inside a listener
        // callback, as in error recovery) is still recognised.
        assertTrue(service.contains("internal fun internalSeek(seek: () -> Unit) {"))
        assertTrue(service.contains("internalSeekHandler.post { internalSeekDepth-- }"))
        assertTrue(service.contains("if (safeTarget > pos) internalSeek { player.seekTo(safeTarget) }"))
        assertTrue(service.contains("internalSeek { player.seekTo(target) }"))
        // No bare app-internal seek left on the live player in the reload and recovery paths, nor in room sync.
        assertEquals(3, Regex("""internalSeek \{ player\.seekTo\((currentIndex|player\.currentMediaItemIndex), currentPosition\) \}""").findAll(service).count())
        val recovery = source("app/src/main/kotlin/com/music/echo/playback/PlaybackErrorRecovery.kt")
        assertEquals(0, Regex("""^\s*player\.seekTo\(""", RegexOption.MULTILINE).findAll(recovery).count())
        val room = source("app/src/main/kotlin/com/music/echo/listentogether/ListenTogetherPlaybackBridge.kt")
        for (target in listOf("hold.position", "fromPosition", "action.positionMs")) {
            assertTrue(target, room.contains("service.internalSeek { player.seekTo($target) }"))
        }
        // A flush while the filter is set stays filtered (a speed or output change mid-sweep must not drop to dry).
        val processor = source("app/src/main/kotlin/com/music/echo/playback/audio/CrossfadeDjFilterAudioProcessor.kt")
        assertTrue(processor.contains("wet = if (filterType != FilterType.OFF) 1.0 else 0.0"))
    }

    @Test
    fun `the switch is always visible next to the crossfade settings and defaults off`() {
        val keys = source("app/src/main/kotlin/com/music/echo/constants/PreferenceKeys.kt")
        assertEquals(1, Regex("""val CrossfadeDjTransitionKey = booleanPreferencesKey\("crossfadeDjTransition"\)""").findAll(keys).count())
        val settings = source("app/src/main/kotlin/com/music/echo/ui/screens/settings/PlayerSettings.kt")
        assertTrue(settings.contains("iad1tya.echo.music.constants.CrossfadeDjTransitionKey,\n        defaultValue = false"))
        // Row 1360 (owner order, beta 2.0.76-beta1): it also rules every manual change with «Transición suave» off, so it is
        // reachable outside the crossfade block, right after it.
        val afterCrossfadeBlock = settings.substringAfter("onClick = { onCrossfadeGaplessChange(!crossfadeGapless) }")
            .substringBefore("// Smooth entry on MANUAL track changes.")
        assertTrue(afterCrossfadeBlock.contains("                }\n                // Row 1360"))
        assertTrue(afterCrossfadeBlock.contains("stringResource(R.string.crossfade_dj_transition)"))
        for (dir in listOf("values", "values-es")) {
            val strings = source("app/src/main/res/$dir/crossfade_dj_strings.xml")
            assertTrue(strings.contains("name=\"crossfade_dj_transition\"") && strings.contains("name=\"crossfade_dj_transition_desc\""))
        }
    }
}
