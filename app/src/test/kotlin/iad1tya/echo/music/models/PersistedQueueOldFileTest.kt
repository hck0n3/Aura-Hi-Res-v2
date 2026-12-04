package iad1tya.echo.music.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.time.LocalDateTime
import java.util.Base64

/**
 * Row 444: a field added to [MediaMetadata] must not throw away the queue saved by the previous version. The fixture is a
 * real `persistent_queue.data` body (base64) written with the classes as they were BEFORE `smartMixSuggestion` existed;
 * it must still read back — every old field intact, the new one false — and a new queue must survive its own round trip.
 */
class PersistedQueueOldFileTest {
    private fun read(bytes: ByteArray): PersistQueue =
        ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() as PersistQueue }

    private fun write(queue: PersistQueue): ByteArray =
        ByteArrayOutputStream().also { out -> ObjectOutputStream(out).use { it.writeObject(queue) } }.toByteArray()

    @Test
    fun `a queue saved before the smart mix still reads back`() {
        val text = requireNotNull(javaClass.getResource("/persisted_queue/before_smart_mix.b64")) { "missing fixture" }.readText()
        val queue = read(Base64.getDecoder().decode(text.trim()))

        assertEquals("Mix", queue.title)
        assertEquals(1, queue.mediaItemIndex)
        assertEquals(4321L, queue.position)
        assertEquals("PL:p1", queue.contextId)
        assertEquals(2, queue.items.size)
        val first = queue.items[0]
        assertEquals("abcdefghijk", first.id)
        assertEquals("Song", first.title)
        assertEquals(listOf(MediaMetadata.Artist("UCartist", "Artist")), first.artists)
        assertEquals(MediaMetadata.Album("MPREbalbum", "Album"), first.album)
        assertTrue(first.explicit && first.liked)
        assertEquals(LocalDateTime.of(2026, 1, 2, 3, 4, 5), first.likedDate)
        assertTrue(queue.items.none { it.smartMixSuggestion })
    }

    @Test
    fun `a smart mix queue keeps its suggestion marks across a save`() {
        val own = MediaMetadata(id = "own", title = "Own", artists = emptyList(), duration = 100)
        val suggestion = own.copy(id = "new", title = "New", smartMixSuggestion = true)
        val back = read(write(PersistQueue(title = "Mix", items = listOf(own, suggestion), mediaItemIndex = 0, position = 0, contextId = "PL:p1")))
        assertFalse(back.items[0].smartMixSuggestion)
        assertTrue(back.items[1].smartMixSuggestion)
        assertEquals(listOf(own, suggestion), back.items)
    }
}
