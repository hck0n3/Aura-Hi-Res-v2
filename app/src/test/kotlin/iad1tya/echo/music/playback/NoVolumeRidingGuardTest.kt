package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2339 (owner 2026-12-28): the sound of 2.0.77. A quiet song raised in front of the true-peak limiter makes the
 * voice go down with every bass hit, so with Volumen seguro off nothing raises one (row 1760 did, from 2.0.79). Row 2424: loud songs
 * do go down, and `applyLevel` alone sets the level.
 */
class NoVolumeRidingGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private val playback by lazy { File(root, "app/src/main/kotlin/com/music/echo/playback") }

    @Test
    fun `with Volumen seguro off the level stage only turns songs down`() {
        val svc = File(playback, "MusicService.kt").readText()
        assertTrue(svc.contains("internal fun safeVolumeAppliedGain(baseGain: Float): Float = baseGain\n"))
        val calls = playback.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val flat = file.readText().replace(Regex("\\s+"), " ")
            Regex("\\?*\\.applySafeVolume\\( ?(\\w+)(?: < 1f)?, (?=(.{0,120}))").findAll(flat).map { it.groupValues[1] to it.groupValues[2] }
        }.toList()
        val (clears, level) = calls.partition { it.first == "false" }
        assertTrue(clears.toString(), clears.all { it.second.startsWith("1f)") })
        assertEquals(level.toString(), listOf("true", "gain"), level.map { it.first })
        val apply = svc.substringAfter("internal fun applyLevel(").substringBefore("\n    }\n")
        assertTrue(apply.contains("eq.applySafeVolume(true, safeVolumeAppliedGain(safeGain))"))
        assertTrue(apply.contains("val gain = if (fidelityModeHint) 1f else EvenLevel.gain(safeGain, known)\n        eq.applySafeVolume(gain < 1f, gain)"))
    }
}
