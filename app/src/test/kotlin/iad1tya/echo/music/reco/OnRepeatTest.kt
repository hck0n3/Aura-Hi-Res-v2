package iad1tya.echo.music.reco

import iad1tya.echo.music.stats.StatsPlayRow
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1673 (owner 2026-12-18, «Canciones en repetición»): Inicio's «En repetición» ranks the exact songs the user
 * repeats — full listens over partial ones, recent over old, a liked song a little higher — and a song heard once is not in it.
 */
class OnRepeatTest {
    private val now = stored(18, 12)
    private fun stored(day: Int, hour: Int): Long = LocalDateTime.of(2026, 12, day, hour, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun play(id: String, day: Int, playMs: Long = 200_000L) = StatsPlayRow(id, stored(day, 10), playMs)
    private val song = OnRepeat.Info(durationSec = 200, liked = false)

    @Test
    fun `a full listen is most of the song, a synced listen never, an unknown length counts the kept listen`() {
        assertTrue(OnRepeat.isFullListen(160_000L, 200))
        assertFalse(OnRepeat.isFullListen(159_999L, 200))
        assertFalse("heard on another device: no time here", OnRepeat.isFullListen(0L, 200))
        assertFalse("length unknown: never a full listen (eight 30 s skips are not «tired»)", OnRepeat.isFullListen(30_000L, -1))
        assertFalse(OnRepeat.isFullListen(0L, -1))
    }

    @Test
    fun `a song heard once is not on repeat, and the most heard are read first`() {
        val plays = listOf(play("once", 17)) + (1..3).map { play("three", 10 + it) } + (1..2).map { play("two", 15 + it) }
        assertEquals(listOf("three", "two"), OnRepeat.candidates(plays))
        val many = (1..200).flatMap { i -> listOf(play("s$i", 10), play("s$i", 11)) }
        assertEquals(OnRepeat.CANDIDATES, OnRepeat.candidates(many).size)
        assertEquals(emptyList<String>(), OnRepeat.rank(listOf(play("once", 17)), mapOf("once" to song), now))
    }

    @Test
    fun `full listens count more than partial ones, recent more than old, a like breaks a near tie`() {
        val plays = (1..3).map { play("full", 17) } + (1..3).map { play("partial", 17, playMs = 60_000L) }
        assertEquals(listOf("full", "partial"), OnRepeat.rank(plays, mapOf("full" to song, "partial" to song), now))

        val recency = (1..3).map { play("old", 4) } + (1..3).map { play("new", 17) }
        assertEquals(listOf("new", "old"), OnRepeat.rank(recency, mapOf("old" to song, "new" to song), now))

        val tie = (1..2).map { play("a", 17) } + (1..2).map { play("b", 17) }
        val liked = mapOf("a" to song, "b" to song.copy(liked = true))
        assertEquals(listOf("b", "a"), OnRepeat.rank(tie, liked, now))
        // A like is a nudge: four full listens still beat two liked ones.
        val more = (1..4).map { play("a", 17) } + (1..2).map { play("b", 17) }
        assertEquals(listOf("a", "b"), OnRepeat.rank(more, liked, now))
    }

    @Test
    fun `a song the database did not return is left out`() {
        val plays = (1..2).map { play("kept", 17) } + (1..5).map { play("gone", 17) }
        assertEquals(listOf("kept"), OnRepeat.rank(plays, mapOf("kept" to song), now))
    }
}
