package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.TailSilenceHintStore.Hint
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1260: the per-song tail-silence memory survives the session in one small, bounded, atomically written file, and
 * each tail is kept with the duration it was learnt on.
 */
class TailSilenceHintStoreTest {

    @Test
    fun `a saved memory reads back the same`() {
        val hints = linkedMapOf("dQw4w9WgXcQ" to Hint(8_000L, 212_000L), "_KZEkEb_dvA" to Hint(2_000L, 180_500L))
        assertEquals(hints, TailSilenceHintStore.decode(TailSilenceHintStore.encode(hints)))
    }

    @Test
    fun `broken lines and lines without a duration are dropped, never guessed`() {
        val text = "ok1\t5000\t200000\n\t3000\t1\nbad\tabc\t1\nneg\t-5\t1000\nzero\t3000\t0\nold\t4000\n\nok2\t2500\t90000"
        assertEquals(
            mapOf("ok1" to Hint(5_000L, 200_000L), "ok2" to Hint(2_500L, 90_000L)),
            TailSilenceHintStore.decode(text),
        )
        assertEquals(emptyMap<String, Hint>(), TailSilenceHintStore.decode(""))
    }

    @Test
    fun `a tail only applies to the duration it was learnt on`() {
        assertTrue(TailSilenceHintStore.durationMatches(200_000L, 200_000L))
        assertTrue(TailSilenceHintStore.durationMatches(200_000L, 201_000L))
        assertTrue(TailSilenceHintStore.durationMatches(200_000L, 199_000L))
        assertFalse("another version of the same id", TailSilenceHintStore.durationMatches(200_000L, 201_001L))
        assertFalse(TailSilenceHintStore.durationMatches(200_000L, 230_000L))
        assertFalse("unknown learnt duration", TailSilenceHintStore.durationMatches(null, 200_000L))
        assertFalse("unknown playing duration", TailSilenceHintStore.durationMatches(200_000L, Long.MIN_VALUE))
    }

    @Test
    fun `the file is bounded like the map in memory`() {
        val many = (0 until 1_000).associate { "id$it" to Hint(3_000L, 200_000L) }
        assertEquals(TailSilenceHintStore.CAP, TailSilenceHintStore.decode(TailSilenceHintStore.encode(many)).size)
        val text = (0 until 1_000).joinToString("\n") { "id$it\t3000\t200000" }
        assertEquals(TailSilenceHintStore.CAP, TailSilenceHintStore.decode(text).size)
    }

    @Test
    fun `written through a temporary file that does not stay behind`() {
        val dir = Files.createTempDirectory("tailhints").toFile()
        try {
            val file = File(dir, TailSilenceHintStore.FILE_NAME)
            assertEquals(emptyMap<String, Hint>(), TailSilenceHintStore.read(file))
            TailSilenceHintStore.write(file, mapOf("a" to Hint(4_000L, 100_000L)))
            TailSilenceHintStore.write(file, mapOf("a" to Hint(4_000L, 100_000L), "b" to Hint(6_000L, 120_000L)))
            assertEquals(mapOf("a" to Hint(4_000L, 100_000L), "b" to Hint(6_000L, 120_000L)), TailSilenceHintStore.read(file))
            assertFalse(File(dir, TailSilenceHintStore.FILE_NAME + ".tmp").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `an id that would break the format is not written`() {
        val text = TailSilenceHintStore.encode(
            mapOf("a\tb" to Hint(3_000L, 1L), "ok" to Hint(3_000L, 100_000L), "c\nd" to Hint(3_000L, 1L))
        )
        assertEquals("ok\t3000\t100000", text)
    }
}
