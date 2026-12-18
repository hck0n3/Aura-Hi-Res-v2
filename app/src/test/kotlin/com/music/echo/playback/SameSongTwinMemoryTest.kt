package iad1tya.echo.music.playback

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1651 (owner 2026-12-18, «no dejes nada pendiente» on the smart-part audit): the twin found for a dead song is kept
 * across restarts as ids only, bounded, tolerant of a corrupt file, and used by the known-twin path with no network call.
 */
class SameSongTwinMemoryTest {
    private fun tempFile(): File = Files.createTempDirectory("twins").toFile().resolve(SameSongTwinMemory.FILE_NAME)

    @Test
    fun `a twin survives a restart as ids only`() {
        val file = tempFile()
        SameSongTwinMemory(file).apply { load(); put("deadId00001", "twinId00001"); save() }
        assertEquals("deadId00001\ttwinId00001\n", file.readText())
        val reborn = SameSongTwinMemory(file).apply { load() }
        assertEquals("twinId00001", reborn["deadId00001"])
    }

    @Test
    fun `a corrupt or foreign file never breaks the memory`() {
        val file = tempFile()
        file.writeText("garbage line\nok_1\tok_2\n\u0000\u0001\tbad\nself\tself\na\tb\tc\nwith space\tx\n")
        val memory = SameSongTwinMemory(file).apply { load() }
        assertEquals("ok_2", memory["ok_1"])
        assertNull(memory["self"])
        assertNull(memory["with space"])
        // A file that is a directory (unreadable) starts empty.
        val dir = tempFile().also { it.mkdirs() }
        assertNull(SameSongTwinMemory(dir).apply { load() }["ok_1"])
    }

    @Test
    fun `the memory is bounded and keeps the newest`() {
        val file = tempFile()
        val memory = SameSongTwinMemory(file).apply { load() }
        repeat(SameSongTwinMemory.LIMIT + 50) { memory.put("dead$it", "twin$it") }
        memory.save()
        val reborn = SameSongTwinMemory(file).apply { load() }
        assertNull(reborn["dead0"])
        assertNull(reborn["dead49"])
        assertEquals("twin50", reborn["dead50"])
        assertEquals("twin${SameSongTwinMemory.LIMIT + 49}", reborn["dead${SameSongTwinMemory.LIMIT + 49}"])
        assertEquals(SameSongTwinMemory.LIMIT, file.readLines().size)
    }

    @Test
    fun `a twin found before the file is read is kept and is the newest`() {
        val file = tempFile()
        file.writeText("deadA\ttwinOld\n")
        val memory = SameSongTwinMemory(file)
        memory.put("deadA", "twinNew")
        memory.load()
        assertEquals("twinNew", memory["deadA"])
    }

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    @Test
    fun `the service loads it off the main thread and the known path uses it without a search`() {
        val service = File(root, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        assertTrue(service.contains("scope.launch(Dispatchers.IO) { sameSongTwinMemory.load() }"))
        assertTrue("the profile's own folder (guest mode)", service.contains("SameSongTwinMemory(profileFilesDir.resolve(SameSongTwinMemory.FILE_NAME))"))
        val recovery = File(root, "app/src/main/kotlin/com/music/echo/playback/PlaybackErrorRecovery.kt").readText()
        val known = recovery.substringAfter("val knownTwin = ").substringBefore("if (mediaId != null && meta != null &&")
        assertTrue(known.contains("sameSongTwinMemory[id]?.takeIf { it !in sameSongTwinTried }"))
        assertTrue(known.contains("twinMetadata(m, it).toMediaItem()"))
        assertTrue("the known path must not search", !known.contains("YouTube.search"))
        // Saved only when a twin is found, off the main thread; only ids are logged.
        assertTrue(recovery.contains("sameSongTwinMemory.put(mediaId, twin.id)\n                scope.launch(Dispatchers.IO) { sameSongTwinMemory.save() }"))
        assertTrue(known.contains("Timber.tag(TAG).i(\"SAME_SONG_TWIN id=%s -> %s (known)\", mediaId, knownTwin.mediaId)"))
    }
}
