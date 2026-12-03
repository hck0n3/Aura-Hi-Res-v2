package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03: «cuando estoy reproduciendo algo sale muy simple de fondo: no quiero el color, quiero la portada del
 * artista así como lo hace Spotify». The TV player's ground is the artist's photo full-bleed (the cover when there is none),
 * crossfaded, under flat gradients; never a blur, one network request per artist per run.
 */
class TvPlayerBackdropGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `only a YouTube Music channel is asked for its photo`() {
        assertTrue(tvFetchesArtistPhoto("UCabc"))
        assertTrue(tvFetchesArtistPhoto("FEmusic_library_privately_owned_artist_x"))
        assertFalse(tvFetchesArtistPhoto("LA12345"))
        assertFalse(tvFetchesArtistPhoto(""))
    }

    @Test
    fun `the player's ground is the artist's photo, else the cover, crossfaded and never blurred`() {
        val player = main("ui/tv/TvNowPlaying.kt")
        assertTrue(player.contains("val artistPhoto = rememberTvArtistPhoto(mediaMetadata?.artists?.firstOrNull()?.id)"))
        assertTrue(player.contains("val backdropUrl = artistPhoto ?: mediaMetadata?.thumbnailUrl"))
        assertTrue(player.contains("if (!showVideo) TvPlayerBackdrop(url = backdropUrl)"))
        val backdrop = player.substringAfter("private fun TvPlayerBackdrop(").substringBefore("internal const val TV_PLAYER_BACKDROP_WIDTH_PX")
        assertTrue(backdrop.contains("animationSpec = tween(TV_BACKDROP_FADE_MS),"))
        assertTrue(backdrop.contains(".data(shown.resize(TV_PLAYER_BACKDROP_WIDTH_PX, TV_PLAYER_BACKDROP_HEIGHT_PX))"))
        assertFalse(backdrop.contains("blur"))
        // The stored photo first; the network once per artist per run, hit or miss.
        val photo = main("ui/tv/TvArtistPhoto.kt")
        assertTrue(photo.contains("return stored ?: fetched"))
        assertTrue(photo.contains("!TvArtistPhotoCache.tried.add(id)"))
        assertTrue(photo.contains("withContext(Dispatchers.IO)"))
        assertFalse("nothing logged", photo.contains("Timber") || photo.contains("AppLogger"))
    }
}
