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
}
