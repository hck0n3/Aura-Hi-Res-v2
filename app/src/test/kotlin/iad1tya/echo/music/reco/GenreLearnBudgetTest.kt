package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-18 («Más artistas por tanda»): a learning run looks up to 20 artists, and the iTunes requests of the genre cache
 * stay at most 15 in any minute (iTunes allows ~20), whatever the number of runs.
 */
class GenreLearnBudgetTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `at most the limit in any window, and the window slides`() {
        var now = 0L
        val budget = RequestBudget(limit = 15, windowMs = 60_000L) { now }
        repeat(15) { assertTrue(budget.tryTake()) }
        assertFalse("the 16th request in the same minute is not made", budget.tryTake())
        now = 59_999L
        assertFalse(budget.tryTake())
        now = 60_000L
        repeat(15) { assertTrue(budget.tryTake()) }
        assertFalse(budget.tryTake())
    }

    @Test
    fun `a reserve leaves part of the window to the others`() {
        // Owner 2026-12-24: the cloud's YouTube Music covers leave half of the smart queue's 12 searches a minute (row 1702).
        val budget = RequestBudget(limit = 12, windowMs = 60_000L) { 0L }
        repeat(6) { assertTrue(budget.tryTake(reserve = 6)) }
        assertFalse(budget.tryTake(reserve = 6))
        repeat(6) { assertTrue(budget.tryTake()) }
        assertFalse(budget.tryTake())
    }

    @Test
    fun `a refused request is not counted`() {
        var now = 0L
        val budget = RequestBudget(limit = 2, windowMs = 1_000L) { now }
        assertTrue(budget.tryTake())
        now = 500L
        assertTrue(budget.tryTake())
        repeat(5) { assertFalse(budget.tryTake()) }
        now = 1_000L
        assertTrue("the first slot freed", budget.tryTake())
        assertFalse("the second is still inside its window", budget.tryTake())
        now = 1_500L
        assertTrue(budget.tryTake())
    }

    @Test
    fun `20 artists per run, every iTunes request of the cache through the shared budget`() {
        assertTrue(main("playback/MusicService.kt").contains("internal const val GENRE_LEARN_PER_RUN = 20"))
        val cache = main("reco/GenreCache.kt")
        assertTrue(cache.contains("private const val MAX_BATCH = 15"))
        assertTrue(cache.contains("private val itunesBudget = RequestBudget(limit = MAX_BATCH, windowMs = 60_000L)"))
        // Row 1663 (owner 2026-12-18): the skip now also notes the artist for retryFailed; it is still no request and no failure.
        assertTrue(
            cache.contains(
                "if (!itunesBudget.tryTake()) {\n                            overBudget?.let { synchronized(it) { it.add(name.lowercase()) } }\n" +
                    "                            return@withPermit null\n                        }\n                        val key = name.lowercase()\n" +
                    "                        val answer = iTunesDiscography.fetchArtistGenreAndId(name)",
            ),
        )
        assertTrue(cache.contains("if (!itunesBudget.tryTake()) return\n            val genre = iTunesDiscography.fetchArtistRecordGenre(id)"))
        assertEquals("every iTunes call of the cache is behind the budget", 2, Regex("= iTunesDiscography\\.fetch").findAll(cache).count())
        // A request over the budget is not a failure: it never reaches failedThisSession.
        val skip = cache.substringAfter("if (!itunesBudget.tryTake()) {\n                            overBudget").substringBefore("failedThisSession.add(key)")
        assertTrue(skip.contains("if (answer == null) {"))
    }
}
