package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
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
    fun `a toggle after a failed speculative resolve does not walk the same rungs again`() {
        val src = coordinator()
        // Both speculative resolves note a real failure (both sources tried, same quality) with InnerTube's error.
        assertEquals(2, Regex("""\} else if \(stamp == videoQualityStamp\) \{\n\s+noteSpeculativeFailure\(id, inner\.exceptionOrNull\(\)\)""").findAll(src).count())
        assertEquals("the Diag form keeps the cause", 4, Regex("""inner = speculativeInnerTube\(id, (maxH|null)\)""").findAll(src).count())
        // The skipped rungs are exactly the two calls those resolves make; derived from the ladder, no number written.
        val rung = src.substringAfter("private val firstRungAfterSpeculative: Int = ").substringBefore("\n    }\n")
        for (source in listOf("PIPEPIPE_ADAPTIVE,", "PIPEPIPE_ADAPTIVE_EXCLUDING,", "INNERTUBE,")) {
            assertTrue(source, rung.contains("VideoFormatFallback.Source.$source"))
        }
        assertFalse(rung.contains("MUXED") || rung.contains("VP9"))
        val skip = src.substringAfter("private fun speculativeFailureToSkip(id: String): SpeculativeFailure? {").substringBefore("\n    }\n")
        assertTrue("consumed once", skip.contains("speculativeFailures.remove(id) ?: return null"))
        assertTrue("only as recent as a URL it would have found", skip.contains("> VideoModePlanning.URL_CACHE_TTL_MS) return null"))
        assertTrue("row 1048: a network failure walks the whole ladder again", skip.contains(
            "if (e is java.io.IOException || (e != null && PlaybackErrorClassifier.isConnectivityCause(e))) return null",
        ))
        val live = src.substringAfter("internal fun applyVideoToCurrent(").substringBefore("/** Un formato de video resuelto.")
        assertTrue(live.contains("val walked = if (attempt == 0 && prefetched == null) speculativeFailureToSkip(id) else null"))
        assertTrue(live.contains("startAttempt = if (walked != null) firstRungAfterSpeculative else attempt,"))
        assertTrue("its InnerTube error still reaches row 1048's check", live.contains("priorInnerTubeError = walked?.innerTubeError,"))
        val ladder = src.substringAfter("private suspend fun resolveVideoDownTheLadder(").substringBefore("fun pipePipe(")
        assertTrue(ladder.contains("var innerTubeError: Throwable? = priorInnerTubeError"))
    }
}
