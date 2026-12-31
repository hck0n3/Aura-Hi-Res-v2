package iad1tya.echo.music.ui.player

import iad1tya.echo.music.models.MediaMetadata
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 2283 (owner 2026-12-26, «solo quiero portadas de alta calidad», «Sí, en los tres lugares»): the mini player, the ground with
 * its colours and the notification show the cover the big player finds for a song uploaded as a video.
 */
class PlayingSongCoverTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun song(id: String) =
        MediaMetadata(id = id, title = "t", artists = emptyList(), duration = 200, thumbnailUrl = "https://i.ytimg.com/vi/$id/sddefault.jpg")

    @Test
    fun `the cover belongs to its own song only`() {
        val cover = "https://is1-ssl.mzstatic.com/image/thumb/a/1200x1200bb.jpg"
        PlayingSongCover.set("one", cover)
        assertEquals(cover, PlayingSongCover.of(song("one")))
        assertEquals("the next song never wears it", song("two").thumbnailUrl, PlayingSongCover.of(song("two")))
        assertNull(PlayingSongCover.of(null))
        PlayingSongCover.set("one", null)
        assertEquals("Data Saver or nothing found: its own picture", song("one").thumbnailUrl, PlayingSongCover.of(song("one")))
    }

    @Test
    fun `the big player's rules and requests, and nothing with Data Saver`() {
        val cache = main("ui/player/VideoSongCover.kt")
        val coverOf = cache.substringAfter("fun coversOf(").substringBefore("private val lateAnswers")
        assertTrue(coverOf.contains("if (!song.isVideoSong || !isVideoFrameCover(song.thumbnailUrl)) return@flow emit(null)"))
        assertTrue("a late or failed page is asked again while the song plays", coverOf.contains("} while (awaitBetter(album, artist, song.id, answer))"))
        assertTrue("never asked off screen", coverOf.contains("{ AppForeground.visible.first { it } }"))
        assertFalse("row 2380: Lean mode too (a TV has it on by itself)", coverOf.contains("LeanMode"))
        assertTrue(main("playback/MusicService.kt").contains("val covers = if (dataSaver) kotlinx.coroutines.flow.flowOf(null)\n            else iad1tya.echo.music.ui.player.VideoSongCoverCache.coversOf(database, song)"))
        assertTrue("row 2380: a television too", main("playback/MusicService.kt").contains("            if (song == null) return@collectLatest\n            val covers"))
    }

    @Test
    fun `the mini, the grounds and the session show it, and the song's colours follow`() {
        val of = "iad1tya.echo.music.ui.player.PlayingSongCover.of(mediaMetadata)"
        assertEquals("the pill's ground and its cover", 2, Regex(Regex.escape(of)).findAll(main("ui/newui/AuraShell.kt")).count())
        assertTrue(main("ui/newui/AuraQueue.kt").contains("thumbnailUrl = $of,"))
        assertTrue(main("ui/newui/AuraPlayer.kt").contains("rememberAuraGround(mediaMetadata?.id, $of)"))
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("AuraBloomCache.recolor(this@MusicService, song.id, url)"))
        assertTrue("without a cover the session keeps the player itself", service.contains("if (!notificationLyricsHint && sessionCover == null) {"))
        assertTrue("an extraction of the old picture never comes back over it", main("ui/newui/AuraBloom.kt").contains("if (mediaId in recolored) return"))
        val session = main("playback/LyricsLineSessionPlayer.kt")
        assertTrue("never on the next song", session.contains("cover?.takeIf { it.first == wrapped.currentMediaItem?.mediaId }"))
        assertFalse(session.contains("replaceMediaItem"))
        assertTrue(session.contains("LineProxy(private val target: Player.Listener) : ForwardingPlayerListener(target)"))
    }
}
