package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 1036 (owner 2026-12-09, «en los vídeos cuando yo cambie a canción, si no hay portadas oficiales de esa canción, pon la
 * foto del artista, para no perder calidad de portada»): in song mode the player cover of a video whose only art is a frame of the
 * video is the artist's photo, asked for at the cover's size; a song with album art, an unknown photo or a fixed-size avatar keep
 * today's cover, and the offline fallback stays the song's own list file.
 */
class VideoArtistCoverGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `only a video with a frame for art asks for the artist photo, and only a sizable photo replaces the frame`() {
        val thumb = main("ui/player/Thumbnail.kt")
        val cover = thumb.substringAfter("val songArtworkUri = ").substringBefore("ThumbnailImage(")
        assertTrue(
            "the photo is looked up only for a video whose art is a video frame",
            cover.contains("val frameOnlyArtistId = item.metadata?.artists?.firstOrNull()?.id\n                    ?.takeIf { isVideoCover && isVideoFrameCover(songArtworkUri) }"),
        )
        assertTrue(
            "the shared, cached lookup (library first, one artist page per artist per run); no photo = the song's own art",
            cover.contains("val artworkUriToUse = iad1tya.echo.music.ui.tv.rememberTvArtistPhoto(frameOnlyArtistId)\n                    ?.takeIf(::isSizableArtistPhoto) ?: songArtworkUri"),
        )
        assertEquals("one lookup in the cover", 1, Regex("rememberTvArtistPhoto\\(").findAll(cover).count())
        val image = thumb.substringAfter("val songArtworkUri = ").substringAfter("ThumbnailImage(").substringBefore(")\n")
        assertTrue("the cover's size helper, unchanged", image.contains("artworkUri = artworkUriToUse?.let { playerCoverUrl(it, dataSaverForCover, lean, coverWindowPx) },"))
        assertTrue("offline: the song's own list file (on disk), not the photo's", image.contains("listUri = songArtworkUri?.listCoverUrl(),"))
        assertTrue("videos still fill the frame (HALLAZGO-057)", image.contains("cropArtwork = cropAlbumArt || isVideoCover,"))
    }

    @Test
    fun `a frame is a YouTube video image, and a photo counts only when the cover size can be asked for`() {
        val thumb = main("ui/player/Thumbnail.kt")
        assertTrue(thumb.contains("internal fun isVideoFrameCover(url: String?): Boolean =\n    url != null && (url.contains(\"ytimg.com\") || url.contains(\"img.youtube.com\"))"))
        assertTrue(thumb.contains("internal fun isSizableArtistPhoto(url: String): Boolean =\n    url.contains(\"googleusercontent.com\") && url.resizePlayerCover(PLAYER_COVER_MAX_PX) != url"))
        // resizePlayerCover leaves a yt3.ggpht avatar (fixed size) as it is: such a photo is never used.
        val utils = main("ui/utils/YouTubeUtils.kt")
        assertTrue(utils.contains("if (this.contains(\"yt3.ggpht.com\")) {"))
    }

    @Test
    fun `the photo lookup stays cached per artist and logs nothing`() {
        val photo = main("ui/tv/TvArtistPhoto.kt")
        assertTrue(photo.contains("var fetched by remember(artistId) { mutableStateOf(artistId?.let { TvArtistPageCache.cached(it)?.tvPhoto() }) }"))
        assertTrue(photo.contains("requests.computeIfAbsent(artistId) { id ->"))
        assertTrue(!photo.contains("Timber") && !photo.contains("AppLogger"))
    }
}
