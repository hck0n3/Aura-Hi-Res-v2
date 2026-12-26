package iad1tya.echo.music.ui.tv

import iad1tya.echo.music.playback.VideoCompatibility
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1009 (owner 2026-12-08, TV only): a video picked anywhere on the TV — Inicio, search, history, local songs, any
 * list — opens as a video in the full player, also while video mode is still on from the last one; picking the video that is
 * already playing in video mode opens the player instead of pausing it. The phone keeps row 219's «music first».
 * Source-text checks: the player sheet and the listener need a running activity.
 */
class TvVideoPickGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path moved: update this test", f.isFile)
        return f.readText()
    }

    @Test
    fun `row 1009 - a row opens as a video unless its formats already failed on this device`() {
        assertTrue(tvPicksVideo(isVideo = true, id = "tvVideoPickGuard-ok"))
        assertFalse(tvPicksVideo(isVideo = false, id = "tvVideoPickGuard-ok"))
        VideoCompatibility.markIncompatible("tvVideoPickGuard-bad")
        assertFalse("a video known not to play here stays music", tvPicksVideo(isVideo = true, id = "tvVideoPickGuard-bad"))
    }

    @Test
    fun `row 1009 - the playing video opens the player on the TV, the phone keeps pause and resume`() {
        val pick = main("ui/tv/TvVideoPick.kt")
        assertTrue(pick.contains("internal fun tvPicksVideo(isVideo: Boolean, id: String): Boolean = isVideo && !VideoCompatibility.isKnownIncompatible(id)"))
        assertTrue(pick.contains("playArtistMusicVideo(scope, playerConnection, videoId, TvPlayerOpen::request, play)"))
        val shared = main("ui/newui/ArtistMusicVideosUi.kt")
        assertTrue(shared.contains("if (playerConnection.videoMode.value) openPlayer?.invoke() ?: playerConnection.togglePlayPause()"))
        // [play] stays last: the phone's trailing lambda is still the play action (fd57912's compile fix).
        assertTrue(shared.contains("    openPlayer: (() -> Unit)? = null,\n    play: () -> Unit,\n) {"))
        // The phone artist page passes no openPlayer: a tap on the playing video still pauses / resumes it (row 219).
        assertTrue(main("ui/newui/AuraArtistScreen.kt").contains("playArtistMusicVideo(coroutineScope, playerConnection, item.id) {"))
        assertTrue(main("ui/newui/AuraAlbumGridScreens.kt").contains("if (musicVideos) playArtistMusicVideo(scope, playerConnection, item.id, openPlayer, play) else play()"))
    }

    @Test
    fun `row 1009 - MainActivity opens the player for a TV pick and for a new video while video mode stays on`() {
        val activity = main("MainActivity.kt")
        // The open request of the playing video.
        assertTrue(
            activity.contains(
                "LaunchedEffect(tvShell) {\n" +
                    "                    if (tvShell) {\n" +
                    "                        iad1tya.echo.music.ui.tv.TvPlayerOpen.requests.collect {\n" +
                    "                            Timber.tag(\"MainActivity\").i(\"PLAYER_EXPAND tvSameVideo\")\n" +
                    "                            playerBottomSheetState.expandSoft()",
            ),
        )
        // A new queue on another video, on the TV, while video mode is on (a same-id rebuild, a retry or an auto-advance: no).
        assertTrue(activity.contains("val newTrack = mediaItem?.mediaId != lastMediaId"))
        assertTrue(
            activity.contains(
                "if (tvShell && newTrack &&\n" +
                    "                                reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&\n" +
                    "                                mediaItem?.metadata?.isVideoSong == true &&\n" +
                    "                                playerConnection?.videoMode?.value == true\n" +
                    "                            ) {\n" +
                    "                                Timber.tag(\"MainActivity\").i(\"PLAYER_EXPAND tvVideoPick\")\n" +
                    "                                playerBottomSheetState.expandSoft()",
            ),
        )
        // a6ab4d6 (row 770's rule): the listener follows the live ExoPlayer, which the crossfade and the video swap replace.
        assertTrue(activity.contains("playerConnection?.service?.playerFlow"))
        assertTrue(activity.contains("DisposableEffect(playerConnection, playerBottomSheetState, tvShell, livePlayer) {"))
        assertTrue(activity.contains("val player = livePlayer ?: playerConnection?.player ?: return@DisposableEffect onDispose { }"))
    }

    @Test
    fun `row 1009 - every TV place that plays a picked row goes through tvPicksVideo and tvPlayVideo`() {
        val sites = mapOf(
            "ui/tv/TvCollectionScreens.kt" to listOf(
                "if (tvPicksVideo(song.isVideoSong, song.id)) {",
                "tvPlayVideo(scope, playerConnection, song.id) { playFrom(index) }",
                "if (tvPicksVideo(song.song.song.isVideo, song.song.id)) {",
                "tvPlayVideo(scope, playerConnection, song.song.id, playRow)",
                "if (!videos && tvPicksVideo(song.song.isVideo, song.id)) {",
                "tvPlayVideo(scope, playerConnection, song.id) { playFrom(list.indexOfFirst { it.id == song.id }) }",
                // Exported videos: the playing one in video mode opens the player.
                "if (videos && playerConnection.videoMode.value) TvPlayerOpen.request() else playerConnection.togglePlayPause()",
            ),
            "ui/tv/TvHistoryScreen.kt" to listOf(
                "if (tvPicksVideo(song.isVideoSong, song.id)) {",
                "if (tvPicksVideo(event.song.song.isVideo, event.song.id)) {",
                "tvPlayVideo(scope, playerConnection, event.song.id, playDay)",
            ),
            "ui/tv/TvLocalSongsScreen.kt" to listOf(
                "if (tvPicksVideo(song.song.isVideo, song.id)) {",
                "tvPlayVideo(scope, playerConnection, song.id) { playFrom(index) }",
            ),
            "ui/tv/TvLibraryListScreens.kt" to listOf(
                "if (tvPicksVideo(song.song.isVideo, song.id)) {",
                "tvPlayVideo(scope, playerConnection, song.id) { playFrom(songs.indexOfFirst { it.id == song.id }) }",
            ),
            "ui/tv/TvArtistItemsScreen.kt" to listOf(
                "if (tvPicksVideo(song.isVideoSong, song.id)) {",
                "is SongItem -> auraArtistSectionPlaySong(scope, playerConnection, section.musicVideos, item, TvPlayerOpen::request)",
            ),
            // Row 2299: a videos shelf goes through [tvPlayArtistVideo], which opens the video the same way.
            "ui/tv/TvArtistScreen.kt" to listOf("tvPlayArtistVideo("),
            "ui/tv/TvVideoPick.kt" to listOf(
                "if (musicVideos || tvPicksVideo(video.isVideoSong, video.id)) tvPlayVideo(scope, playerConnection, video.id, play) else play()",
            ),
            "ui/tv/TvTiles.kt" to listOf(
                "if (tvPicksVideo(item.isVideoSong, item.id)) {",
                "tvPlayVideo(scope, connection, item.id, play)",
                "if (tvPicksVideo(item.song.isVideo, item.id) && playerConnection != null) {",
            ),
        )
        for ((path, lines) in sites) {
            val src = main(path)
            for (line in lines) assertTrue("$path: $line", src.contains(line))
        }
        // No TV screen calls the shared helper directly (it would pause the playing video instead of opening the player).
        File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty()
            .filter { it.extension == "kt" && it.name != "TvVideoPick.kt" }
            .forEach { assertFalse(it.name, it.readText().contains("playArtistMusicVideo(")) }
    }
}
