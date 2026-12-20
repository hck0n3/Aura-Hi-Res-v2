package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Owner 2026-12-20 («siento que domina más la cola de YouTube»; chose «Aura propone la mitad»). */
class AuraCandidatesTest {
    @Test
    fun `liked similar artists first, then new ones, never the one the queue follows`() {
        val weights = mapOf("aventura" to 3.0, "prince royce" to 1.0)
        val picked = AuraCandidates.pickArtists(
            related = listOf("frank reyes", "Prince Royce", "aventura", "romeo santos", "zacarías ferreira"),
            seeds = listOf("Romeo Santos"),
            weight = { weights[it] ?: 0.0 },
            recent = emptyList(),
        )
        assertEquals(listOf("aventura", "prince royce", "frank reyes", "zacarías ferreira"), picked)
    }

    @Test
    fun `artists used in the last batches wait for the others`() {
        val picked = AuraCandidates.pickArtists(
            related = listOf("a", "b", "c", "d", "e", "f"),
            seeds = emptyList(),
            weight = { 0.0 },
            recent = listOf("a", "b"),
        )
        assertEquals(listOf("c", "d", "e", "f"), picked)
        val again = AuraCandidates.pickArtists(listOf("a", "b", "c"), emptyList(), { 0.0 }, recent = listOf("a", "b"))
        assertEquals(listOf("c", "a", "b"), again)
    }

    @Test
    fun `one and one, YouTube first, no id twice, the rest after`() {
        val woven = AuraCandidates.interleave(listOf("y1", "y2", "y3", "y4"), listOf("a1", "y2", "a2")) { it }
        assertEquals(listOf("y1", "a1", "y2", "y3", "a2", "y4"), woven)
        assertEquals(listOf("y1"), AuraCandidates.interleave(listOf("y1"), emptyList<String>()) { it })
    }

    private fun src(path: String): String {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main").isDirectory }
        return File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
    }

    @Test
    fun `Aura's songs are woven in at the three places YouTube's radio enters, before the gates`() {
        val service = src("playback/MusicService.kt")
        assertTrue(service.contains("withAuraOwnCandidates(next, curArtists, pageOriginContextId, \"pagination\")"))
        assertTrue(service.indexOf("\"pagination\")") < service.indexOf("exactStyleFilter(\n                            items = next,"))
        assertTrue(service.contains("withAuraOwnCandidates(tail, tappedAnchor.artists.map { it.name }, queue.contextId, \"tap\")"))
        val radio = src("playback/RadioContinuationEngine.kt")
        assertTrue(radio.contains("mixOwn: Boolean = weaveOwn,"))
        assertTrue(radio.contains("val playableItems = sourceItems.filterNot"))
        val own = src("playback/AuraOwnCandidates.kt")
        assertTrue("never for a mood, a chip or a one-artist request", own.contains("if (activeMoodParams != null || exactStyle.chipSteered) return theirs"))
        assertTrue(own.contains("RequestArtistTargets.get(originContextId) != null) return theirs"))
        assertTrue("bounded wait", own.contains("withTimeoutOrNull(OWN_WAIT_MS)"))
        assertTrue("unheard only", own.contains("!mi.isHeardForSmartQueue(queued)"))
        val logs = Regex("Timber[^\\n]*").findAll(own).map { it.value }.toList()
        assertTrue("counts only in the log", logs.all { "%s" !in it.substringAfter("site=%s") })
    }
}
