package iad1tya.echo.music.reco

import iad1tya.echo.music.stats.StatsPlayRow
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1674 (owner 2026-12-18, «Cansancio de canciones»): 8 or more full listens in the last 7 days and a song rests
 * 3 days from the last of them; resting takes it out of a suggestion shelf, never below half of that shelf.
 */
class SongFatigueTest {
    private fun stored(day: Int, hour: Int = 10): Long = LocalDateTime.of(2026, 12, day, hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun plays(id: String, days: List<Int>, playMs: Long = 200_000L) = days.map { StatsPlayRow(id, stored(it), playMs) }
    private val durations = mapOf("a" to 200, "b" to 200, "c" to 200)

    @Test
    fun `the owner's values`() {
        assertEquals(7L, SongFatigue.WINDOW_DAYS)
        assertEquals(8, SongFatigue.TIRED_PLAYS)
        assertEquals(3L, SongFatigue.REST_DAYS)
    }

    @Test
    fun `eight full listens in the week tire a song, seven or partial ones do not`() {
        val now = stored(18, 12)
        val rows = plays("a", listOf(12, 13, 14, 15, 16, 16, 17, 17)) +
            plays("b", listOf(13, 14, 15, 16, 17, 17, 17)) +
            plays("c", listOf(12, 13, 14, 15, 16, 16, 17, 17), playMs = 60_000L)
        assertEquals(listOf("a", "c"), SongFatigue.candidates(rows))
        assertEquals(setOf("a"), SongFatigue.tired(rows, durations, now))
        // Listens another device heard (no time here) never tire a song.
        assertEquals(emptySet<String>(), SongFatigue.tired(plays("a", List(10) { 17 }, playMs = 0L), durations, now))
        // An unknown length (fresh review): never a full listen — eight 30 s skips of it are not «tired».
        assertEquals(emptySet<String>(), SongFatigue.tired(plays("x", List(8) { 17 }, playMs = 30_000L), emptyMap(), now))
    }

    @Test
    fun `a tired song rests three days from the last of those listens, and listens older than a week do not count`() {
        val rows = plays("a", List(8) { 10 }) // day 10, 10:00
        assertEquals(setOf("a"), SongFatigue.tired(rows, durations, stored(13, 9)))
        assertEquals(emptySet<String>(), SongFatigue.tired(rows, durations, stored(13, 10)))
        val spread = plays("a", listOf(9, 9, 9, 9, 15, 15, 15, 15))
        assertEquals("day 9 is outside the week of day 17", emptySet<String>(), SongFatigue.tired(spread, durations, stored(17, 11)))
    }

    @Test
    fun `resting never takes a shelf below half, and leaves an untouched shelf as it came`() {
        val shelf = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "c", "d"), SongFatigue.rest(shelf, setOf("a"), { it }))
        assertEquals(listOf("c", "d"), SongFatigue.rest(shelf, setOf("a", "b"), { it }))
        assertSame("three of four resting: the shelf as it was", shelf, SongFatigue.rest(shelf, setOf("a", "b", "c"), { it }))
        assertSame(shelf, SongFatigue.rest(shelf, emptySet(), { it }))
        assertTrue(SongFatigue.rest(emptyList<String>(), setOf("a"), { it }).isEmpty())
    }
}
