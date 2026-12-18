package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1061 (owner log 2026-12-09: «Preload: failed to cache format/loudness for … was cancelled»): the preload job is
 * cancelled on purpose whenever the song changes (`preloadJob?.cancel()`), so a cancellation there is not a failure. It is
 * rethrown (coroutines require it) and only a real failure reaches the shared log.
 */
class PreloadCancellationLogGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private val service by lazy {
        File(root, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt")
            .also { assertTrue("MusicService.kt moved", it.isFile) }.readText()
    }

    @Test
    fun `a cancelled preload is rethrown and not logged as a failed loudness cache`() {
        val warn = "Timber.tag(TAG).w(e, \"Preload: failed to cache format/loudness for \$mediaId\")"
        assertEquals("the loudness-cache warning moved or was duplicated", 1, service.split(warn).size - 1)
        assertTrue(
            "a cancellation is logged as a failure again",
            service.contains("}.onFailure { e ->\n                                if (e is CancellationException) throw e\n                                $warn"),
        )
        assertTrue(service.contains("import kotlinx.coroutines.CancellationException"))
        // The cancellation is the designed one: a new track (or a song still starting) cancels the running preload.
        assertTrue(service.contains("preloadJob?.cancel()\n        preloadJob = scope.launch(kotlinx.coroutines.Dispatchers.IO) {"))
    }

    @Test
    fun `row 1650 a cancelled lyrics preload is rethrown too`() {
        val lyricsBlock = service.substringAfter("if (plan.preloadLyrics) {").substringBefore("prefetchUpcomingHeads(")
        assertTrue(
            "the lyrics preload swallows the cancellation again",
            lyricsBlock.contains("Timber.tag(TAG).d(\"Preloaded lyrics for \$mediaId\")\n                            }.onFailure { if (it is CancellationException) throw it }"),
        )
    }
}
