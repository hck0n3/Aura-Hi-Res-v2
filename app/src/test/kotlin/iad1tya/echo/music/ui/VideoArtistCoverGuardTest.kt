package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 1036 (owner 2026-12-09, «en los vídeos cuando yo cambie a canción, si no hay portadas oficiales de esa canción, pon la
 * foto del artista, para no perder calidad de portada»): in song mode the player cover of a video whose only art is a frame of the
 * video is its album's cover, else its artist's photo, asked for at the cover's size. A song with album art, Data Saver, no usable
 * cover or a fixed-size avatar keep today's cover; the offline fallback stays the song's own list file. The URL rules themselves
 * are called with real URLs in [iad1tya.echo.music.ui.player.VideoSongCoverUrlTest].
 */
class VideoArtistCoverGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `only a frame-only video outside Data Saver looks for a cover, and the frame is not loaded before the library answers`() {
        val thumb = main("ui/player/Thumbnail.kt")
        val cover = thumb.substringAfter("val songArtworkUri = ").substringBefore("// The rotating-cover / thermal / perf-mode terms")
        assertTrue(
            "a video whose art is a YouTube frame, never with Data Saver (rows 989/993)",
            cover.contains("val frameOnly = isVideoCover && isVideoFrameCover(songArtworkUri) && !dataSaverForCover"),
        )
        assertTrue(cover.contains("albumId = item.metadata?.album?.id?.takeIf { frameOnly },"))
        assertTrue(cover.contains("artistId = item.metadata?.artists?.firstOrNull()?.id?.takeIf { frameOnly },"))
        assertTrue("row 2282: Apple is asked for the song, under the same gate", cover.contains("song = item.metadata?.takeIf { frameOnly },"))
        assertTrue("Lean mode (registry 395): the library only, no page requests", cover.contains("pages = !iad1tya.echo.music.utils.LeanMode.isOn(),"))
        assertTrue("no cover found = the song's own art", cover.contains("val artworkUriToUse = (videoSongCover as? VideoSongCover.Found)?.url ?: songArtworkUri"))
        assertEquals("one lookup in the cover", 1, Regex("rememberVideoSongCover\\(").findAll(cover).count())
        assertTrue("pending: the plate only, no frame download", cover.contains("if (videoSongCover == VideoSongCover.Pending) {\n                    Box(Modifier.fillMaxSize().background(artworkBackdrop))"))
        assertTrue("searching: the hqdefault frame already on disk", cover.contains("highQuality = highQualityCover && videoSongCover != VideoSongCover.Searching,"))
        assertTrue("the cover's size helper, unchanged", cover.contains("artworkUri = artworkUriToUse?.let { playerCoverUrl(it, dataSaverForCover, lean, coverWindowPx) },"))
        assertTrue("offline: the song's own list file (on disk), not the cover's", cover.contains("listUri = songArtworkUri?.listCoverUrl(),"))
        assertTrue("videos still fill the frame (HALLAZGO-057)", cover.contains("cropArtwork = cropAlbumArt || isVideoCover,"))
        // Each new URL of the cover loads over the image already shown (frame → album cover, small frame → large), never a blank.
        val image = thumb.substringAfter("private fun ThumbnailImage(").substringBefore("/** How many songs ahead")
        assertTrue(image.contains(".placeholderMemoryCacheKey(shownKey)"))
        assertTrue(image.contains("} else {\n                        shownKey = state.result.memoryCacheKey"))
    }

    @Test
    fun `the album cover comes first, each candidate is checked, pages are asked once and only on screen`() {
        val src = main("ui/player/VideoSongCover.kt")
        val resolve = src.substringAfter("suspend fun resolve(").substringBefore("private suspend fun albumPage(")
        val albumRow = resolve.indexOf("database.album(albumId).first()?.album?.thumbnailUrl }\n                    ?.takeIf(::isSizableCover)")
        val albumPage = resolve.indexOf("ask(\"album:\$albumId\", albumId.startsWith(\"MPREb\")) { albumPage(albumId) }")
        val apple = resolve.indexOf("ask(\"apple:\${song.id}\", song.title.isNotBlank()) { appleCover(database, song) }")
        val artistRow = resolve.indexOf("database.artist(artistId).first()?.artist?.thumbnailUrl }\n                    ?.takeIf(::isSizableCover)")
        val artistPage = resolve.indexOf("ask(\"artist:\$artistId\", tvFetchesArtistPhoto(artistId)) { artistPage(artistId) }")
        assertTrue("album row, album page, Apple's store (row 2282), artist row, artist page", albumRow in 0 until albumPage && albumPage < apple && apple < artistRow && artistRow < artistPage)
        assertTrue("every page answer is checked too", resolve.contains("return answer.url?.takeIf { isSizableCover(it) || AppleSongCover.isAppleCover(it) }"))
        // Pages: on screen only, not in Lean mode, a bounded wait (the frame stays), a failure retried after 3 min.
        assertEquals("the network waits for the app on screen, once", 1, Regex("beforeNetwork\\(\\)").findAll(resolve).count())
        assertTrue(src.contains("AppForeground.visible.first { it }"))
        assertTrue(resolve.contains("if (!pages || failed != null && SystemClock.elapsedRealtime() - failed < CanvasAlbumMemo.TIMED_OUT_TTL_MS) {"))
        assertTrue(resolve.contains("val answer = if (left > 0) withTimeoutOrNull(left) { fetch() } else null"))
        assertTrue(src.contains("private const val VIDEO_COVER_PAGE_WAIT_MS = 3_000L"))
        assertTrue("a failure is retried later", resolve.contains("if (answer === FAILED) failedAt[page] = SystemClock.elapsedRealtime()"))
        // Every answer is remembered: a real one for the run, one «for now» (a failure, a page not in time) until the retry window — or
        // until the late page answers — so a cover that reappears never goes through Pending again. In Lean mode only a library hit is
        // final: its «none» shows at once and the library is read again, so a photo saved meanwhile appears.
        assertTrue(resolve.contains("val real = if (pages) complete else answer is VideoSongCover.Found"))
        assertTrue(resolve.contains("answers[key(albumId, artistId, song?.id, pages)] = Memo(answer, real = real, at = startedAt)"))
        assertTrue(src.contains("return memo.real || pages && SystemClock.elapsedRealtime() - memo.at < CanvasAlbumMemo.TIMED_OUT_TTL_MS"))
        assertTrue("a late answer upgrades it", resolve.contains("else scope.launch { if (fetch() !== FAILED) lateAnswers.update { it + (key(albumId, artistId, song?.id, pages) to SystemClock.elapsedRealtime()) } }"))
        assertTrue(src.contains("if ((lateAnswers.value[key] ?: 0L) > memo.at) return false"))
        val composable = src.substringAfter("internal fun rememberVideoSongCover(").substringBefore("internal object VideoSongCoverCache")
        assertTrue("a cover seen before starts from its last answer", composable.contains("else VideoSongCoverCache.answered(album, artist, song?.id, pages) ?: VideoSongCover.Pending,"))
        assertTrue(composable.contains("if (VideoSongCoverCache.settled(album, artist, song?.id, pages)) return@LaunchedEffect"))
        assertTrue("one album page per album per run", src.contains("albumRequests.computeIfAbsent(albumId) { id ->"))
        assertTrue(src.contains("YouTube.album(id, withSongs = false)"))
        assertTrue("a failed album page is forgotten", src.contains("return request.await().also { if (it === FAILED) albumRequests.remove(albumId, request) }"))
        assertTrue("Apple's search never spends the artist page's wait", resolve.contains("deadline = 0L\n            }\n            if (artistId != null) {"))
        assertTrue("one Apple search per song per run", src.contains("appleRequests.computeIfAbsent(song.id) {"))
        assertTrue("a failed one is forgotten", src.contains("return request.await().also { if (it === FAILED) appleRequests.remove(song.id, request) }"))
        assertFalse("nothing logged", src.contains("Timber") || src.contains("AppLogger"))
        val appleSrc = main("ui/player/AppleSongCover.kt")
        assertFalse("nothing logged there either", appleSrc.contains("Timber") || appleSrc.contains("AppLogger"))
        // The shared artist page: one request when it answers; a failure answers null for 3 min, then is asked again (TV included).
        val tv = main("ui/tv/TvArtistPhoto.kt")
        assertTrue("the artist page stays the TV's single request", tv.contains("requests.computeIfAbsent(artistId) { id ->"))
        assertTrue(tv.contains("if (SystemClock.elapsedRealtime() - at >= CanvasAlbumMemo.TIMED_OUT_TTL_MS) {"))
        assertTrue(tv.contains(".also { if (it != null) pages[id] = it else failedAt[id] = SystemClock.elapsedRealtime() }"))
        assertFalse("no immediate re-request", tv.contains("forgetFailure"))
    }
}
