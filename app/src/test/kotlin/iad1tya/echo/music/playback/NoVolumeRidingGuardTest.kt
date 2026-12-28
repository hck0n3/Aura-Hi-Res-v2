package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2339 (owner 2026-12-28): the sound of 2.0.77. A quiet song raised in front of the true-peak limiter makes the
 * voice go down with every bass hit, so with Volumen seguro off nothing sets a level (row 1760 did, from 2.0.79).
 */
class NoVolumeRidingGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private val playback by lazy { File(root, "app/src/main/kotlin/com/music/echo/playback") }

    @Test
    fun `the level stage is off with Volumen seguro off`() {
        val svc = File(playback, "MusicService.kt").readText()
        assertTrue(svc.contains("internal fun safeVolumeAppliedGain(baseGain: Float): Float = baseGain\n"))
        val calls = playback.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val flat = file.readText().replace(Regex("\\s+"), " ")
            Regex("\\?*\\.applySafeVolume\\( ?(\\w+), (?=(.{0,120}))").findAll(flat).map { it.groupValues[1] to it.groupValues[2] }
        }.toList()
        assertEquals(calls.toString(), 12, calls.size)
        for ((on, gain) in calls) {
            val expected = when (on) {
                "false" -> "1f)"
                "true" -> "safeVolumeAppliedGain("
                else -> "if ($on) safeVolumeAppliedGain("
            }
            assertTrue("$on: $gain", gain.startsWith(expected))
        }
    }
}
