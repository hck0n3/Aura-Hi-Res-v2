package iad1tya.echo.music.reco

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 1721 (owner 2026-12-20, registro27: «AURA_OWN own=0» in every batch; chose «Buscar más a fondo + medir»): when an artist's
 * best-known songs are all heard, Aura reads the next page of the search, moves on to the similar artists heard less, and the log
 * says where its songs were lost.
 */
class AuraOwnDeeperGuardTest {
    private val own = File(
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main").isDirectory },
        "app/src/main/kotlin/com/music/echo/playback/AuraOwnCandidates.kt",
    ).readText()

    @Test
    fun `the next search page when the known songs are all heard`() {
        assertTrue(own.contains("if (more != null && found.isNotEmpty() && found.count { !it.isHeardForSmartQueue(null) } < AuraCandidates.SONGS_PER_ARTIST &&"))
        assertTrue(own.contains("YouTube.searchContinuation(more).getOrNull()?.let { page ->"))
        // Under the same budget as every other search.
        assertTrue(own.contains("synchronized(AuraOwnState) { AuraOwnState.budget.tryTake() }\n                    ) {"))
    }

    @Test
    fun `an artist with nothing unheard waits behind the others`() {
        assertTrue(own.contains("if (unheard == 0) {\n                synchronized(AuraOwnState) { AuraOwnState.exhausted[artist] = true }"))
        assertTrue(own.contains("related = related.filter { it !in worn }.ifEmpty { related },"))
    }

    @Test
    fun `the log says where the songs were lost, counts and a class name only`() {
        assertTrue(own.contains("\"AURA_OWN site=%s own=%d theirs=%d wait=%b related=%d artists=%d searched=%d deeper=%d found=%d heard=%d dropped=%d exhausted=%d failed=%b\""))
        assertTrue(own.contains("stats.failed = true"))
        assertTrue(own.contains("\"related=\$related artists=\$artists searched=\$searched deeper=\$deeper found=\$found heard=\$heard dropped=\$dropped \" +"))
    }
}
