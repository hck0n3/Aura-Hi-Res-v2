package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1048 (owner, phone, beta7): (1) «Automática» in «Calidad de vídeo» looped between an error and the song and never
 * showed the picture; (2) in a list of videos the first one played, every next one stayed black with only the song.
 *
 * (1) The merged audio sub-source of a video item carries the item's `yt-video-<id>` cache key, so the song's audio is cached
 * as `yt-stream-yt-video-<id>-<audio itag>`; «Automática» took any complete copy under that prefix as the video. The hard cap
 * of video retries was also reset by the rebuild of the SAME song between two tries.
 * (2) The track change released the instant-video player AFTER its video branch had already started the next video's
 * seamless entry (URL cache hit, listen cache): cancelled with neither publish nor rebuild; and the card kept the previous
 * video's «first frame shown», so it stayed black instead of showing the cover.
 */
class VideoAutoQualityLoopGuardTest {
    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")
    }

    private fun main(path: String): String {
        val f = File(repoRoot, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path se movió — actualiza este test", f.isFile)
        return f.readText()
    }

    @Test
    fun `a listen-cache copy of the video is never the song's own audio, and any real video copy still counts`() {
        val service = main("playback/MusicService.kt")
        val copy = service.substringAfter("internal fun fullyCachedVideoUri(").substringBefore("}.getOrNull()")
        assertTrue(
            "una copia con itag de audio nunca cuenta como el vídeo",
            copy.contains("key.removePrefix(prefix).toIntOrNull() !in VideoModePlanning.AUDIO_ONLY_ITAGS"),
        )
        // Review: an allowlist of the ladder's itags refused the InnerTube fallback's copies (HFR, VP9/AV1 HDR…), so
        // «Solo sin conexión» lost the offline replay of a video that is on the disk.
        assertFalse(copy.contains("in VideoModePlanning.VIDEO_ITAG_HEIGHTS"))
        // The audio itags the app's own pickers use (YTPlayerUtils.pickNewPipeAudio / AUDIO_ITAG_PREFERENCE, CapturedStream).
        for (audio in listOf(139, 140, 141, 171, 172, 249, 250, 251, 256, 258, 774)) {
            assertTrue("$audio es audio", audio in VideoModePlanning.AUDIO_ONLY_ITAGS)
        }
        // Video copies still count: every itag of the ladder (avc, VP9, AV1, muxed 22 / 18) and those outside it.
        for (video in VideoModePlanning.VIDEO_ITAG_HEIGHTS.keys + listOf(298, 299, 302, 303, 308, 315, 264, 266, 571)) {
            assertFalse("$video es vídeo", video in VideoModePlanning.AUDIO_ONLY_ITAGS)
        }
    }

    @Test
    fun `the give-up memory and the hard cap of video retries are cleared only on a real track change`() {
        val service = main("playback/MusicService.kt")
        val transition = service.substringAfter("override fun onMediaItemTransition(").substringBefore("\n    override fun ")
        assertTrue(transition.contains("val trackChanged = previousMediaId != mediaItem?.mediaId"))
        assertTrue(
            "rehacer la misma canción entre dos intentos no borra el tope",
            transition.contains(
                "if (mediaItem != null && trackChanged && mediaItem.mediaId != videoModeMediaId) {\n" +
                    "            videoCoordinator.clearVideoGiveUp(mediaItem.mediaId)",
            ),
        )
        assertEquals("un solo sitio automático borra el «me rendí»", 1, Regex("clearVideoGiveUp\\(").findAll(service).count())
        val coordinator = main("playback/VideoModeCoordinator.kt")
        val retry = coordinator.substringAfter("internal fun retryVideoWithAnotherFormat(").substringBefore("private fun disarmVideoModeKeepAudio(")
        assertTrue(retry.contains("if (totalTries > VideoFormatFallback.HARD_TRY_CAP) {"))
        assertTrue(retry.contains("videoFallbackGaveUp.add(mediaId)"))
    }

    @Test
    fun `a track change releases the old instant-video player before the next video's entry starts, never after`() {
        val service = main("playback/MusicService.kt")
        val transition = service.substringAfter("override fun onMediaItemTransition(").substringBefore("\n    override fun ")
        // Review 2: a rebuild of the SAME song (error recovery, Opus refetch, quality change) keeps the entry the user asked for.
        val teardown = "teardownInstantVideoSwap(\"media item transition\", keepOnDemandEntry = !trackChanged)"
        assertEquals("una sola liberación por cambio de pista", 1, Regex(Regex.escape(teardown)).findAll(transition).count())
        val release = transition.indexOf(teardown)
        val nextVideo = transition.indexOf("videoCoordinator.applyVideoToCurrent(armModeWhenReady = true)")
        assertTrue(release >= 0 && nextVideo >= 0)
        assertTrue("liberar DESPUÉS cancelaba la entrada del vídeo siguiente: negro y solo audio", release < nextVideo)
        assertTrue(release < transition.indexOf("if (_videoMode.value && mediaItem != null) {"))
    }

    @Test
    fun `the speculative gates never cancel the video entry the user asked for`() {
        // Review: sheet collapsed, screen off or network lost/metered during the entry window cancelled it with neither
        // publish nor rebuild — video mode on, sound only, the same black as (2).
        val service = main("playback/MusicService.kt")
        val teardown = service.substringAfter("internal fun teardownInstantVideoSwap(").substringBefore("    // ── SEAMLESS FIRST ENTRY")
        val keep = teardown.indexOf("if (keepOnDemandEntry && seamlessEntryJob?.isActive == true) return")
        assertTrue(keep >= 0)
        assertTrue("se respeta antes de cancelar o liberar nada", keep < teardown.indexOf("seamlessEntryJob?.cancel()"))
        assertTrue(keep < teardown.indexOf("releaseInstantVideoPlayer(reason)"))
        for (reason in listOf("player sheet collapsed", "screen off", "network lost or metered")) {
            assertTrue(reason, service.contains("teardownInstantVideoSwap(\"$reason\", keepOnDemandEntry = true)"))
        }
        // A real track change, exit, Cast or crossfade still cancels it (their own path owns the picture).
        assertEquals(3, Regex("keepOnDemandEntry = true").findAll(service).count())
        // Review 2, music first: an entry kept alive with the network lost must not end in a rebuild onto a stream that cannot
        // load (the song stops) — back to the song with the usual notice; a copy on disk still plays.
        val coordinator = main("playback/VideoModeCoordinator.kt")
        val fallback = coordinator.substringAfter("val tookOver = service.beginSeamlessVideoSwap(id, url, isMuxed) {").substringBefore("if (tookOver) return")
        val offline = fallback.indexOf("!service.hasLiveInternetConnection()")
        assertTrue(offline >= 0)
        assertTrue(fallback.contains("!url.startsWith(MusicService.LISTEN_CACHE_VIDEO_URL)"))
        assertTrue(offline < fallback.indexOf("disarmVideoModeKeepAudio()"))
        assertTrue(fallback.indexOf("disarmVideoModeKeepAudio()") < fallback.indexOf("swapToVideoRebuild(id, url, isMuxed)"))
        assertTrue(fallback.contains("R.string.video_unavailable_back_to_audio"))
        // Review 3: the live capability check alone is optimistic (tunnel, captive portal) — the pre-player's own connectivity
        // error also keeps the song. Review 4: NOT the network flow's value, whose first read needs VALIDATED (false on a VPN).
        assertTrue(fallback.contains("(service.seamlessEntryLostNetwork() || !service.hasLiveInternetConnection())"))
        assertFalse(fallback.contains("isNetworkConnected"))
        // Review 4: and the TV still rebuilds, as before this beta.
        assertTrue(
            fallback.contains(
                "(service.seamlessEntryLostNetwork() || !service.hasLiveInternetConnection()) &&\n" +
                    "                        !iad1tya.echo.music.utils.DeviceForm.isTelevision(service)\n",
            ),
        )
        val listener = service.substringAfter("private val instantVideoPlayerListener = object : Player.Listener {").substringBefore("\n    }\n")
        assertTrue(listener.contains("if (PlaybackErrorClassifier.isConnectivityFailure(error)) {\n                seamlessEntryConnectivityFailed = true"))
        assertTrue(listener.contains("seamlessEntryFailedNetwork = runCatching { connectivityManager.activeNetwork }.getOrNull()"))
        // Review 4: a passing handover error (Wi-Fi → data) does not hold once the active network is another one.
        assertTrue(
            service.contains(
                "seamlessEntryConnectivityFailed && runCatching { connectivityManager.activeNetwork }.getOrNull() == seamlessEntryFailedNetwork",
            ),
        )
        val entry = service.substringAfter("internal fun beginSeamlessVideoSwap(").substringBefore("seamlessEntryJob = scope.launch {")
        assertTrue("cada entrada empieza limpia", entry.contains("seamlessEntryConnectivityFailed = false"))
        assertTrue(service.contains("\"\$LISTEN_CACHE_VIDEO_URL\$itag\" to (itag in MUXED_VIDEO_ITAGS)"))
    }

    @Test
    fun `the next video of a list that finds no stream goes back to the song, never video mode with no picture`() {
        // Review: with video mode already on (the sticky branch of a track change) the failure skipped the disarm.
        val coordinator = main("playback/VideoModeCoordinator.kt")
        val apply = coordinator.substringAfter("internal fun applyVideoToCurrent(").substringBefore("internal data class ResolvedVideo(")
        val failure = apply.substringAfter("if (resolved == null) {").substringAfter("markVideoFormatIncompatible(id)")
            .substringBefore("if (!armModeWhenReady) {")
        // Review 3: the TV keeps its previous behaviour in this beta (owner's rule) — the disarm and notice are the phone's.
        assertTrue(
            failure.contains(
                "if (armModeWhenReady && snapshot.videoModeOn && !iad1tya.echo.music.utils.DeviceForm.isTelevision(service)) {\n                        ",
            ),
        )
        assertTrue(failure.contains("disarmVideoModeKeepAudio()"))
        assertTrue("el aviso de siempre", failure.contains("R.string.video_unavailable_back_to_audio"))
        // A lost network says nothing about the video's formats: never mark it incompatible for good.
        assertTrue(apply.contains("val networkFailed = !service.hasLiveInternetConnection() || outcome.innerTubeError is java.io.IOException"))
        // Review 4: the TV keeps its previous behaviour in this beta (owner's rule): it still marks.
        assertTrue(apply.contains("if (!networkFailed || iad1tya.echo.music.utils.DeviceForm.isTelevision(service)) markVideoFormatIncompatible(id)"))
        // Review 3: InnerTube's «no internet» is a StreamResolutionException CAUSED by the connectivity error (not an
        // IOException), and a tunnel / captive portal still has the INTERNET capability — the cause chain decides too.
        assertTrue(apply.contains("outcome.innerTubeError?.let { PlaybackErrorClassifier.isConnectivityCause(it) } == true"))
        val classifier = main("playback/PlaybackErrorClassifier.kt")
        assertTrue(classifier.contains("fun isConnectivityCause(error: Throwable): Boolean {"))
        assertTrue("recorre la cadena de causas", classifier.substringAfter("fun isConnectivityCause(").contains("cause = cause.cause"))
    }

    @Test
    fun `the card, the full screen and the mini keep the cover until the next video's first frame, per song`() {
        // One rule for the three phone surfaces (review 2: the full screen and the mini still showed black). Per URL AND per
        // song: a disk copy's URL names only the itag, so two songs at the same itag (or Next while buffering, same player and
        // URL) left the flag stale. A 0 size (the video renderer stopped) brings the cover back, as on the TV.
        val helper = main("ui/newui/AuraVideoFirstFrame.kt")
        assertTrue(helper.contains("internal fun rememberVideoFirstFrameShown(player: Player, videoUrl: String?, songId: String?): Boolean {"))
        assertTrue(helper.contains("var shown by remember(videoUrl, songId) { mutableStateOf(false) }"))
        assertTrue(helper.contains("DisposableEffect(player, videoUrl, songId) {"))
        assertTrue("un decodificador caliente ya pintó (fila 148)", helper.contains("shown = player.videoSize.width > 0"))
        assertTrue(helper.contains("override fun onRenderedFirstFrame() {\n                shown = true"))
        assertTrue(helper.contains("override fun onVideoSizeChanged(videoSize: VideoSize) {\n                shown = videoSize.width > 0"))
        val player = main("ui/newui/AuraPlayer.kt")
        assertTrue(
            "la tarjeta",
            player.contains("val hasFirstVideoFrame = rememberVideoFirstFrameShown(playerConnection.player, videoUrl, mediaMetadata?.id)"),
        )
        val immersive = player.substringAfter("private fun AuraImmersiveVideo(").substringBefore("if ((inPipMode || controlsVisible) && title != null) {")
        assertTrue("pantalla completa", immersive.contains("if (!rememberVideoFirstFrameShown(playerConnection.player, videoUrl, mediaMetadata?.id)) {"))
        assertTrue(immersive.indexOf("PlayerVideoSurface(") < immersive.indexOf("rememberVideoFirstFrameShown("))
        val shell = main("ui/newui/AuraShell.kt")
        assertTrue("mini", shell.contains("val miniVideoFrameShown = rememberVideoFirstFrameShown(playerConnection.player, videoUrl, mediaMetadata?.id)"))
        assertTrue(shell.contains("if (!(videoMode && !videoUrl.isNullOrEmpty() && shouldBindVideoSurface) || !miniVideoFrameShown) {"))
        // No surface keeps its own per-URL-only flag.
        assertFalse(player.contains("var hasFirstVideoFrame by remember(videoUrl)"))
    }
}
