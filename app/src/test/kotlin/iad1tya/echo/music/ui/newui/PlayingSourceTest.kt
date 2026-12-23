package iad1tya.echo.music.ui.newui

import iad1tya.echo.music.cloud.BestSourcePolicy.Source
import iad1tya.echo.music.cloud.CloudSongIds
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2120: the full-screen player says whether the song is the phone's, the cloud's or Aura's streaming. */
class PlayingSourceTest {
    private val phone = "content://media/external/audio/media/42"
    private val cloud = CloudSongIds.of("onedrive", "Music/a.flac")
    private val online = "dQw4w9WgXcQ"

    private fun of(id: String, videoMode: Boolean = false, song: Boolean = false, video: Boolean = false) =
        auraPlayingSource(id, videoMode, songOnDevice = song, videoOnDevice = video)

    @Test
    fun `each song says its own source`() {
        assertEquals(AuraPlayingSource(Source.PHONE, false), of(phone))
        assertEquals(AuraPlayingSource(Source.CLOUD, false), of(cloud))
        assertEquals(AuraPlayingSource(Source.ONLINE, false), of(online))
    }

    @Test
    fun `a download keeps its source and says it is downloaded`() {
        assertEquals(AuraPlayingSource(Source.CLOUD, true), of(cloud, song = true))
        assertEquals(AuraPlayingSource(Source.ONLINE, true), of(online, song = true))
        assertEquals("a phone file is not a download", AuraPlayingSource(Source.PHONE, false), of(phone, song = true))
    }

    @Test
    fun `with the video on only the video's copy counts`() {
        assertEquals(false, of(online, videoMode = true, song = true).downloaded)
        assertEquals(true, of(online, videoMode = true, video = true).downloaded)
        assertEquals("the song alone", false, of(online, video = true).downloaded)
    }

    @Test
    fun `both designs draw it and it is silent while another device plays`() {
        val file = listOf("src/main/kotlin", "app/src/main/kotlin").map { File(it, "com/music/echo/ui/newui/AuraPlayer.kt") }.first { it.exists() }
        val player = file.readText()
        assertTrue(player.contains("mediaMetadata?.id?.takeIf { !remoteActive }?.let { id ->"))
        assertTrue("an export whose file is gone streams", player.contains("exportedFileUriExists(context, exportedUri)"))
        assertTrue("Cast plays its own stream", player.contains("songOnDevice = !castingReal && ("))
        assertTrue("previous design and wide window", player.contains("playingSource?.let { AuraPlayingSourceLine("))
        val from = player.substringAfter("val newDesignFrom: @Composable").substringBefore("val newDesignHeader")
        assertTrue("new design, also without a list or album name", from.contains("if (fromLine != null || source != null) {"))
        assertTrue(from.contains("AuraPlayingSourceLine("))
    }
}
