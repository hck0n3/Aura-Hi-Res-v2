package iad1tya.echo.music.releaseradar

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1060 (owner log 2026-12-09: «Release radar: marking releases seen failed … Job was cancelled»): the «seen» write ran in
 * the screen's view-model scope, which dies when Novedades is left — the ids were already taken out of the pending set, so
 * the write was lost. The write now runs in the app's scope, and a cancellation is not logged as a failure.
 */
class ReleaseRadarSeenWriteGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private val feed by lazy {
        File(root, "app/src/main/kotlin/com/music/echo/releaseradar/ReleaseRadarFeed.kt")
            .also { assertTrue("ReleaseRadarFeed.kt moved", it.isFile) }.readText()
    }

    @Test
    fun `the seen write outlives the screen and a cancellation is not a failure`() {
        val flush = feed.substringAfter("private fun flushSeen() {").substringBefore("private companion object")
        assertTrue("flushSeen is gone or became suspend again", feed.contains("private fun flushSeen() {"))
        assertTrue(flush.contains("val ids = pendingSeen.getAndUpdate { emptySet() }"))
        assertTrue(
            "the write is back in the screen's scope",
            flush.contains("context.applicationScope.launch(Dispatchers.IO) {\n            try {\n                database.markReleasesSeen(ids.toList())"),
        )
        assertFalse("the write is back in the screen's scope", flush.contains(" scope.launch"))
        assertTrue(
            "a cancellation is logged as a failure again",
            flush.contains("} catch (e: CancellationException) {\n                throw e\n            } catch (e: Exception) {\n                Timber.w(e, \"Release radar: marking releases seen failed\")"),
        )
        assertFalse("runCatching swallows the cancellation", flush.contains("runCatching"))
        val endVisit = feed.substringAfter("fun endVisit() {").substringBefore("private fun flushSeen()")
        assertTrue(endVisit.contains("flushSeen()\n        shownThisVisit.value = emptySet()"))
        assertFalse("leaving the screen launches the write in the screen's scope again", endVisit.contains("scope.launch"))
        assertTrue(feed.contains("import iad1tya.echo.music.applicationScope"))
        assertTrue(feed.contains("import kotlinx.coroutines.CancellationException"))
    }
}
