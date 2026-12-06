package iad1tya.echo.music.utils

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The «MEM» line (OOM on 2.0.69-beta38): format, percentage, the one-shot high-heap warning and where it is written from. */
class MemoryReportTest {
    private val mb = 1024L * 1024L

    @Test
    fun `the line carries the heap, the native heap, the threads and the counts in order`() {
        val line = MemoryReport.line(
            event = "tick",
            usedBytes = 312 * mb,
            maxBytes = 512 * mb,
            nativeBytes = 88 * mb,
            threads = 97,
            counts = listOf("players" to 1, "queue" to 143, "urlCache" to 31),
        )
        assertEquals("MEM event=tick heap=312/512MB (60%) native=88MB threads=97 players=1 queue=143 urlCache=31", line)
    }

    @Test
    fun `percent is whole and unknown when the limit is`() {
        assertEquals(99, MemoryReport.percent(508 * mb, 512 * mb))
        assertEquals(100, MemoryReport.percent(512 * mb, 512 * mb))
        assertEquals(0, MemoryReport.percent(-1, 512 * mb))
        assertEquals(-1, MemoryReport.percent(10 * mb, 0))
    }

    @Test
    fun `the warning fires once per crossing and re-arms only after the heap goes back down`() {
        var armed = true
        val written = ArrayList<Int>()
        for (p in listOf(60, 84, 85, 90, 99, 80, 72, 86, 69, 88)) {
            val warn = MemoryReport.crossesWarn(p, armed)
            if (warn) {
                armed = false
                written += p
            } else if (MemoryReport.rearms(p)) {
                armed = true
            }
        }
        assertEquals(listOf(85, 88), written)
        assertFalse(MemoryReport.rearms(-1))
        assertTrue(MemoryReport.rearms(0))
    }

    @Test
    fun `the service writes it from the existing playback tick, every ten minutes, counts only`() {
        assertEquals(120, MemoryReport.REPORT_EVERY_TICKS)
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        val service = File(root, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        val tick = service.substringAfter("private fun startPeriodicPersist() {").substringBefore("val podcast = withContext")
        assertTrue("piggybacks on the 5 s tick", tick.contains("runCatching { reportMemory(tick) }"))
        val report = service.substringAfter("private fun reportMemory(tick: Int) {").substringBefore("\n    }\n")
        assertFalse("no loop or timer of its own", report.contains("delay(") || report.contains("launch"))
        assertFalse("no metadata in the line", report.contains("title") || report.contains("mediaId") || report.contains("metadata"))
    }

    // ---- Row 995 (OOM after 3.8 h, 2026-12-06): what the next report needs to prove the cause ----

    @Test
    fun `a count may be a string, like the activity count, and keeps its place`() {
        val line = MemoryReport.line(
            event = "xfade-swap",
            usedBytes = 300 * mb,
            maxBytes = 512 * mb,
            nativeBytes = 90 * mb,
            threads = 99,
            counts = listOf("live" to 2, "bufS" to 412L, "xf" to 1, "act" to "1/2", "ctl" to 3),
        )
        assertEquals("MEM event=xfade-swap heap=300/512MB (58%) native=90MB threads=99 live=2 bufS=412 xf=1 act=1/2 ctl=3", line)
    }

    @Test
    fun `the periodic line is due on elapsed time, not on a tick count a pause resets`() {
        assertEquals(10 * 60_000L, MemoryReport.REPORT_EVERY_MS)
        assertTrue("first line of the process", MemoryReport.tickDue(5_000L, null))
        assertFalse(MemoryReport.tickDue(1_000L + 10 * 60_000L - 1, 1_000L))
        assertTrue(MemoryReport.tickDue(1_000L + 10 * 60_000L, 1_000L))
    }

    @Test
    fun `the crash lines carry a fresh heap reading and the last MEM line`() {
        val before = MemoryReport.lastLine
        try {
            MemoryReport.lastLine = null
            assertEquals("Heap: 509/512MB (99%)\nLast MEM: none\n", MemoryReport.crashLines(509 * mb, 512 * mb))
            MemoryReport.lastLine = "MEM event=tick heap=500/512MB (97%)"
            assertEquals(
                "Heap: 509/512MB (99%)\nLast MEM: MEM event=tick heap=500/512MB (97%)\n",
                MemoryReport.crashLines(509 * mb, 512 * mb),
            )
        } finally {
            MemoryReport.lastLine = before
        }
    }

    @Test
    fun `controllers are counted by kind and no package name reaches the line`() {
        val counts = MemoryReport.controllerCounts(
            listOf(
                "iad1tya.aura.music",
                "com.android.bluetooth",
                "com.android.systemui",
                "com.google.android.projection.gearhead",
                "android.media.session.MediaController",
            ),
            ownPackage = "iad1tya.aura.music",
        )
        assertEquals(
            listOf("ctl" to 5, "ctlRemote" to 4, "ctlBt" to 1, "ctlSysui" to 1, "ctlAuto" to 1, "ctlOther" to 1),
            counts,
        )
        assertEquals(listOf("ctl" to 0, "ctlRemote" to 0, "ctlBt" to 0, "ctlSysui" to 0, "ctlAuto" to 0, "ctlOther" to 0),
            MemoryReport.controllerCounts(emptyList(), "iad1tya.aura.music"))
    }

    @Test
    fun `activities are counted alive over created, through weak references only`() {
        fun parse() = MemoryReport.activityCounts().split('/').map { it.toInt() }
        val (alive0, created0) = parse()
        val a = Any()
        val b = Any()
        MemoryReport.onActivityCreated(a)
        MemoryReport.onActivityCreated(b)
        val (alive1, created1) = parse()
        assertEquals(created0 + 2, created1)
        assertEquals(alive0 + 2, alive1)
        assertTrue(listOf(a, b).isNotEmpty()) // keeps both reachable until here
        val src = File(root, "app/src/main/kotlin/com/music/echo/utils/MemoryReport.kt").readText()
        assertTrue("never a strong reference", src.contains("ArrayList<java.lang.ref.WeakReference<Any>>()"))
        assertTrue("cleared references are dropped", src.contains("activityRefs.removeAll { it.get() == null }"))
    }

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the line is written at the tick, the crossfade swap and its cleanup, with no timer and no metadata`() {
        val service = main("playback/MusicService.kt")
        val report = service.substringAfter("private fun reportMemory(tick: Int) {").substringBefore("\n    }\n")
        assertTrue("elapsed time, not the tick count", report.contains("MemoryReport.tickDue(now, memoryTickAtMs)"))
        assertFalse(report.contains("REPORT_EVERY_TICKS"))
        val write = service.substringAfter("internal fun writeMemoryLine(event: String, warn: Boolean = false) {").substringBefore("\n    }\n")
        assertFalse("no loop or timer of its own", write.contains("delay(") || write.contains("launch"))
        assertFalse("no metadata in the line", write.contains("title") || write.contains("mediaId") || write.contains("metadata"))
        for (field in listOf("\"live\"", "\"bufS\"", "\"xf\"", "\"shufflePlayed\"", "\"noRepeat\"", "\"act\"", "controllerCounts(")) {
            assertTrue(field, write.contains(field))
        }
        assertTrue("kept for the crash report", write.contains("MemoryReport.lastLine = line"))

        val engine = main("playback/CrossfadeEngine.kt")
        val swap = engine.substringAfter("internal fun MusicService.performCrossfadeSwap() {").substringBefore("crossfadeJob = scope.launch {")
        assertTrue(swap.contains("runCatching { writeMemoryLine(\"xfade-swap\") }"))
        val cleanup = engine.substringAfter("internal fun MusicService.cleanupCrossfade() {")
        assertTrue("after the outgoing player is released",
            cleanup.indexOf("fadingPlayer?.release()") in 0 until cleanup.indexOf("runCatching { writeMemoryLine(\"xfade-end\") }"))

        val crash = main("utils/CrashHandler.kt")
        val prologue = crash.substringAfter("OOM-SAFE PROLOGUE").substringBefore("val crashLog = buildCrashLog(throwable, thread)")
        assertTrue(prologue.contains("runCatching { MemoryReport.crashLines(rt.totalMemory() - rt.freeMemory(), rt.maxMemory()) }.getOrDefault(\"\")"))
        assertTrue(prologue.contains("\"Exception: \$throwable\\n\" +\n                    mem"))
        assertTrue("the full report too", crash.contains("appendLine(\"Last MEM: \${MemoryReport.lastLine ?: \"none\"}\")"))

        val activity = main("MainActivity.kt").substringAfter("override fun onCreate(savedInstanceState: Bundle?) {").substringBefore("\n    }\n")
        assertTrue(activity.contains("MemoryReport.onActivityCreated(this)"))
    }
}
