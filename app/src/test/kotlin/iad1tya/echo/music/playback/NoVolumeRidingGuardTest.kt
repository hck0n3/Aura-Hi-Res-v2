package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2325 (owner 2026-12-27): the volume went down with the bass and up with the voice. A song raised in front
 * of the true-peak limiter does that, so nothing raises one.
 */
class NoVolumeRidingGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private val playback by lazy { File(root, "app/src/main/kotlin/com/music/echo/playback") }

    @Test
    fun `the level stage never raises a song and is off with Volumen seguro off`() {
        val svc = File(playback, "MusicService.kt").readText()
        assertTrue(svc.contains("internal fun safeVolumeAppliedGain(baseGain: Float): Float = baseGain.coerceAtMost(1f)"))
        val calls = playback.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val flat = file.readText().replace(Regex("\\s+"), " ")
            Regex("\\?*\\.applySafeVolume\\( ?(\\w+), (.{0,120})").findAll(flat).map { it.groupValues[1] to it.groupValues[2] }
        }.toList()
        assertEquals(calls.toString(), 11, calls.size)
        for ((on, gain) in calls) {
            val expected = when (on) {
                "false" -> "1f)"
                "true" -> "safeVolumeAppliedGain("
                else -> "if ($on) safeVolumeAppliedGain("
            }
            assertTrue("$on: $gain", gain.startsWith(expected))
        }
    }

    @Test
    fun `an exported MP3 keeps the volume the song was mastered with`() {
        val export = File(playback, "AudioExportService.kt").readText()
        assertFalse(export.contains("loudnorm="))
        assertFalse(export.contains(" -af "))
    }
}
