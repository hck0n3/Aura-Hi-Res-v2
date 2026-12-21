package iad1tya.echo.music.utils

import iad1tya.echo.music.playback.waveseek.WaveSeekDecoder
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1841 (fresh review, owner 2026-12-21): the listen cache keys a YouTube stream `yt-stream-<id>-<itag>`, not the
 * song id, so the ringtone maker and the sound clips never found a song listened to the end and downloaded it again. They now
 * take the same candidates as the waveform ([WaveSeekDecoder.cacheKeyCandidates]).
 */
class RingtoneListenCacheGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the listen keys of the song come first, the song id last`() {
        val keys = setOf("yt-stream-dQw4w9WgXcQ-251", "yt-stream-yt-video-dQw4w9WgXcQ-137", "yt-stream-otherSong12-251")
        assertEquals(listOf("yt-stream-dQw4w9WgXcQ-251", "dQw4w9WgXcQ"), WaveSeekDecoder.cacheKeyCandidates("dQw4w9WgXcQ", keys))
    }

    @Test
    fun `ringtone and sound clips read the listen copy under its own key`() {
        for (f in listOf("utils/RingtoneHelper.kt", "sound/SoundClipSource.kt")) {
            val src = main(f)
            assertTrue(f, src.contains("iad1tya.echo.music.playback.waveseek.WaveSeekDecoder.cacheKeyCandidates("))
            assertTrue(f, src.contains(".setKey(cacheKey)"))
        }
    }
}
