package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1280 (owner 2026-12-14, «verifica que la app está bien optimizada en batería, temperatura… y que funcione lo mejor
 * posible en gama baja, media o alta»): local files and Hi-Res FLAC were buffered 200 s like a stream, because the generic
 * DefaultLoadControl setters also set media3 1.11.1's local-playback values; with min == max and time over size the 64 MB cap never
 * applied. Streaming keeps the SimpMusic model of row 209.
 */
class LocalFileBufferGuardTest {
    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")
    }

    private fun loadControl(): String {
        val f = File(repoRoot, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt")
        assertTrue("MusicService.kt se movió — actualiza este test", f.isFile)
        return f.readText().substringAfter(".setLoadControl(\n                DefaultLoadControl.Builder()").substringBefore(".build(),")
    }

    @Test
    fun `only the streaming and local setters are used, never the generic ones`() {
        val lc = loadControl()
        // A generic setter would copy the streaming values onto local playback again (Builder.build in media3 1.11.1).
        assertFalse(lc.contains(".setBufferDurationsMs("))
        assertFalse(lc.contains(".setPrioritizeTimeOverSizeThresholds("))
        assertTrue(lc.contains(".setBufferDurationsMsForStreaming("))
        assertTrue(lc.contains(".setPrioritizeTimeOverSizeThresholdsForStreaming(true)"))
    }

    @Test
    fun `streaming keeps min equal to max and its start gates (row 209)`() {
        val streaming = loadControl().substringAfter(".setBufferDurationsMsForStreaming(").substringBefore(".setTargetBufferBytes(")
        assertTrue(Regex("""\n\s+maxBufferMs,""").findAll(streaming).count() == 2)
        assertTrue(streaming.contains("if (useSmallBuffer) 400 else 700,"))
        assertTrue(streaming.contains("if (useSmallBuffer) 1_500 else 2_000,"))
        assertTrue(loadControl().contains(".setTargetBufferBytes(targetBufferBytes)"))
    }

    @Test
    fun `a local file buffers media3's default, still min equal to max, same start gates`() {
        val local = loadControl().substringAfter(".setBufferDurationsMsForLocalPlayback(").substringBefore(")\n")
        assertTrue(local.contains("DefaultLoadControl.DEFAULT_MIN_BUFFER_MS,\n                        DefaultLoadControl.DEFAULT_MAX_BUFFER_MS,"))
        assertTrue(local.contains("if (useSmallBuffer) 400 else 700,"))
        assertTrue(local.contains("if (useSmallBuffer) 1_500 else 2_000,"))
        assertTrue(loadControl().contains(".setPrioritizeTimeOverSizeThresholdsForLocalPlayback(true)"))
    }
}
