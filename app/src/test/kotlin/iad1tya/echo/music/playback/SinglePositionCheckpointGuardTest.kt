package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1284 (owner 2026-12-14, «verifica que la app está bien optimizada en batería, temperatura…»): the playback position
 * was written twice every 10 s — by a service-long loop started in onCreate and by the playing-only periodic persist. One stays: the
 * periodic persist (started on play, cancelled on pause), with the coherence branches the other loop owned.
 */
class SinglePositionCheckpointGuardTest {
    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")
    }

    private fun service(): String {
        val f = File(repoRoot, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt")
        assertTrue("MusicService.kt se movió — actualiza este test", f.isFile)
        return f.readText()
    }

    @Test
    fun `no service-long ten second loop is left`() {
        assertEquals(0, Regex("""delay\(10\.seconds\)""").findAll(service()).count())
    }

    @Test
    fun `the periodic persist is the only periodic position writer and keeps the coherence split`() {
        val src = service()
        val persist = src.substringAfter("private fun startPeriodicPersist() {").substringBefore("override fun onPlaybackStateChanged(")
        val checkpoint = persist.substringAfter("if (tick % 2 == 0 && persistentQueueHint) {")
        assertTrue(checkpoint.contains("if (!ok) continue"))
        val dirty = checkpoint.indexOf("if (queueDirty) {\n                        queueDirty = false\n                        saveQueueToDisk()")
        val retry = checkpoint.indexOf("} else if (offlineQueueSwap != null && offlineSwapWriteFailed.get()) {")
        val position = checkpoint.indexOf("runCatching { savePlaybackPositionToDisk() }\n                        if (offlineSwapPersistDirty) saveOfflineSwapToDisk()")
        assertTrue("dirty first, then the failed-originals retry, then the position", dirty in 0 until retry && retry < position)
        // Outside the playing-only tick, the position is written only at the edges: pause, shutdown, destroy, an explicit event.
        val loops = Regex("""while \((isActive|true)\) \{""").findAll(src).map { m ->
            src.substring(m.range.first).substringBefore("\n        }\n")
        }.filter { it.contains("savePlaybackPositionToDisk()") }.toList()
        assertEquals("one periodic writer", 1, loops.size)
        assertTrue(loops.single().contains("if (tick % 2 == 0 && persistentQueueHint) {"))
    }

    @Test
    fun `the periodic persist starts on play and stops on pause`() {
        val playing = service().substringAfter("override fun onIsPlayingChanged(isPlaying: Boolean) {").substringBefore("\n    }\n")
        assertTrue(playing.contains("startPeriodicPersist()"))
        assertTrue(playing.contains("periodicPersistJob?.cancel()"))
    }
}
