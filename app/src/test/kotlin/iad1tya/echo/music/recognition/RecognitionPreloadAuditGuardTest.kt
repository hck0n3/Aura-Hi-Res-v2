package iad1tya.echo.music.recognition

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rows 2170-2172: no wasted second per Shazam query, the right reason when nothing matches, lyrics ready for new songs too. */
class RecognitionPreloadAuditGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun read(path: String) = File(root, path).also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `a request is spaced before it is launched, never after`() {
        val s = read("shazamkit/src/main/kotlin/com/music/shazamkit/Shazam.kt")
        val drain = s.substringAfter("private suspend fun processQueue() {").substringBefore("} finally {\n            // Whatever")
        assertEquals(1, Regex(Regex.escape("enforceRateLimit()")).findAll(drain).count())
        assertTrue(drain.indexOf("enforceRateLimit()") < drain.indexOf("scope.launch {"))
        val execute = s.substringAfter("private suspend fun executeRequest(").substringBefore("private suspend fun performRecognition(")
        assertTrue(execute.contains("if (attempt > 0) enforceRateLimit()"))
        assertEquals(1, Regex(Regex.escape("enforceRateLimit()")).findAll(execute).count())
    }

    @Test
    fun `an answered no match clears an earlier network error`() {
        val s = read("app/src/main/kotlin/com/music/echo/recognition/MusicRecognitionService.kt")
        val branch = s.substringAfter("is RecognitionStatus.NoMatch -> {").substringBefore("}")
        assertTrue(branch.contains("lastNoMatch = outcome") && branch.contains("lastError = null"))
        assertTrue("a later error still wins", s.contains("lastError\n            ?: lastNoMatch"))
    }

    @Test
    fun `new songs get their lyrics after the heads, and a miss is not stored`() {
        val s = read("app/src/main/kotlin/com/music/echo/playback/MusicService.kt")
        assertTrue(s.contains("prefetchUpcomingHeads(planned.map { it.mediaId }, preloadLimit, urlOnlyPreload)\n            preloadNewSongLyrics(planned)"))
        val lyrics = s.substringAfter("private suspend fun preloadNewSongLyrics(").substringBefore("\n    }\n")
        assertFalse("nothing writes that key: the preload would never run", lyrics.contains("ShowLyricsKey"))
        assertTrue("a miss is not asked again on every queue change", lyrics.contains("mediaId in lyricsPreloadMisses") && lyrics.contains("lyricsPreloadMisses += mediaId"))
        assertTrue(lyrics.contains("!plan.preloadLyrics ||"))
        assertTrue(lyrics.contains("takeIf { it.duration > 0 }"))
        assertTrue(lyrics.contains("if (found.lyrics != LyricsEntity.LYRICS_NOT_FOUND) {"))
        assertTrue(lyrics.contains("if (it is CancellationException) throw it"))
    }
}
