package iad1tya.echo.music.playback

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 1260: the per-song tail-silence memory survives the session in one small, bounded, atomically written file. */
class TailSilenceHintStoreTest {

    @Test
    fun `a saved memory reads back the same`() {
        val hints = linkedMapOf("dQw4w9WgXcQ" to 8_000L, "_KZEkEb_dvA" to 2_000L)
        assertEquals(hints, TailSilenceHintStore.decode(TailSilenceHintStore.encode(hints)))
    }

    @Test
    fun `broken or foreign lines are skipped, never guessed`() {
        val text = "ok1\t5000\n\t3000\nbad\tabc\nneg\t-5\nthree\t1\t2\n\nok2\t2500"
        assertEquals(mapOf("ok1" to 5_000L, "ok2" to 2_500L), TailSilenceHintStore.decode(text))
        assertEquals(emptyMap<String, Long>(), TailSilenceHintStore.decode(""))
    }

    @Test
    fun `the file is bounded like the map in memory`() {
        val many = (0 until 1_000).associate { "id$it" to 3_000L }
        assertEquals(TailSilenceHintStore.CAP, TailSilenceHintStore.decode(TailSilenceHintStore.encode(many)).size)
        val text = (0 until 1_000).joinToString("\n") { "id$it\t3000" }
        assertEquals(TailSilenceHintStore.CAP, TailSilenceHintStore.decode(text).size)
    }

    @Test
    fun `written through a temporary file that does not stay behind`() {
        val dir = Files.createTempDirectory("tailhints").toFile()
        try {
            val file = File(dir, TailSilenceHintStore.FILE_NAME)
            assertEquals(emptyMap<String, Long>(), TailSilenceHintStore.read(file))
            TailSilenceHintStore.write(file, mapOf("a" to 4_000L))
            TailSilenceHintStore.write(file, mapOf("a" to 4_000L, "b" to 6_000L))
            assertEquals(mapOf("a" to 4_000L, "b" to 6_000L), TailSilenceHintStore.read(file))
            assertFalse(File(dir, TailSilenceHintStore.FILE_NAME + ".tmp").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `an id that would break the format is not written`() {
        val text = TailSilenceHintStore.encode(mapOf("a\tb" to 3_000L, "ok" to 3_000L, "c\nd" to 3_000L))
        assertEquals("ok\t3000", text)
        assertTrue(TailSilenceHintStore.decode(text).containsKey("ok"))
    }
}
