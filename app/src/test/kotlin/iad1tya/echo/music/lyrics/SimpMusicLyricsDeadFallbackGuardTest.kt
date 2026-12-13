package iad1tya.echo.music.lyrics

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1182: SimpMusic lyrics asked a second host (vivi-yt-music-server.onrender.com) after every failure of the main
 * one. That host answers 503 «suspend-by-user» (checked 2026-12-13), so a failure waited for two hosts before the
 * next lyrics source was tried. Only the main host remains.
 */
class SimpMusicLyricsDeadFallbackGuardTest {
    @Test
    fun `only the main SimpMusic lyrics host is asked`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "settings.gradle.kts").isFile }
        val source = File(root, "simpmusic/src/main/kotlin/com/music/simpmusic/SimpMusicLyrics.kt")
            .also { assertTrue("SimpMusicLyrics.kt moved: update this test", it.isFile) }.readText()
        assertFalse(source.contains("FALLBACK_URL"))
        assertFalse(source.contains("https://vivi-yt-music-server.onrender.com"))
        assertTrue(source.contains("private const val BASE_URL = \"https://api-lyrics.simpmusic.org/v1/\""))
        assertTrue(source.contains("val response = client.get(BASE_URL + videoId)"))
        assertTrue(source.contains("}.getOrDefault(emptyList())"))
    }
}
