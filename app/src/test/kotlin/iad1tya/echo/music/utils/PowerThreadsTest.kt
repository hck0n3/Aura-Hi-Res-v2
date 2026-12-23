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
    fun `a host or a URL in a thread name never reaches the log`() {
        assertEquals("network call", PowerTimeline.threadGroup("68.1.20:8096/..."))
        assertEquals("network call", PowerTimeline.threadGroup("glevideo.com/..."))
        assertEquals("network call", PowerTimeline.threadGroup("OkHttp https://"))
        assertEquals("network call", PowerTimeline.threadGroup("OkHttp nas ping"))
        assertEquals("network call", PowerTimeline.threadGroup("lehost1234 ping"))
        assertEquals("network call", PowerTimeline.threadGroup("com[5] onStream"))
        assertEquals("OkHttp Dispatch", PowerTimeline.threadGroup("OkHttp Dispatch"))
        assertEquals("OkHttp TaskRunner", PowerTimeline.threadGroup("OkHttp TaskRunner"))
        assertEquals("WorkManager", PowerTimeline.threadGroup("WM.task-3"))
    }

    @Test
    fun `the busiest groups since the last snapshot, by thread id`() {
        val before = mapOf("10" to ("RenderThread" to 100L), "11" to ("DefaultDispatch" to 50L), "12" to ("DefaultDispatch" to 20L), "13" to ("gone" to 900L), "20" to ("OkHttp Dispatch" to 1000L))
        val now = mapOf(
            "10" to ("RenderThread" to 500L), "11" to ("DefaultDispatch" to 150L), "12" to ("DefaultDispatch" to 70L),
            "14" to ("new" to 10L), "15" to ("idle" to 0L),
            // Renamed during a call: only what it spent since the last snapshot counts.
            "20" to ("network call" to 1010L),
        )
        val top = PowerTimeline.topThreads(now, before, tickMs = 10.0)
        assertEquals("RenderThread=4.0s,DefaultDispatch=1.5s,new=0.1s,network call=0.1s", top)
        assertFalse(top.contains("idle"))
        assertEquals("-", PowerTimeline.topThreads(before, before, 10.0))
    }
}
