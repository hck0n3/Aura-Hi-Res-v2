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
    fun `only a known video itag is a listen-cache copy of the video, never the song's own audio`() {
        val service = main("playback/MusicService.kt")
        val copy = service.substringAfter("internal fun fullyCachedVideoUri(").substringBefore("}.getOrNull()")
        assertTrue(
            "la copia del disco solo cuenta con un itag de vídeo conocido",
            copy.contains("key.removePrefix(prefix).toIntOrNull() in VideoModePlanning.VIDEO_ITAG_HEIGHTS"),
        )
        // The audio itags the app's own pickers use (YTPlayerUtils.pickNewPipeAudio / AUDIO_ITAG_PREFERENCE, CapturedStream).
        for (audio in listOf(139, 140, 141, 171, 172, 249, 250, 251, 256, 258, 774)) {
            assertFalse("$audio es audio", audio in VideoModePlanning.VIDEO_ITAG_HEIGHTS)
        }
        // Video copies still count: avc, VP9, AV1 and the progressive 22 / 18 (picture and sound).
        for (video in listOf(137, 136, 135, 134, 248, 247, 399, 398, 22, 18)) {
            assertTrue("$video es vídeo", video in VideoModePlanning.VIDEO_ITAG_HEIGHTS)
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
        val teardown = "teardownInstantVideoSwap(\"media item transition\")"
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
    }

    @Test
    fun `the phone card's first-frame flag is per song too, so the next video shows the cover until its picture`() {
        val player = main("ui/newui/AuraPlayer.kt")
        assertTrue(player.contains("var hasFirstVideoFrame by remember(videoUrl, mediaMetadata?.id) { mutableStateOf(false) }"))
        // The effect that sets it must re-run per song as well: a disk copy's URL names only the itag, so two songs at the same
        // itag (or Next while buffering, same player and URL) left it detached and the cover over the playing video for good.
        assertTrue(player.contains("DisposableEffect(playerConnection.player, videoUrl, mediaMetadata?.id) {"))
        assertFalse(player.contains("DisposableEffect(playerConnection.player, videoUrl) {"))
    }
}
