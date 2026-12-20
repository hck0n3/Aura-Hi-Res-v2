package iad1tya.echo.music.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 1718 (owner 2026-12-20: «hay canciones que tardan hasta 13 segundos en empezar»; his log: RESOLVE_TIMING db=10-14 s with
 * the network at ~1 s). The stream lookup's Room reads must not queue behind Room's four query threads again.
 */
class StartDbReadGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the stream lookup reads the format directly and no longer reads the song row`() {
        val resolve = main("playback/StreamResolution.kt")
        assertTrue(resolve.contains("database.formatNow(mediaId)"))
        assertFalse(resolve.contains("database.format(mediaId).firstOrNull()"))
        assertFalse(resolve.contains("database.song(mediaId).firstOrNull()"))
        assertTrue(resolve.contains("val preResolveDbMs = dbFormatReadMs"))
        // Room refuses a direct read on the main thread: that case keeps the old blocking hop.
        assertTrue(resolve.contains("runBlocking(Dispatchers.IO) { database.formatNow(mediaId) }"))
        val dao = main("db/DatabaseDao.kt")
        assertTrue(dao.contains("@Query(\"SELECT * FROM format WHERE id = :id\")\n    fun formatNow(id: String): FormatEntity?"))
    }

    @Test
    fun `a new queue warms the taste profile once its song is ready, not at the tap`() {
        val service = main("playback/MusicService.kt")
        assertFalse(service.contains("scope.launch { runCatching { tasteProfile() } } // warm the taste cache"))
        assertTrue(service.contains("        tasteWarmAwaitsReady = true"))
        assertTrue(service.contains("if (tasteWarmAwaitsReady) { // row 1718\n                tasteWarmAwaitsReady = false\n                scope.launch { runCatching { tasteProfile() } }"))
    }
}
