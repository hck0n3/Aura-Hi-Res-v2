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
        assertTrue(ready.contains("logStartState(id, \"start\")"))
        // Row 1455: one formatter, which also counts a manual DJ fade-in that outlived its change.
        val line = service.substringAfter("private fun logStartState(id: String, via: String) {").substringBefore("\n    }\n")
        assertTrue(line.contains("\"START_STATE id=%s via=%s vol=%d user=%d muted=%b dj=%b xf=%b supp=%d\""))
        assertTrue(line.contains("manualDjJob?.isActive == true || manualFadeInJob?.isActive == true,"))
        assertTrue(line.contains("player.playbackSuppressionReason,"))
        assertTrue(line.contains("iad1tya.echo.music.utils.LogRedaction.forLog(id)"))
    }

    @Test
    fun `a song reached by itself logs what can keep it silent too`() {
        val service = main("playback/MusicService.kt")
        val transition = service.substringAfter("override fun onMediaItemTransition(").substringBefore("\n    }\n")
        assertTrue(transition.contains("?.takeIf { reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && !onlyShowingMirror && player.playWhenReady }"))
        assertTrue("already READY (preloaded): at once", transition.contains("if (autoArrival != null && currentSongWasReady) logStartState(autoArrival, \"auto\")"))
        assertTrue("not READY yet: at its first READY", transition.contains("autoStartStatePending = autoArrival?.takeIf { !currentSongWasReady }"))
        val ready = service.substringAfter("autoStartStatePending?.let { id ->").substringBefore("\n            }\n")
        assertTrue(ready.indexOf("autoStartStatePending = null") in 0 until ready.indexOf("logStartState(id, \"auto\")"))
        // START_READY stays one line per song the user started (StartLatencyGuardTest part 6).
        assertTrue(Regex("\"START_READY id=%s ms=%d\"").findAll(service).count() == 1)
    }

    @Test
    fun `a stalled load is its own branch, not a sink error`() {
        val service = main("playback/MusicService.kt")
        val onError = service.substringAfter("override fun onPlayerError(error: PlaybackException) {\n        super.onPlayerError(error)")
        val stuck = onError.indexOf("PlaybackErrorClassifier.isStuckBuffering(error) -> {")
        assertTrue(stuck > onError.indexOf("PlaybackErrorClassifier.isAudioRendererError(error) -> {"))
        assertTrue(onError.substring(stuck).substringBefore("return").contains("logErrorBranch(\"stuck\", mediaId, error)\n                handleStuckBuffering(mediaId)"))
        val handler = main("playback/PlaybackErrorRecovery.kt").substringAfter("internal fun MusicService.handleStuckBuffering(mediaId: String?) {")
            .substringBefore("\n}\n")
        assertTrue(handler.contains("if (free) stuckFreeRetryId = mediaId else incrementRetryCount(mediaId)"))
        assertTrue(handler.contains("\"STUCK id=%s free=%b\", iad1tya.echo.music.utils.LogRedaction.forLog(mediaId), free"))
        assertTrue("same position", handler.contains("internalSeek { player.seekTo(currentIndex, currentPosition) }"))
        for (sinkStep in listOf("player.pause()", "delay(")) assertTrue(sinkStep, !handler.contains(sinkStep))
    }

    @Test
    fun `a failed crossfade song says which and why`() {
        val service = main("playback/MusicService.kt")
        val listener = service.substringAfter("internal val secondaryPlayerListener = object : Player.Listener {").substringBefore("secondaryPlayer?.stop()")
        assertTrue(listener.contains("\"XF_SECONDARY_ERROR id=%s code=%d\", iad1tya.echo.music.utils.LogRedaction.forLog(failedId), error.errorCode"))
        assertTrue(listener.contains("PlaybackErrorClassifier.isExpiredUrlError(error) && songUrlCache[failedId]?.fromNewPipe != false"))
        assertTrue(listener.contains("iad1tya.echo.music.utils.YTPlayerUtils.NewPipeRefusals.note(failedId)"))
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
