package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1655 (owner 2026-12-18, «no dejes nada pendiente», audit of dead code in the smart part). The exploration quota stays OFF
 * for the automatic continuation (owner 2026-09-13: «que la cola infinita no cambie ni improvise») and is kept, with its tests,
 * because registry rows 23/113/116 describe it; its comments say so. The unused preload helper `upcomingLookahead` is gone.
 */
class ExplorationQuotaOffGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the quota is not applied by production code and the comments say so`() {
        val mainDir = File(root, "app/src/main/kotlin")
        val callers = mainDir.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { Regex("""withExplorationQuota\(""").containsMatchIn(it.readText().replace("fun withExplorationQuota(", "")) }
            .toList()
        assertEquals("withExplorationQuota is called again from production: the owner's 2026-09-13 order", emptyList<File>(), callers)
        assertTrue(main("playback/RadioQueueShaping.kt").contains("NOT called from production since the owner's order of 2026-09-13"))
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("the quota is NOT applied here any"))
        assertTrue(service.contains("NO IMPROVISATION (owner directive 2026-09-13"))
        // The rule itself is still live: it decides offGenre.
        assertTrue(service.contains("val offGenre = iad1tya.echo.music.reco.ContextProfile.blocksExploration(ctx, ctxLane)"))
    }

    @Test
    fun `the unused lookahead helper stays gone`() {
        assertFalse(main("playback/PreloadPlanning.kt").contains("fun upcomingLookahead("))
        assertTrue(main("playback/MusicService.kt").contains("val upcomingAll = upcomingInPlayOrder(PreloadPlanning.MAX_LOOKAHEAD)"))
    }
}
