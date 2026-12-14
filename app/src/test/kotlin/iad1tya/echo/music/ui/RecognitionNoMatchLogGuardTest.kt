package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AGENTS.md rule 4: WARN reaches the shared app.log and LogRedaction does not strip titles or artists, so the
 * recognition "no confident match" line keeps only the count of searched songs.
 */
class RecognitionNoMatchLogGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    @Test
    fun `the no-match warning carries no recognised title or artist`() {
        val file = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/recognition/RecognitionScreen.kt")
        assertTrue("RecognitionScreen.kt moved: update this test", file.isFile)
        val source = file.readText()
        val start = source.indexOf("Timber.w(\"Recognition: no confident YouTube Music match")
        assertTrue("the no-match warning is gone", start >= 0)
        val call = source.substring(start, source.indexOf('\n', start))
        assertTrue(call.contains("songs.size)"))
        assertFalse(call.contains("result.title"))
        assertFalse(call.contains("result.artist"))
        assertFalse(call.contains("%s"))
    }

    @Test
    fun `no recognition log line carries a title or an artist`() {
        val source = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/recognition/RecognitionScreen.kt").readText()
        var from = 0
        while (true) {
            val start = Regex("""Timber\.[iwe]\(""").find(source, from)?.range?.first ?: break
            val end = source.indexOf(")\n", start).takeIf { it > 0 } ?: source.length
            val call = source.substring(start, end)
            for (leak in listOf("result.title", "result.artist", "song.title", "song.artists")) {
                assertFalse("rule 4: $leak in $call", call.contains(leak))
            }
            from = start + 1
        }
        assertTrue(source.contains("Timber.i(\"Recognition Play: resolved -> videoId=%s\", song.id)"))
    }

    @Test
    fun `the recognition service and its foreground service log no title or artist`() {
        // Owner 2026-12-13 (row 1126): the Success line wrote the recognised title and artist to app.log at INFO.
        for (path in listOf(
            "app/src/main/kotlin/com/music/echo/recognition/RecognitionForegroundService.kt",
            "app/src/main/kotlin/com/music/echo/recognition/MusicRecognitionService.kt",
        )) {
            val file = File(root, path)
            assertTrue("$path moved: update this test", file.isFile)
            val source = file.readText()
            var from = 0
            var calls = 0
            while (true) {
                val start = Regex("""Timber(?:\.tag\([^)]*\))?\.[iwe]\(""").find(source, from)?.range?.first ?: break
                val end = source.indexOf(")\n", start).takeIf { it > 0 } ?: source.length
                val call = source.substring(start, end)
                for (leak in listOf(".title", ".artist", "result.album")) {
                    assertFalse("rule 4: $leak in $call", call.contains(leak))
                }
                calls++
                from = start + 1
            }
            assertTrue("no persisted log line found in $path", calls > 0)
        }
    }
}
