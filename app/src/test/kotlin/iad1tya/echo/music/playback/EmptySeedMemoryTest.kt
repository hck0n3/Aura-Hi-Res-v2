package iad1tya.echo.music.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** An empty continuation is remembered for its queue and song for a few minutes, so a pause on the last song does not ask again. */
class EmptySeedMemoryTest {
    private val memory = EmptySeedMemory(generation = 7, mediaId = "abc", atMs = 1_000L)

    @Test
    fun `it holds for the same queue and song inside the window`() {
        assertTrue(memory.holds(7, "abc", 1_000L))
        assertTrue(memory.holds(7, "abc", 1_000L + EMPTY_SEED_MEMORY_MS - 1))
    }

    @Test
    fun `another queue, another song, or a later moment asks again`() {
        assertFalse(memory.holds(8, "abc", 2_000L))
        assertFalse(memory.holds(7, "xyz", 2_000L))
        assertFalse(memory.holds(7, null, 2_000L))
        assertFalse(memory.holds(7, "abc", 1_000L + EMPTY_SEED_MEMORY_MS))
        assertFalse("a clock that went back never holds for ever", memory.holds(7, "abc", 999L))
    }
}
