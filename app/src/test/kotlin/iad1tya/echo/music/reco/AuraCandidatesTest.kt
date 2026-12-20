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
            count = 4,
        )
        assertEquals(listOf("aventura", "prince royce", "frank reyes", "zacarías ferreira"), picked)
        val hidden = AuraCandidates.pickArtists(listOf("a", "b"), emptyList(), { 0.0 }, emptyList(), count = 4, excluded = setOf("a"))
        assertEquals("«No recomendar» never searched", listOf("b"), hidden)
    }

    @Test
    fun `artists used in the last batches wait for the others`() {
        val picked = AuraCandidates.pickArtists(
            related = listOf("a", "b", "c", "d", "e", "f"),
            seeds = emptyList(),
            weight = { 0.0 },
            recent = listOf("a", "b"),
            count = 4,
        )
        assertEquals(listOf("c", "d", "e", "f"), picked)
        val again = AuraCandidates.pickArtists(listOf("a", "b", "c"), emptyList(), { 0.0 }, recent = listOf("a", "b"), count = 4)
        assertEquals(listOf("c", "a", "b"), again)
    }

    @Test
    fun `one and one, YouTube first, no id twice, the rest after`() {
        val woven = AuraCandidates.interleave(listOf("y1", "y2", "y3", "y4"), listOf("a1", "y2", "a2")) { it }
        assertEquals(listOf("y1", "a1", "y2", "y3", "a2", "y4"), woven)
        assertEquals(listOf("y1"), AuraCandidates.interleave(listOf("y1"), emptyList<String>()) { it })
    }

    @Test
    fun `half and half, and YouTube fills what Aura could not`() {
        val yt = (1..10).map { "y$it" }
        val half = AuraCandidates.balance(yt, (1..5).map { "a$it" }) { it }
        assertEquals(10, half.size)
        assertEquals(5, half.count { it.startsWith("a") })
        val few = AuraCandidates.balance(yt, listOf("a1")) { it }
        assertEquals(10, few.size)
        assertEquals(listOf("y1", "a1", "y2"), few.take(3))
        assertEquals(yt, AuraCandidates.balance(yt, emptyList()) { it })
        assertEquals(13, AuraCandidates.ownTarget(25))
        assertEquals(24, AuraCandidates.ownTarget(50))
        assertEquals(4, AuraCandidates.artistsFor(13))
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
        assertTrue("bounded wait", own.contains("withTimeoutOrNull(OWN_WAIT_MS) { searches.joinAll() }"))
        assertTrue("lookups on the service scope, never cut short", own.contains("searches += scope.launch(Dispatchers.IO + SilentHandler)"))
        assertTrue("a failed search is not stored", own.contains("if (result != null) {"))
        assertTrue("«No recomendar» songs and artists left out", own.contains("mi.mediaId !in disliked.songs"))
        assertTrue("«Ahorro de datos» asks nothing new", own.contains("val network = !dataStore.get(iad1tya.echo.music.constants.DataSaverEnabledKey, false)"))
        assertTrue("no wait when the player is parked", radio.contains("wait = !resumeAfterSeed && !advanceIntoRadioRequested,"))
        assertTrue("unheard only", own.contains("!mi.isHeardForSmartQueue(queued)"))
        val logs = Regex("Timber[^\\n]*").findAll(own).map { it.value }.toList()
        assertTrue("counts only in the log", logs.all { "%s" !in it.substringAfter("site=%s") })
    }
}
