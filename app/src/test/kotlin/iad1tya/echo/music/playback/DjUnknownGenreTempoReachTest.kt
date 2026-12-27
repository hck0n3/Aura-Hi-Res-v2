package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.DjGenreTable.GenreClass
import iad1tya.echo.music.playback.audio.DjOutStyle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1656 (owner 2026-12-18, «no dejes nada pendiente», audit of the DJ transition): a song whose genre Aura does not know
 * reaches the tempo-gated (showy) styles as soon as one steady tempo of 105–180 BPM is measured — its intro (also on the main
 * player since 2026-12-17) or its ending. Without one, its set already holds every non-showy style, so there is nothing
 * neutral left to widen; the showy ones stay for energetic songs (row 1588), and the measuring keeps its battery gates.
 */
class DjUnknownGenreTempoReachTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    private val showy = setOf(DjOutStyle.TAPE_STOP, DjOutStyle.LOOP_ROLL, DjOutStyle.RISER, DjOutStyle.BACKSPIN)

    @Test
    fun `an unknown song already has every non-showy style`() {
        assertEquals(DjOutStyle.values().toSet() - showy - DjOutStyle.GATE, DjGenreTable.ELIGIBLE.getValue(GenreClass.UNKNOWN))
        assertTrue(showy.all { DjStylePicker.tierOf(it) == DjStylePicker.Tier.SHOW })
    }

    @Test
    fun `the intro tempo alone opens the showy styles to an unknown song`() {
        val byIntro = DjGenreTable.fromMeasuredTempo(bpmZ = null, bpmA = 124.0)
        assertEquals(GenreClass.ENERGETIC, byIntro)
        assertTrue(DjGenreTable.eligible(byIntro, GenreClass.UNKNOWN).containsAll(showy))
        assertTrue(DjGenreTable.eligible(GenreClass.UNKNOWN, byIntro).containsAll(showy))
        // A slow or doubtful reading does not.
        assertEquals(GenreClass.UNKNOWN, DjGenreTable.fromMeasuredTempo(bpmZ = null, bpmA = 92.0))
    }

    @Test
    fun `the genre reads both measured tempos and the main player measures the intro behind the battery gates`() {
        val dj = main("playback/DjMixEngine.kt")
        assertTrue(dj.contains("DjGenreTable.fromMeasuredTempo(it.bpmZ, it.bpmA) } // row 1598"))
        val mainIntro = dj.substringAfter("internal fun MusicService.djMixOnMainTransition(").substringBefore("\n}\n")
        assertTrue(mainIntro.contains("if (!measure || !djAnalysisAllowed()) return"))
        assertTrue(mainIntro.contains("probe.arm(DjAudioProbe.Mode.INTRO, withBeats = true)"))
        val gate = dj.substringAfter("internal fun MusicService.djAnalysisAllowed(): Boolean {").substringBefore("\n}\n")
        assertTrue(gate.contains("if (highPerformanceModeHint) return false"))
        assertTrue(gate.contains("if (pm?.isPowerSaveMode == true) return false"))
        assertTrue(gate.contains("return tier != DeviceTier.LOW && tier != DeviceTier.ULTRA"))
    }
}
