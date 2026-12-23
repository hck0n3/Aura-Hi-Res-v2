package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 2161 — «Recomendado para ti (IA)»: really new songs, varied artists, and no single seed filling the list. */
class DailyListPlanTest {
    private fun fill(from: List<String>, limit: Int, chosen: List<String> = emptyList(), max: Int = Int.MAX_VALUE) =
        DailyListPlan.fill(chosen, from, limit, keyOf = { it }, artistOf = { it.take(1) }, maxPerArtist = max)

    @Test
    fun `two songs per artist while there is anything else`() {
        assertEquals(listOf("a1", "a2", "b1", "c1"), fill(listOf("a1", "a2", "a3", "b1", "a4", "c1"), 4))
    }

    @Test
    fun `short of songs, the cap opens evenly and the list is not left thin`() {
        assertEquals(listOf("a1", "a2", "b1", "b2", "a3", "b3"), fill(listOf("a1", "a2", "a3", "a4", "a5", "b1", "b2", "b3"), 6))
        assertEquals(5, fill(List(5) { "a$it" }, 20).size)
        assertEquals(2, fill(List(5) { "a$it" }, 20, max = DailyListPlan.PER_ARTIST).size)
    }

    @Test
    fun `never the same song twice, and what is chosen already counts`() {
        assertEquals(listOf("a1", "b1"), fill(listOf("a1", "a1", "b1", "b1"), 10))
        assertEquals(listOf("a1", "a2", "b1"), fill(listOf("a2", "a3", "b1"), 3, chosen = listOf("a1")))
        assertEquals(listOf("a1"), fill(listOf("b1"), 1, chosen = listOf("a1")))
    }

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `the daily list leaves out all he knows and takes it back only below the minimum`() {
        val w = main("reco/AutoRecoPlaylistWorker.kt")
        assertTrue(w.contains("database.recentPlayedSongIds(Int.MAX_VALUE)"))
        assertTrue(w.contains("database.weeklyKnownSongIds()"))
        assertTrue(w.contains("fun isHeard(meta: MediaMetadata) = meta.id in heardIds || keyOf(meta) in heardKeys"))
        assertTrue(w.contains("if (isHeard(meta)) heard += meta else fresh += meta"))
        assertTrue(w.contains("resolved += fill(emptyList(), fresh, TARGET_SONGS)"))
        assertTrue(w.contains("if (resolved.size < MIN_SONGS) resolved += fill(resolved, heard, MIN_SONGS).drop(resolved.size)"))
        assertTrue(w.contains("if (isHeard(meta) && SuggestionFit.fits(SuggestionFit.withoutLanguage(fit), metaEntry(meta))) heard += meta"))
        assertTrue("«Menos de esto» goes last", w.contains("from.sortedBy { isSoft(it) }"))
    }

    @Test
    fun `without AI every seed gives a song in turn`() {
        val w = main("reco/AutoRecoPlaylistWorker.kt").substringAfter("private suspend fun buildTasteFallback(").substringBefore("\n    }\n")
        assertTrue(w.indexOf("for (j in 0 until") in 0 until w.indexOf("for ((fit, items) in perSeed) {"))
        assertFalse("no early return with the first seed's songs", w.contains("target"))
    }
}
