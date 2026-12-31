package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1675 — the soft likes are only worth anything if each action records one at its own code path, both profile
 * builders read them, the engine keeps them away from what he marked, and the log names no song. Pinned in source.
 */
class SoftLikeWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun count(text: String, needle: String) = Regex(Regex.escape(needle)).findAll(text).count()

    @Test
    fun `adding one song to a playlist records it on the three add paths`() {
        val dialog = main("ui/menu/AddToPlaylistDialog.kt")
        assertEquals(3, count(dialog, "SoftLikeLog.recordSingle(context, "))
        assertEquals(3, count(dialog, "SoftLikeLog.Source.PLAYLIST) // row 1675"))
    }

    @Test
    fun `a user download of one song records it`() {
        for (path in listOf("ui/menu/SongMenu.kt", "ui/menu/YouTubeSongMenu.kt", "ui/menu/QueueMenu.kt", "ui/newui/AuraPlayer.kt")) {
            assertEquals(path, 1, count(main(path), "SoftLikeLog.Source.DOWNLOAD"))
        }
        val sheet = main("ui/newui/AuraDownloadSheet.kt").substringAfter("fun perform(").substringBefore("when (format) {")
        assertTrue(sheet.contains("SoftLikeLog.singleSong(selection.map { it.id })"))
        assertTrue(sheet.contains("SoftLikeLog.Source.DOWNLOAD"))
    }

    @Test
    fun `sharing records it, link, file and local song`() {
        val sheet = main("ui/newui/AuraShareSheet.kt")
        assertTrue(sheet.substringAfter("fun shareLink() {").substringBefore("fun startExport(").contains("SoftLikeLog.Source.SHARE"))
        assertTrue(sheet.substringAfter("LaunchedEffect(checking) {").substringBefore("Timber.tag(\"SHARE\")").contains("SoftLikeLog.Source.SHARE"))
        val local = main("utils/LocalMediaIntents.kt").substringAfter("fun shareLocalAudio(").substringBefore("fun shareContentUri(")
        assertTrue(local.contains("SoftLikeLog.Source.SHARE"))
    }

    @Test
    fun `opening the lyrics records it, never the card that only peeks`() {
        val player = main("ui/newui/AuraPlayer.kt")
        val open = player.substringAfter("LaunchedEffect(showInlineLyrics) {\n        if (!showInlineLyrics) lyricsFullFromCard = false").substringBefore("\n    }\n")
        assertTrue(open.contains("if (showInlineLyrics && !lyricsOpenSeen) mediaMetadata?.let"))
        assertTrue(player.contains("var lyricsOpenSeen by remember { mutableStateOf(showInlineLyrics) }"))
        assertTrue(open.contains("SoftLikeLog.Source.LYRICS"))
        assertEquals(1, count(player, "SoftLikeLog.Source.LYRICS"))
        val tv = main("ui/tv/TvNowPlaying.kt").substringAfter("LaunchedEffect(showLyrics) {").substringBefore("\n    }\n")
        assertTrue(tv.contains("if (showLyrics && !lyricsOpenSeen) mediaMetadata?.let"))
        assertTrue(main("ui/tv/TvNowPlaying.kt").contains("var lyricsOpenSeen by remember { mutableStateOf(showLyrics) }"))
        assertTrue(tv.contains("SoftLikeLog.Source.LYRICS"))
    }

    @Test
    fun `the service records replays and volume raises from player events, not by polling`() {
        val service = main("playback/MusicService.kt")
        val transition = service.substringAfter("override fun onMediaItemTransition(").substringBefore("currentSongWasReady = ")
        assertTrue(transition.contains("reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT && iad1tya.echo.music.reco.SoftLikeLog.isUserReplay("))
        assertTrue(transition.contains("SoftLikeLog.Source.REPLAY"))
        val seek = service.substringAfter("override fun onPositionDiscontinuity(").substringBefore("/** Row 1675 — who moved the player")
        assertTrue(seek.contains("if (reason == Player.DISCONTINUITY_REASON_SEEK) {"))
        assertTrue(seek.contains("fromMs = djMixHeardMs(oldPosition.mediaItem?.mediaId, oldPosition.positionMs)"))
        assertTrue(seek.contains("toMs = newPosition.positionMs"))
        assertTrue(seek.contains("SoftLikeLog.Source.REPLAY"))
        val volume = service.substringAfter("override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {").substringBefore("val pauseOnMute")
        assertTrue(volume.contains("SoftLikeLog.isUserVolumeRaise("))
        assertTrue("row 1901: the song's own position", volume.contains("positionMs = player.currentPosition,"))
        // Fresh review: a new output's level is never a raise; the app's own seeks (Listen Together, the repeat-all wrap) are no replay;
        // «Pausar historial de escucha» stops every soft like.
        assertTrue(service.split("lastDeviceVolumeSeen = -1 // row 1675 review").size == 3)
        assertTrue(service.contains("appRepeatAllWrapPending = true // row 1675 review"))
        assertTrue(service.contains("if (!appWrap && internalSeekDepth == 0 && iad1tya.echo.music.reco.SoftLikeLog.isUserReplay("))
        assertTrue(File(root, "app/src/main/kotlin/com/music/echo/reco/SoftLikeLog.kt").readText()
            .contains("if (app.dataStore.data.first()[iad1tya.echo.music.constants.PauseListenHistoryKey] == true) return@runCatching"))
        assertTrue(volume.contains("volumeSoftLikedId = volumeItem?.mediaId"))
        assertTrue(volume.contains("SoftLikeLog.Source.VOLUME"))
        assertEquals("the output changes reset the volume baseline time", 2, count(service, "lastOutputChangeAtMs = android.os.SystemClock.elapsedRealtime() // row 1675"))
        val facts = service.substringAfter("private fun softLikeFacts(").substringBefore("private fun recordSoftLike(")
        assertTrue(facts.contains("historyPaused = pauseListenHistoryHint"))
        assertTrue(facts.contains("listenTogetherManager.isInRoom && !listenTogetherManager.isHost"))
        assertTrue(facts.contains("castConnectionHandler?.isCasting?.value == true || onlyShowingMirror"))
        assertTrue(facts.contains("consecutivePlaybackErr > 0"))
    }

    @Test
    fun `both profile builders read the soft likes`() {
        val service = main("playback/MusicService.kt")
        val taste = service.substringAfter("internal suspend fun tasteProfile()").substringBefore("cachedTaste = it")
        assertTrue(taste.contains("SoftLikeLog.read(this@MusicService)"))
        assertTrue(taste.contains("softLikes = softLikes"))
        val home = main("viewmodels/HomeViewModel.kt")
        val refresh = home.substringAfter("private suspend fun refreshTasteProfile()").substringBefore("private fun List<Song>.rankedByTaste()")
        assertTrue(refresh.contains("SoftLikeLog.read(context)"))
        assertTrue(refresh.contains("softLikes = softLikes"))
    }

    @Test
    fun `the engine keeps soft likes away from what he marked and caps them`() {
        val engine = main("reco/AffinityEngine.kt")
        val fold = engine.substringAfter("if (softLikes.isNotEmpty()) {").substringBefore("// B4: seed taste")
        assertTrue(fold.contains("if (s.songId in disliked.songs || s.songId in disliked.softSongs) return@forEach"))
        assertTrue(fold.contains("val id = s.artistId?.takeIf { it.isNotBlank() } ?: return@forEach"))
        assertTrue(fold.contains("if (isDislikedArtist(id, name.orEmpty())) return@forEach"))
        assertTrue(fold.contains("if (id in disliked.softArtists) return@forEach"))
        assertTrue(fold.contains("min(v, SOFT_LIKE_KEY_CAP)"))
        assertTrue(fold.contains("distinctBy { it.songId to SoftLikeLog.dayOf(it.atMs, zone) }"))
    }

    @Test
    fun `the store is per profile, cleared with the history, and logs only the source`() {
        val log = main("reco/SoftLikeLog.kt")
        assertTrue(log.contains("const val FILE_NAME = \"soft_like_log.tsv\""))
        assertTrue(log.contains("File(iad1tya.echo.music.utils.GuestProfile.dir(context.applicationContext.filesDir), FILE_NAME)"))
        val timber = log.lines().filter { it.contains("Timber") && !it.trimStart().startsWith("import") }
        assertEquals(listOf("""                Timber.tag("TASTE").i("TASTE soft like source=%s counted=%b", source.key, added)"""), timber)
        assertTrue(main("ui/screens/settings/PrivacySettings.kt").contains("iad1tya.echo.music.reco.SoftLikeLog.clear(context)"))
    }
}
