package iad1tya.echo.music.reco

import iad1tya.echo.music.reco.RecoTasteSeeds.Tier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/**
 * Owner 2026-12-03: «La lista IA me gustaría que cambie cada día según lo que yo escuché». The daily AI list's
 * taste input must follow RECENT listening (last 2 days → 7 → 30), the all-time top only filling a thin history.
 */
class RecoTasteSeedsTest {
    private fun ids(prefix: String, n: Int) = (1..n).map { "$prefix$it" }

    private fun select(
        d2: List<String> = emptyList(),
        d7: List<String> = emptyList(),
        d30: List<String> = emptyList(),
        all: List<String> = emptyList(),
        liked: List<String> = emptyList(),
    ) = RecoTasteSeeds.select(d2, d7, d30, all, liked) { it }

    @Test
    fun `newest window comes first and each window is capped`() {
        val seeds = select(ids("a", 20), ids("b", 20), ids("c", 20), ids("z", 20), ids("l", 20))
        val tiers = seeds.map { it.tier }
        assertEquals(List(RecoTasteSeeds.CAP_LAST_2_DAYS) { Tier.LAST_2_DAYS }, tiers.take(RecoTasteSeeds.CAP_LAST_2_DAYS))
        assertEquals(RecoTasteSeeds.CAP_LAST_7_DAYS, tiers.count { it == Tier.LAST_7_DAYS })
        assertEquals(RecoTasteSeeds.CAP_LAST_30_DAYS, tiers.count { it == Tier.LAST_30_DAYS })
        assertEquals(RecoTasteSeeds.CAP_LIKED, tiers.count { it == Tier.LIKED })
        assertEquals("a1", seeds.first().item)
        assertEquals(tiers.sortedBy { it.ordinal }, tiers)
    }

    @Test
    fun `all-time top is ignored when recent history is enough`() {
        val seeds = select(d2 = ids("a", 20), all = ids("z", 20))
        assertTrue(seeds.none { it.tier == Tier.ALL_TIME })
    }

    @Test
    fun `all-time top only tops up a thin history`() {
        val seeds = select(d2 = listOf("a1", "a2"), d7 = listOf("b1"), all = listOf("a1", "z1", "z2", "z3") + ids("y", 20))
        val history = seeds.filter { it.tier != Tier.LIKED }
        assertEquals(RecoTasteSeeds.THIN_HISTORY, history.size)
        assertEquals(listOf("a1", "a2", "b1", "z1", "z2", "z3"), history.take(6).map { it.item })
    }

    @Test
    fun `a song from a newer window is not repeated by an older one`() {
        val seeds = select(d2 = listOf("s1"), d7 = listOf("s1", "s2"), d30 = listOf("s2", "s1", "s3"), liked = listOf("s3", "s4"))
        assertEquals(listOf("s1", "s2", "s3", "s4"), seeds.map { it.item })
        assertEquals(listOf(Tier.LAST_2_DAYS, Tier.LAST_7_DAYS, Tier.LAST_30_DAYS, Tier.LIKED), seeds.map { it.tier })
    }

    @Test
    fun `a new user with only likes still gets seeds`() {
        val seeds = select(liked = ids("l", 3))
        assertEquals(ids("l", 3), seeds.map { it.item })
    }

    @Test
    fun `the prompt keeps at most 16 songs, recent first, with a share for likes`() {
        val seeds = select(ids("a", 20), ids("b", 20), ids("c", 20), liked = ids("l", 20))
        val prompt = RecoTasteSeeds.forPrompt(seeds)
        assertEquals(RecoTasteSeeds.PROMPT_MAX, prompt.size)
        assertEquals(RecoTasteSeeds.PROMPT_LIKED, prompt.count { it.tier == Tier.LIKED })
        assertEquals(ids("a", 10), prompt.take(10).map { it.item })
    }

    @Test
    fun `likes fill the prompt when the history is short`() {
        val seeds = select(d2 = listOf("a1"), liked = ids("l", 20))
        val prompt = RecoTasteSeeds.forPrompt(seeds)
        assertEquals(listOf("a1") + ids("l", RecoTasteSeeds.CAP_LIKED), prompt.map { it.item })
    }

    @Test
    fun `anchor artists favour what was heard in the last days`() {
        val artists = mapOf("a1" to listOf("Recent"), "z1" to listOf("Old"), "z2" to listOf("Old"), "z3" to listOf("Old", " "))
        val seeds = select(d2 = listOf("a1"), all = listOf("z1", "z2", "z3"))
        val ranked = RecoTasteSeeds.rankArtists(seeds, { artists.getValue(it) }, take = 8)
        assertEquals(listOf("Recent", "Old"), ranked)
    }

    @Test
    fun `fallback seeds come from the most recent pool and rotate`() {
        val seeds = select(ids("a", 20), ids("b", 20), ids("c", 20), liked = ids("l", 20))
        val pool = seeds.take(RecoTasteSeeds.FALLBACK_POOL).map { it.item }.toSet()
        val first = RecoTasteSeeds.fallbackSeeds(seeds, Random(1))
        val second = RecoTasteSeeds.fallbackSeeds(seeds, Random(2))
        assertEquals(RecoTasteSeeds.FALLBACK_SEEDS, first.size)
        assertTrue(pool.containsAll(first) && pool.containsAll(second))
        assertTrue(first != second)
    }

    @Test
    fun `every song read is excluded, not only the capped seeds`() {
        val d2 = ids("a", 20)
        val all = ids("z", 20)
        val liked = ids("l", 20)
        val seeds = select(d2 = d2, all = all, liked = liked)
        val known = RecoTasteSeeds.knownIds(listOf(d2, emptyList(), emptyList(), all, liked)) { it }
        // The all-time #1 is not a seed (recent history is enough) and like #20 is past the cap…
        assertTrue(seeds.none { it.item == "z1" || it.item == "l20" })
        // …yet both stay known, so neither can come back as "new".
        assertTrue(known.containsAll(d2 + all + liked))
        assertTrue(known.containsAll(seeds.map { it.item }))
    }

    @Test
    fun `the daily mixes take one seed per main artist, the same ones all day`() {
        // id to main artist, best fit first: the first three are all artist A.
        val ranked = listOf("a1" to "A", "a2" to "A", "a3" to "A", "b1" to "B", "c1" to "C", "d1" to "D", "b2" to "B", "e1" to "E")
        fun seeds(day: Long, from: List<Pair<String, String?>> = ranked) =
            RecoTasteSeeds.dailyMixSeeds(from, day, idOf = { it.first }, artistOf = { it.second })
        val today = seeds(20_000L)
        assertEquals(RecoTasteSeeds.DAILY_MIX_SEEDS, today.size)
        assertEquals("one per artist", today.size, today.map { it.second }.distinct().size)
        assertTrue("only an artist's best song seeds", today.all { it.first in setOf("a1", "b1", "c1", "d1", "e1") })
        assertEquals("the same all day", today, seeds(20_000L))
        assertEquals("the taste order is kept", today, ranked.filter { it in today })
        assertTrue("other days pick others", (20_001L..20_030L).any { seeds(it) != today })
        // Fewer artists than mixes: all of them, in order; a song without an artist counts alone.
        assertEquals(listOf("a1", "b1"), seeds(1L, ranked.filter { it.second in setOf("A", "B") }).map { it.first })
        assertEquals(listOf("x", "y"), seeds(1L, listOf("x" to null, "y" to "")).map { it.first })
    }

    @Test
    fun `the worker excludes every list it reads`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        val worker = File(root, "app/src/main/kotlin/com/music/echo/reco/AutoRecoPlaylistWorker.kt").readText()
        assertTrue(worker.contains("RecoTasteSeeds.knownIds(listOf(last2Days, last7Days, last30Days, allTime, liked))"))
        assertTrue(worker.contains("val excludeIds = knownIds + previousIds"))
    }
}
