package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Registry row 2132 (owner 2026-12-22, fluidity before the stable): a busy interval in the shared log names the app's threads that
 * spent its CPU. Thread names only, never what plays (AGENTS.md rule 4).
 */
class PowerThreadsTest {
    @Test
    fun `a pool's threads share one name`() {
        assertEquals("DefaultDispatch", PowerTimeline.threadGroup("DefaultDispatch"))
        assertEquals("hwuiTask", PowerTimeline.threadGroup("hwuiTask1"))
        assertEquals("OkHttp", PowerTimeline.threadGroup("OkHttp 12"))
        assertEquals("pool-3-thread", PowerTimeline.threadGroup("pool-3-thread-7"))
        assertEquals("?", PowerTimeline.threadGroup("123"))
    }

    @Test
    fun `the busiest groups since the last snapshot, a thread that ended is not subtracted`() {
        val before = mapOf("RenderThread#10" to 100L, "DefaultDispatch#11" to 50L, "DefaultDispatch#12" to 20L, "gone#13" to 900L)
        val now = mapOf("RenderThread#10" to 500L, "DefaultDispatch#11" to 150L, "DefaultDispatch#12" to 70L, "new#14" to 10L, "idle#15" to 0L)
        val top = PowerTimeline.topThreads(now, before, tickMs = 10.0)
        assertEquals("RenderThread=4.0s,DefaultDispatch=1.5s,new=0.1s", top)
        assertFalse(top.contains("idle"))
        assertEquals("-", PowerTimeline.topThreads(before, before, 10.0))
    }
}
