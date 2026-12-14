package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1272 (owner 2026-12-14, «verifica que la app está bien optimizada en batería, temperatura…»): the
 * speculative video resolve of the current song ran on every track change with no screen check, so hours of music with
 * the screen off kept running PipePipe/InnerTube extractions for a toggle nobody could press.
 */
class ScreenOffVideoPrefetchGuardTest {

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")
    }

    private fun coordinator(): String {
        val f = File(repoRoot, "app/src/main/kotlin/com/music/echo/playback/VideoModeCoordinator.kt")
        assertTrue("VideoModeCoordinator.kt se movió — actualiza este test", f.isFile)
        return f.readText()
    }

    private fun guards() = coordinator()
        .substringAfter("internal fun prefetchCurrentVideoUrl() {")
        .substringBefore("service.scope.launch(Dispatchers.IO)")

    @Test
    fun `the speculative video resolve waits while the app is off screen`() {
        val g = guards()
        val visible = g.indexOf("if (!iad1tya.echo.music.utils.AppForeground.visible.value) {")
        assertTrue("visibility gate present", visible >= 0)
        assertTrue("the gate parks a waiter and returns", g.substring(visible).startsWith(
            "if (!iad1tya.echo.music.utils.AppForeground.visible.value) {\n            prefetchWhenVisible()\n            return\n        }",
        ))
        assertTrue("screen off (not interactive) also returns", g.contains("?.isInteractive == false) return"))
        // Before any network: the budget token, the dedupe set and the IO launch all come after the gate.
        assertTrue(visible < g.indexOf("if (!prebuildingIds.add(id)) return"))
        assertTrue(visible < g.indexOf("speculativeVideoBudget.tryConsume("))
    }

    @Test
    fun `the waiter is single, event driven and re-runs every guard`() {
        val src = coordinator()
        val waiter = src.substringAfter("private fun prefetchWhenVisible() {").substringBefore("\n    }\n")
        assertTrue("one waiter at most", waiter.contains("if (visibleWaiter?.isActive == true) return"))
        assertTrue("parks on the flag", waiter.contains("AppForeground.visible.first { it }"))
        assertTrue("re-enters the guarded entry point", waiter.contains("prefetchCurrentVideoUrl()"))
        for (polling in listOf("delay(", "while (")) {
            assertFalse("no polling: $polling", waiter.contains(polling))
        }
    }
}
