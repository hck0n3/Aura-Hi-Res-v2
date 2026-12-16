package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1451 — owner 2026-12-16 (2.0.76-beta1): «en vez de empezar a reproducir las canciones se queda un rato y no
 * las reproduce y se las salta». His shared log had two song changes 5 s apart with no ACT line before them and nothing
 * that said why, and no way to tell a READY song that played silent from one that did not play. These pins keep the lines
 * (ids and numbers only, AGENTS.md rule 4) that answer it in the next shared log.
 */
class SongChangeCauseLogGuardTest {
    private val repoRoot: File =
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")

    private fun main(path: String) = File(repoRoot, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `every song change says its reason`() {
        val service = main("playback/MusicService.kt")
        val transition = service.substringAfter("override fun onMediaItemTransition(").substringBefore("\n    }\n")
        assertTrue(transition.contains("\"TRANSITION id=%s reason=%s pwr=%b\""))
        assertTrue(transition.indexOf("\"TRANSITION id=") in 0 until transition.indexOf("if (onlyShowingMirror) {"))
    }

    @Test
    fun `a ready song logs what can keep it silent`() {
        val service = main("playback/MusicService.kt")
        val ready = service.substringAfter("startReadyPending?.let { (id, atMs) ->").substringBefore("\n        }\n")
        assertTrue(ready.contains("\"START_STATE id=%s vol=%d user=%d muted=%b dj=%b xf=%b supp=%d\""))
        assertTrue(ready.contains("player.playbackSuppressionReason,"))
    }

    @Test
    fun `automatic skips say why`() {
        val service = main("playback/MusicService.kt")
        val skip = service.substringAfter("internal fun skipOnError(wasPlayWhenReady: Boolean = player.playWhenReady) {").substringBefore("\n    }\n")
        assertTrue(skip.indexOf("\"AUTO_SKIP cause=error id=%s errors=%d resume=%b\"") in 0 until skip.indexOf("player.seekTo(nextWindowIndex, C.TIME_UNSET)"))
        val seeded = service.substringAfter("internal fun seedAfterInitialLoad(generation: Int) {").substringBefore("\n    }\n")
        assertTrue(seeded.indexOf("\"AUTO_SKIP cause=seed_after_load manualNext=%b state=%d\"") in 0 until seeded.indexOf("player.seekToNextMediaItem()"))
        val radio = main("playback/RadioContinuationEngine.kt")
        assertTrue(radio.contains("Timber.tag(TAG).i(\"AUTO_SKIP cause=seed_append manualNext=%b state=%d\", advanceIntoRadioRequested, player.playbackState)"))
    }

    @Test
    fun `an outside next or previous played here is logged before the DJ door takes it`() {
        val cb = main("playback/MediaLibrarySessionCallback.kt").substringAfter("override fun onPlayerCommandRequest(")
        val log = cb.indexOf("\"START_CAUSE=external_%s_local from=%s\", transport.name.lowercase(), controller.packageName,")
        assertTrue(log > 0)
        assertTrue(log < cb.indexOf("service.tryExternalManualDjChange(playerCommand)"))
    }

    @Test
    fun `each manual DJ change logs the volume it left`() {
        val engine = main("playback/ManualDjTransitionEngine.kt")
        val fin = engine.substringAfter("} finally {").substringBefore("manualDjJob = self")
        assertTrue(fin.indexOf("\"MANUAL_DJ end id=%s vol=%d current=%b audible=%b samePlayer=%b\"") > fin.indexOf("ManualFadeIn.finalVolume("))
    }
}
