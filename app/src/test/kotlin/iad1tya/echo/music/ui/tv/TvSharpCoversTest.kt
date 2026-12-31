package iad1tya.echo.music.ui.tv

import iad1tya.echo.music.ui.newui.AuraCoverChain
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 2380 (owner 2026-12-31): «En el TV no estás prefiriendo las portadas en alta calidad… Si la portada no se encuentra en alta
 * calidad, vas a poner la portada del artista», on every platform.
 */
class TvSharpCoversTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val photo = "https://yt3.googleusercontent.com/abc=w2880-h1200-p-l90-rj"
    private val frame = "https://i.ytimg.com/vi/abcdefghijk/sddefault.jpg?sqp=x"
    private val largeFrame = "https://i.ytimg.com/vi/abcdefghijk/maxresdefault.jpg"

    @Test
    fun `a picture behind the screen is asked at the screen's size, whatever the performance mode`() {
        assertEquals("https://yt3.googleusercontent.com/abc=w1920-h1080-p-l95-rj", tvScreenPicture(photo))
        assertEquals("https://yt3.googleusercontent.com/abc=w1440-h1440-p-l95-rj", tvBackdropPicture(photo, listArt = false))
        assertEquals("Apple's cover as it is", "https://is1-ssl.mzstatic.com/a/1200x1200bb.jpg", tvScreenPicture("https://is1-ssl.mzstatic.com/a/1200x1200bb.jpg"))
    }

    @Test
    fun `a video's frame is asked at 1280x720 first, and its small one stays the way back`() {
        assertEquals(listOf(TvBackdropArt(largeFrame), TvBackdropArt(frame)), tvBackdropSteps(TvBackdropArt(frame)))
        assertEquals(largeFrame, tvBackdropPicture(largeFrame, listArt = false))
        assertEquals("any other picture is asked once", listOf(TvBackdropArt(photo)), tvBackdropSteps(TvBackdropArt(photo)))
        val chain = AuraCoverChain.of(frame, null, { it }, asIs = null, largeFrame = true)
        assertEquals(largeFrame, chain.steps.first())
        assertTrue(chain.steps[1].contains("hqdefault"))
        assertFalse(AuraCoverChain.of(frame, null, { it }, asIs = null).steps.contains(largeFrame))
        assertEquals(listOf(photo), AuraCoverChain.of(photo, null, { it }, asIs = null, largeFrame = true).steps)
    }

    @Test
    fun `a song's card takes its cover, a videos shelf keeps its frames, and a card never asks on its own again`() {
        val cover = main("ui/player/VideoSongCover.kt")
        val card = cover.substringAfter("internal fun rememberSongCover(").substringBefore("internal object PlayingSongCover")
        assertTrue(card.contains("retry = false"))
        assertTrue("Data Saver changes nothing", cover.contains("isVideoFrameCover(url) && PrefsBridge.peek(DataSaverEnabledKey) != true"))
        assertTrue("what plays never waits behind the cards", cover.contains("?: if (retry) search() else cardTurns.withPermit { search() }"))
        val content = main("ui/newui/AuraContent.kt")
        assertTrue(content.contains("if (ownFrame || ratio != 1f || size < AURA_SONG_COVER_FROM) ownUrl"))
        val tiles = main("ui/tv/TvTiles.kt")
        assertTrue(tiles.contains("song = if (isVideoSong) toMediaMetadata() else null,") && tiles.contains("song = if (song.isVideo) toMediaMetadata() else null,"))
        assertTrue(main("ui/tv/TvArtistScreen.kt").contains("ownFrame = ArtistMusicVideos.isVideosShelf(section.title, section.items),"))
        assertTrue(main("ui/tv/TvArtistItemsScreen.kt").contains("ownFrame = videos)"))
        for (page in listOf("ui/tv/TvNowPlaying.kt", "ui/tv/TvShell.kt", "ui/tv/TvArtistInfo.kt")) {
            assertFalse("$page shows the cover found for what plays", main(page).contains("thumbnailUrl = meta.thumbnailUrl"))
        }
    }
}
