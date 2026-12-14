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
        // Review fix: screen off while the activity is still started (before onStop) also leaves a waiter, for the next onStart.
        assertTrue("screen off (not interactive) waits for the next start", g.contains(
            "?.isInteractive == false) {\n            prefetchWhenVisible(afterNextStop = true)\n            return\n        }",
        ))
        // Before any network: the budget token, the dedupe set and the IO launch all come after the gate.
        assertTrue(visible < g.indexOf("if (!prebuildingIds.add(id)) return"))
        assertTrue(visible < g.indexOf("speculativeVideoBudget.tryConsume("))
    }

    @Test
    fun `the waiter is single, event driven and re-runs every guard`() {
        val src = coordinator()
        val waiter = src.substringAfter("private fun prefetchWhenVisible(afterNextStop: Boolean = false) {")
            .substringBefore("\n    }\n")
        assertTrue("one waiter at most", waiter.contains("if (visibleWaiter?.isActive == true) return"))
        assertTrue("parks on the flag", waiter.contains("AppForeground.visible.first { it }"))
        assertTrue("screen-off case waits for onStop first", waiter.contains(
            "if (afterNextStop) iad1tya.echo.music.utils.AppForeground.visible.first { !it }",
        ))
        // Review fix: the slot is freed BEFORE re-entering, or a re-entry that must wait again finds it «active» (itself)
        // and leaves no waiter at all.
        val free = waiter.indexOf("visibleWaiter = null")
        assertTrue("slot freed before re-entry", free in 0 until waiter.indexOf("prefetchCurrentVideoUrl()"))
        for (polling in listOf("delay(", "while (")) {
            assertFalse("no polling: $polling", waiter.contains(polling))
        }
    }

    @Test
    fun `a Video toggle waits for the current song's speculative resolve instead of a second extraction`() {
        val src = coordinator()
        assertTrue(src.contains("currentVideoResolve = id to service.scope.launch(Dispatchers.IO) {"))
        val await = src.substringAfter("private suspend fun awaitNextVideoPrefetch(id: String): ResolvedVideo? {")
            .substringBefore("\n    }\n")
        // Second review: the RUNNING job wins over a finished next-video prefetch of the same id; a finished one is still
        // joined (at once) and its cache entry read, so no gap is left between the planning's cache read and this wait.
        assertTrue(await.contains("listOfNotNull(nextVideoResolve, currentVideoResolve).filter { it.first == id }.map { it.second }"))
        assertTrue("running first", await.contains("val job = jobs.firstOrNull { it.isActive } ?: jobs.firstOrNull() ?: return null"))
        assertFalse("no isActive filter that drops a just-finished job", await.contains("it.second.isActive"))
        assertTrue(await.indexOf("currentVideoResolve") in 0 until await.indexOf("job.join()"))
        val live = src.substringAfter("internal fun applyVideoToCurrent(")
        assertTrue(live.contains("val prefetched = if (attempt == 0) awaitNextVideoPrefetch(id) else null"))
    }

    @Test
    fun `a failed speculative resolve never shortens the ladder`() {
        val src = coordinator()
        // Third review: skipping the rungs a failed speculative resolve had walked was tried and withdrawn — a flaky network
        // reads as a format failure there (PipePipe swallows its errors), the note outlived a quality change or a login, and
        // rung 3 is a 360p file with its own audio, or no video at all (row 1048). The first try always starts at rung 0.
        val live = src.substringAfter("internal fun applyVideoToCurrent(").substringBefore("/** Un formato de video resuelto.")
        assertTrue(live.contains("val prefetched = if (attempt == 0) awaitNextVideoPrefetch(id) else null"))
        assertTrue("the ladder starts where this id's attempts stand (0 on a first try)", live.contains(
            "val outcome = prefetched?.let { LadderOutcome(it, null) } ?: resolveVideoDownTheLadder(id, maxH, attempt)",
        ))
        assertTrue(live.contains("val attempt = attemptBefore ?: 0"))
        val ladder = src.substringAfter("private suspend fun resolveVideoDownTheLadder(").substringBefore("fun pipePipe(")
        assertTrue("no InnerTube error carried in from elsewhere", ladder.contains("var innerTubeError: Throwable? = null"))
        for (gone in listOf("speculativeFailures", "firstRungAfterSpeculative", "priorInnerTubeError", "noteSpeculativeFailure", "speculativeInnerTube")) {
            assertFalse("withdrawn: $gone", src.contains(gone))
        }
    }
}
