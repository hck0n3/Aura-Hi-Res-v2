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
    fun `Aura first, YouTube only fills after it, nothing of YouTube's cut before the gates`() {
        // Owner 2026-12-21 («Aura primero, YouTube rellena»; was «Aura propone la mitad», 2026-12-20).
        val yt = (1..10).map { "y$it" }
        val first = AuraCandidates.balance(yt, (1..5).map { "a$it" }) { it }
        assertEquals(15, first.size)
        assertEquals((1..5).map { "a$it" } + yt, first)
        assertEquals(listOf("a1", "y1", "y2"), AuraCandidates.balance(yt, listOf("a1")) { it }.take(3))
        assertEquals("one id once, Aura's place wins", listOf("y3", "y1", "y2"), AuraCandidates.balance(listOf("y1", "y2", "y3"), listOf("y3")) { it })
        assertEquals(yt, AuraCandidates.balance(yt, emptyList()) { it })
        assertEquals("YouTube brought nothing: Aura's alone", listOf("a1", "a2"), AuraCandidates.balance(emptyList(), listOf("a1", "a2")) { it })
        assertEquals(24, AuraCandidates.MAX_OWN_PER_BATCH)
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
        // Owner 2026-12-21 («Aura primero» and «arregla todos los fallos»).
        assertTrue("Aura proposes also when YouTube brought nothing", own.contains("    if (seeds.isEmpty()) return theirs\n"))
        assertTrue("always a full batch of Aura's", own.contains("val target = AuraCandidates.MAX_OWN_PER_BATCH\n"))
        assertTrue("seed batch woven also when empty", radio.contains("val sourceItems = if (!mixOwn) rawItems else withAuraOwnCandidates("))
        assertTrue("page woven also when empty", service.contains("if (styleGateQueue && !shapedPage) {\n                        next = withAuraOwnCandidates("))
        assertTrue("after an album or a list too", radio.contains("suspend fun tryContextRadio(): Boolean = runCatching {\n            // Owner 2026-12-21 («Aura primero, YouTube rellena»): after an album or a list too, Aura proposes first.\n            weaveOwn = true"))
        assertTrue("never grows from a drifted filler", own.contains("val seeds = auraSeedArtists(seedArtists)"))
        assertTrue("artists the gate would turn away are never searched", own.contains("if (offStyle.isNotEmpty()) related = related.filterNot { it in offStyle }"))
        assertTrue("parked: songs already found for the other similar artists", own.contains("val perArtist = offered.map { artist ->"))
        val logs = Regex("Timber[^\\n]*").findAll(own).map { it.value }.toList()
        assertTrue("counts only in the log", logs.all { "%s" !in it.substringAfter("site=%s") })
    }
}
