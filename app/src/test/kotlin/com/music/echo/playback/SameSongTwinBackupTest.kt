package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1665 (owner 2026-12-18, «No dejes nada pendiente… en toda la parte inteligente»): the saved twins of dead songs (row 1651) are
 * listening data like the saved queue (HALLAZGO-016): they stay off Google's cloud backup and device transfer, in each profile's folder.
 */
class SameSongTwinBackupTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    @Test
    fun `the twins file is excluded wherever the saved queue is`() {
        val memory = File(root, "app/src/main/kotlin/com/music/echo/playback/SameSongTwinMemory.kt").readText()
        assertTrue(memory.contains("const val FILE_NAME = \"same_song_twins.txt\""))
        for (file in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val xml = File(root, "app/src/main/res/xml/$file").readText()
            val queue = Regex("path=\"persistent_queue.data\"").findAll(xml).count()
            assertTrue(queue > 0)
            assertEquals("$file excludes the twins", queue, Regex("domain=\"file\"\\s+path=\"same_song_twins.txt\"").findAll(xml).count())
            // The guest's copy lives in its own folder, excluded whole.
            assertEquals(queue, Regex("path=\"\\./guest_profile\"").findAll(xml).count())
        }
        val service = File(root, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        assertTrue(service.contains("SameSongTwinMemory(profileFilesDir.resolve(SameSongTwinMemory.FILE_NAME))"))
    }
}
