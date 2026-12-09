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
        assertTrue("no cover found = the song's own art", cover.contains("val artworkUriToUse = (videoSongCover as? VideoSongCover.Found)?.url ?: songArtworkUri"))
        assertEquals("one lookup in the cover", 1, Regex("rememberVideoSongCover\\(").findAll(cover).count())
        assertTrue("pending: the plate only, no frame download", cover.contains("if (videoSongCover == VideoSongCover.Pending) {\n                    Box(Modifier.fillMaxSize().background(artworkBackdrop))"))
        assertTrue("searching: the hqdefault frame already on disk", cover.contains("highQuality = highQualityCover && videoSongCover != VideoSongCover.Searching,"))
        assertTrue("the cover's size helper, unchanged", cover.contains("artworkUri = artworkUriToUse?.let { playerCoverUrl(it, dataSaverForCover, lean, coverWindowPx) },"))
        assertTrue("offline: the song's own list file (on disk), not the cover's", cover.contains("listUri = songArtworkUri?.listCoverUrl(),"))
        assertTrue("videos still fill the frame (HALLAZGO-057)", cover.contains("cropArtwork = cropAlbumArt || isVideoCover,"))
    }

    @Test
    fun `the album cover comes first, each candidate is checked, pages are asked once and only on screen`() {
        val src = main("ui/player/VideoSongCover.kt")
        val resolve = src.substringAfter("suspend fun resolve(").substringBefore("private suspend fun albumPageCover(")
        val albumRow = resolve.indexOf("database.album(albumId).first()?.album?.thumbnailUrl }\n                    ?.takeIf(::isSizableCover)")
        val albumPage = resolve.indexOf("albumPageCover(albumId)?.takeIf(::isSizableCover)")
        val artistRow = resolve.indexOf("database.artist(artistId).first()?.artist?.thumbnailUrl }\n                    ?.takeIf(::isSizableCover)")
        val artistPage = resolve.indexOf("TvArtistPageCache.page(artistId)?.artist?.thumbnail?.takeIf(::isSizableCover)")
        assertTrue("album row, album page, artist row, artist page", albumRow in 0 until albumPage && albumPage < artistRow && artistRow < artistPage)
        assertEquals("the network waits for the app on screen", 2, Regex("beforeNetwork\\(\\)").findAll(resolve).count())
        assertTrue(src.contains("AppForeground.visible.first { it }"))
        assertTrue("YouTube Music albums only", resolve.contains("if (albumId.startsWith(\"MPREb\")) {"))
        assertTrue("artist channels only (the TV's rule)", resolve.contains("if (tvFetchesArtistPhoto(artistId)) {"))
        assertTrue("one album page per album per run", src.contains("albumRequests.computeIfAbsent(albumId) { id ->"))
        assertTrue(src.contains("YouTube.album(id, withSongs = false)"))
        assertTrue("one answer per album / artist per run", src.contains("answers[key(albumId, artistId)] = answer"))
        assertFalse("nothing logged", src.contains("Timber") || src.contains("AppLogger"))
        assertTrue("the artist page stays the TV's single request", main("ui/tv/TvArtistPhoto.kt").contains("requests.computeIfAbsent(artistId) { id ->"))
    }
}
