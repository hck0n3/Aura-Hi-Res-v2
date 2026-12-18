package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1663 (owner 2026-12-18, «No dejes nada pendiente… en toda la parte inteligente»): the one extra lookup for the queue's seed
 * artist ([GenreCache.retryFailed]) that the shared iTunes budget (row 1628) did not let go out is not a failure: the artist is not
 * left marked failed until the next start. A lookup that did go out and failed still is.
 */
class GenreRetryOverBudgetTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private val cache = File(root, "app/src/main/kotlin/com/music/echo/reco/GenreCache.kt").readText()

    @Test
    fun `a retry the budget skipped leaves the artist unmarked`() {
        val retry = cache.substringAfter("suspend fun retryFailed(context: Context, name: String) {").substringBefore("fun snapshot(")
        assertTrue(retry.contains("enrich(context, listOf(name), onlyWifi = true, overBudget = overBudget)"))
        // The review's rule first (no answer = still failed), then the budget's exception.
        assertTrue(
            retry.contains(
                "if (!has(context, key)) failedThisSession.add(key)\n            if (key in overBudget) failedThisSession.remove(key)",
            ),
        )
    }

    @Test
    fun `only the budget skip is noted, a real failure is not`() {
        val skip = cache.substringAfter("if (!itunesBudget.tryTake()) {").substringBefore("val answer = iTunesDiscography.fetchArtistGenreAndId(name)")
        assertTrue(skip.contains("overBudget?.let { synchronized(it) { it.add(name.lowercase()) } }"))
        val failure = cache.substringAfter("val answer = iTunesDiscography.fetchArtistGenreAndId(name)").substringBefore("}.awaitAll()")
        assertTrue(failure.contains("failedThisSession.add(key)"))
        assertTrue(!failure.contains("overBudget"))
    }
}
