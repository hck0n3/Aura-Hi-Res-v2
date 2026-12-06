package iad1tya.echo.music.playback

import iad1tya.echo.music.utils.MemoryReport
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 948 (OutOfMemoryError after 3.8 h, 2026-12-06): the crossfade secondary — a second ExoPlayer with its own
 * buffer — is not built while the Java heap is at or above the MEM re-arm mark. The threshold is MemoryReport's,
 * not a second number, and the skip leaves the single player to advance on its own.
 */
class CrossfadeHeapBackstopTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private val prepare by lazy {
        File(root, "app/src/main/kotlin/com/music/echo/playback/CrossfadeEngine.kt").readText()
            .substringAfter("internal fun MusicService.prepareSecondaryPlayer(targetIndex: Int) {")
            .substringBefore("\n}\n")
    }

    @Test
    fun `the threshold is the MEM re-arm mark`() {
        assertEquals(70, MemoryReport.REARM_PERCENT)
        assertTrue(prepare.contains("heapPercent >= iad1tya.echo.music.utils.MemoryReport.REARM_PERCENT"))
        assertTrue(prepare.contains("MemoryReport.percent(runtime.totalMemory() - runtime.freeMemory(), runtime.maxMemory())"))
    }

    @Test
    fun `the check runs before anything is built or torn down and leaves a trace`() {
        val check = prepare.indexOf("heapPercent >= ")
        assertTrue(check > 0)
        assertTrue("before the video pre-player teardown", check < prepare.indexOf("teardownInstantVideoSwap("))
        assertTrue("before the second player exists", check < prepare.indexOf("createExoPlayer(isSecondary = true)"))
        val skip = prepare.substring(check).substringBefore("\n    }\n")
        assertTrue(skip.contains("traceCrossfade(\"skip-heap\", \"heap=\$heapPercent%\")"))
        assertTrue("nothing else happens on the skip", skip.trimEnd().endsWith("return"))
        assertFalse("no GC request, no buffer change", skip.contains("System.gc") || skip.contains("Buffer"))
    }

    @Test
    fun `an unknown heap limit never skips`() {
        assertTrue(MemoryReport.percent(10L, 0L) < MemoryReport.REARM_PERCENT)
    }
}
