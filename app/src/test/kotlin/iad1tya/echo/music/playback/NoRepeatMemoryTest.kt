package iad1tya.echo.music.playback

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-18 («que guarde fechas»): the saved no-repeat memory keeps when each entry was heard, so only the last
 * 90 days block a song (the rest of row 1617). Old files (no dates) still load, dated at the load.
 */
class NoRepeatMemoryTest {
    private val day = 24L * 60L * 60L * 1000L
    private val now = 1_800_000_000_000L

    @Test
    fun `entries heard more than 90 days ago no longer block, recent ones do`() {
        val loaded = NoRepeatMemory.load(listOf("old", "recent"), listOf(now - 91 * day, now - 89 * day), now)
        assertEquals(listOf("recent"), loaded.keys.toList())
    }

    @Test
    fun `a file saved before dates existed loads whole, dated now, and frees itself one window later`() {
        val legacy = roundTrip(arrayListOf(arrayListOf("a", "b"), arrayListOf("k|x")))
        val ids = NoRepeatMemory.load(legacy.getOrNull(0), legacy.getOrNull(2), now)
        val keys = NoRepeatMemory.load(legacy.getOrNull(1), legacy.getOrNull(3), now)
        assertEquals(listOf("a", "b"), ids.keys.toList())
        assertEquals(listOf("k|x"), keys.keys.toList())
        assertTrue(ids.values.all { it == now })
        // Saved again with that date, it stops blocking after 90 days.
        val (saved, savedAt) = NoRepeatMemory.snapshot(ids, emptyList(), emptyList(), { now }, 4000)
        val later = NoRepeatMemory.load(saved, savedAt, now + 91 * day)
        assertTrue(later.isEmpty())
        assertEquals(2, NoRepeatMemory.load(saved, savedAt, now + 89 * day).size)
    }

    @Test
    fun `dates of another size, not numbers or in the future count as now`() {
        assertEquals(mapOf("a" to now, "b" to now), NoRepeatMemory.load(listOf("a", "b"), listOf(now - 200 * day), now))
        assertEquals(mapOf("a" to now), NoRepeatMemory.load(listOf("a"), listOf("x"), now))
        assertEquals(mapOf("a" to now), NoRepeatMemory.load(listOf("a"), listOf(now + 5 * day), now))
        assertTrue(NoRepeatMemory.load(null, null, now).isEmpty())
    }

    @Test
    fun `a song heard again this session is re-dated, the cap keeps the newest and the heard ones last`() {
        val stored = linkedMapOf("s1" to now - 80 * day, "s2" to now - 10 * day)
        val (keys, dates) = NoRepeatMemory.snapshot(stored, listOf("s1", "n1"), listOf("s2"), { now }, 3)
        assertEquals(listOf("s1", "n1", "s2"), keys)
        assertEquals(listOf(now, now, now), dates)
        val (capped, _) = NoRepeatMemory.snapshot(stored, listOf("n1", "n2"), listOf("n3"), { now }, 3)
        assertEquals(listOf("n1", "n2", "n3"), capped)
    }

    @Test
    fun `the service saves and loads the dates after the two lists older builds read`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val service = File(root, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        assertTrue(service.contains("writePersistedFileAtomically(PERSISTENT_NO_REPEAT_FILE, arrayListOf<Any>(ids, keys, idsAt, keysAt))"))
        assertTrue(service.contains("persistedNoRepeatIdsAt = NoRepeatMemory.load(stored.getOrNull(0), stored.getOrNull(2), now)"))
        assertTrue(service.contains("persistedNoRepeatKeysAt = NoRepeatMemory.load(stored.getOrNull(1), stored.getOrNull(3), now)"))
        assertTrue(service.contains("persistedNoRepeatIds = persistedNoRepeatIdsAt.keys"))
        assertTrue(service.contains("persistedNoRepeatKeys = persistedNoRepeatKeysAt.keys"))
        assertEquals(NoRepeatKey.HISTORY_WINDOW_DAYS * day, NoRepeatMemory.WINDOW_MILLIS)
    }

    private fun roundTrip(value: Any): List<*> {
        val bytes = ByteArrayOutputStream().also { b -> ObjectOutputStream(b).use { it.writeObject(value) } }.toByteArray()
        return ObjectInputStream(ByteArrayInputStream(bytes)).use { it.readObject() as List<*> }
    }
}
