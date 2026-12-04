package iad1tya.echo.music.reco

import iad1tya.echo.music.reco.WeeklyDiscoveryPlan.Candidate
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** «Descubrimiento semanal»: the planner and the week boundary. */
class WeeklyDiscoveryPlanTest {
    private fun c(id: String, title: String = "Song $id", artist: String = "Artist $id", albumId: String? = null) =
        Candidate(id, title, listOf(artist), listOf("UC$artist"), albumId)

    private fun plan(
        candidates: List<Candidate>,
        knownIds: Set<String> = emptySet(),
        knownKeys: Set<String> = emptySet(),
        knownArtists: Set<String> = emptySet(),
        disliked: (Candidate) -> Boolean = { false },
        target: Int = WeeklyDiscoveryPlan.TARGET,
    ) = WeeklyDiscoveryPlan.plan(candidates, knownIds, knownKeys, { it in knownArtists }, disliked, target)

    @Test
    fun `known by id or by the song's identity is left out`() {
        val known = c("a", title = "Yellow", artist = "Coldplay")
        val sameSongOtherId = c("b", title = "Yellow (Official Video)", artist = "ColdplayVEVO")
        val fresh = c("c")
        val out = plan(
            listOf(known, sameSongOtherId, fresh),
            knownIds = setOf("a"),
            knownKeys = setOf(WeeklyDiscoveryPlan.songKey(known)),
        )
        assertEquals(listOf("c"), out.map { it.id })
    }

    @Test
    fun `duplicates by id or identity appear once, disliked never`() {
        val out = plan(
            listOf(c("a", title = "X", artist = "Y"), c("a"), c("b", title = "X - Remastered 2011", artist = "Y"), c("d")),
            disliked = { it.id == "d" },
        )
        assertEquals(listOf("a"), out.map { it.id })
    }

    @Test
    fun `at most two songs per primary artist`() {
        val out = plan((1..5).map { c("s$it", artist = "Same Artist") } + c("other"))
        assertEquals(listOf("s1", "s2", "other"), out.map { it.id })
        val topic = plan(listOf(c("t1", artist = "Band"), c("t2", artist = "Band - Topic"), c("t3", artist = "BandVEVO")))
        assertEquals("«- Topic» and «VEVO» are the same act", 2, topic.size)
    }

    @Test
    fun `at least half are artists the profile does not know`() {
        val familiar = (1..20).map { c("f$it", artist = "Known $it") }
        val fresh = (1..4).map { c("n$it", artist = "New $it") }
        val knownArtists = familiar.map { it.artistNames.first() }.toSet()
        val out = plan(familiar + fresh, knownArtists = knownArtists)
        assertEquals(8, out.size)
        assertEquals(4, out.count { it.id.startsWith("n") })
        assertEquals("the source order is kept", (familiar.take(4) + fresh).map { it.id }, out.map { it.id })
    }

    @Test
    fun `fills up to the target with new artists first`() {
        val fresh = (1..40).map { c("n$it") }
        val familiar = (1..40).map { c("f$it", artist = "Known $it") }
        val out = plan(familiar + fresh, knownArtists = familiar.map { it.artistNames.first() }.toSet())
        assertEquals(30, out.size)
        assertTrue(out.count { it.id.startsWith("n") } >= 15)
        assertEquals(30, out.count { it.id.startsWith("n") })
    }

    @Test
    fun `cold start - an empty profile knows nobody`() {
        val out = plan((1..50).map { c("n$it") })
        assertEquals(30, out.size)
    }

    @Test
    fun `the history keeps the last four weeks`() {
        var stored: String? = null
        for (week in 1..6) stored = WeeklyDiscoveryPlan.pushHistory(stored, listOf("w${week}a", "w${week}b"))
        val ids = WeeklyDiscoveryPlan.historyIds(stored)
        assertEquals(setOf("w6a", "w6b", "w5a", "w5b", "w4a", "w4b", "w3a", "w3b"), ids)
        assertTrue(WeeklyDiscoveryPlan.historyIds(null).isEmpty())
        assertTrue(WeeklyDiscoveryPlan.historyIds("").isEmpty())
    }

    @Test
    fun `a new week starts on Monday at midnight, local time`() {
        val sunday = LocalDateTime.of(2026, 12, 6, 23, 59)
        val monday = LocalDateTime.of(2026, 12, 7, 0, 0)
        assertEquals(LocalDateTime.of(2026, 11, 30, 0, 0), WeekKey.weekStart(sunday))
        assertEquals(monday, WeekKey.weekStart(monday))
        assertFalse("built Monday 00:00 this week", WeekKey.isStale(monday, LocalDateTime.of(2026, 12, 13, 22, 0)))
        assertTrue("built Sunday night last week", WeekKey.isStale(sunday, monday))
        assertFalse(WeekKey.isStale(LocalDateTime.of(2026, 12, 1, 9, 0), sunday))
        assertTrue("never built", WeekKey.isStale(null, monday))
    }

    @Test
    fun `the week key follows the ISO week-based year`() {
        assertEquals("2026-W49", WeekKey.of(LocalDate.of(2026, 12, 4)))
        assertEquals("2026-W53", WeekKey.of(LocalDate.of(2026, 12, 31)))
        assertEquals("2026-W53", WeekKey.of(LocalDate.of(2027, 1, 3)))
        assertEquals("2027-W01", WeekKey.of(LocalDate.of(2027, 1, 4)))
        assertEquals("2025-W01", WeekKey.of(LocalDate.of(2024, 12, 30)))
        // Across the year change the week does not restart: Monday 2026-12-28 starts the week of 2027-01-03.
        assertEquals(LocalDateTime.of(2026, 12, 28, 0, 0), WeekKey.weekStart(LocalDateTime.of(2027, 1, 3, 12, 0)))
    }
}
