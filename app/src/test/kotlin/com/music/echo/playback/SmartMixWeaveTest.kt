package iad1tya.echo.music.playback

import iad1tya.echo.music.dislike.DislikeMatch
import iad1tya.echo.music.dislike.DislikeStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** «Mezcla inteligente»: where the suggestions go, which songs may be one, and what «Quitar todas» removes. */
class SmartMixWeaveTest {

    private fun own(n: Int) = (1..n).map { "own-$it" }
    private fun sug(n: Int) = (1..n).map { "sug-$it" }
    private fun isSug(s: String) = s.startsWith("sug-")

    @Test
    fun `K is one suggestion per three songs, capped at thirty`() {
        assertEquals(0, SmartMixWeave.suggestionCount(0))
        assertEquals(0, SmartMixWeave.suggestionCount(2))
        assertEquals(1, SmartMixWeave.suggestionCount(3))
        assertEquals(3, SmartMixWeave.suggestionCount(11))
        assertEquals(30, SmartMixWeave.suggestionCount(90))
        assertEquals(30, SmartMixWeave.suggestionCount(500))
    }

    @Test
    fun `one in three, at positions 3, 6, 9, never first and never two in a row`() {
        for (n in 0..120) {
            val woven = SmartMixWeave.weave(own(n), sug(40))
            val k = SmartMixWeave.suggestionCount(n)
            val at = woven.indices.filter { isSug(woven[it]) }
            assertEquals("n=$n", k, at.size)
            assertEquals("n=$n positions", (1..k).map { it * 3 - 1 }, at)
            if (woven.isNotEmpty()) assertFalse("n=$n opens with a suggestion", isSug(woven.first()))
            assertTrue("n=$n two in a row", woven.zipWithNext().none { (a, b) -> isSug(a) && isSug(b) })
        }
    }

    @Test
    fun `the own order and the suggestions' order are both kept`() {
        val woven = SmartMixWeave.weave(own(50), sug(12))
        assertEquals(own(50), woven.filterNot(::isSug))
        assertEquals(sug(12), woven.filter(::isSug))
    }

    @Test
    fun `fewer suggestions than K only fills the first slots, and none leaves the list as it was`() {
        val woven = SmartMixWeave.weave(own(30), sug(2))
        assertEquals(listOf(2, 5), woven.indices.filter { isSug(woven[it]) })
        assertEquals(own(30), SmartMixWeave.weave(own(30), emptyList()))
        assertEquals(own(2), SmartMixWeave.weave(own(2), sug(5)))
    }

    /**
     * Ported from N-Zik's `display positions balance gaps and retain sequential insertion order` (SmartShuffleRecommendationsTest,
     * N-Zik-Group/N-Zik@e769d0a, GPL-3.0): both groups survive in order and the gap between consecutive suggestions is even —
     * here exactly [SmartMixWeave.PERIOD], where N-Zik's random offset allowed 5..6.
     */
    @Test
    fun `ported spacing - balanced gaps and sequential order`() {
        val songs = (0 until 20).toList()
        val recommendations = (20 until 26).toList()
        val projected = SmartMixWeave.weave(songs, recommendations)
        assertEquals(songs, projected.filter { it in songs })
        assertEquals(recommendations, projected.filter { it in recommendations })
        val indices = projected.indices.filter { projected[it] in recommendations }
        assertTrue(indices.zipWithNext().all { (previous, next) -> next - previous == SmartMixWeave.PERIOD })
    }

    /** What playQueue drops after the weave goes before it: K counts only songs that play, and no two suggestions meet. */
    @Test
    fun `own songs - duplicates, hidden videos and unavailable songs not on disk are left out before the weave`() {
        data class S(val id: String, val video: Boolean = false)
        val songs = listOf(S("a"), S("b"), S("a"), S("v", video = true), S("gone"), S("gone-cached"), S("c"))
        val unavailable = setOf("gone", "gone-cached")
        val cached = setOf("gone-cached")
        val playable = SmartMixWeave.playableOwn(
            songs,
            id = { it.id },
            isHidden = { it.video },
            isUnavailable = { it in unavailable && it !in cached },
        )
        assertEquals(listOf("a", "b", "gone-cached", "c"), playable.map { it.id })
        assertEquals(1, SmartMixWeave.suggestionCount(playable.size))
        // Nothing hidden or unavailable: only the duplicate row goes.
        assertEquals(6, SmartMixWeave.playableOwn(songs, { it.id }, { false }, { false }).size)
    }

    @Test
    fun `own songs - only this lap's unheard ones, each once, no needless same-artist pairs`() {
        val songs = (1..30).map { it to "artist-${it % 6}" }
        val heard = setOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10)
        repeat(20) { seed ->
            val ordered = SmartMixWeave.orderOwn(songs, { it.first in heard }, { it.second }, Random(seed))
            // The heard tail is left out: with shuffle off nothing would stop it from playing again (rows 87/92/322).
            assertEquals(songs.filter { it.first !in heard }.toSet(), ordered.toSet())
            assertEquals(20, ordered.size)
            val pairs = ordered.zipWithNext().count { (a, b) -> a.second == b.second }
            assertEquals("seed $seed: back-to-back same artist", 0, pairs)
        }
        // Start over (nothing heard): the whole list. Everything heard: nothing — the caller plays the ordinary shuffle.
        assertEquals(30, SmartMixWeave.orderOwn(songs, { false }, { it.second }, Random(1)).size)
        assertTrue(SmartMixWeave.orderOwn(songs, { true }, { it.second }, Random(1)).isEmpty())
    }

    @Test
    fun `only new, wanted, available songs are suggested, each once, up to the limit`() {
        data class C(val id: String, val artist: String?, val album: String?, val owned: Boolean = false)
        val disliked = DislikeStore.Disliked(songs = setOf("s-dis"), artists = setOf("UCdis"), albums = setOf("MPREbdis"))
        val candidates = listOf(
            C("in-list", "UCa", null),
            C("s-dis", "UCa", null),
            C("by-disliked-artist", "UCdis", null),
            C("on-disliked-album", "UCa", "MPREbdis"),
            C("library", "UCa", null, owned = true),
            C("gone", "UCa", null),
            C("ok-1", "UCa", null),
            C("ok-1", "UCa", null),
            C("ok-2", null, null),
            C("ok-3", "UCb", "MPREb1"),
            C("ok-4", "UCc", null),
        )
        val picked = SmartMixWeave.pickSuggestions(
            candidates = candidates,
            limit = 3,
            id = { it.id },
            excludedIds = setOf("in-list"),
            isOwned = { it.owned },
            isDisliked = { DislikeMatch.isDisliked(disliked, it.id, listOf(it.artist), it.album) },
            isUnavailable = { it == "gone" },
        )
        assertEquals(listOf("ok-1", "ok-2", "ok-3"), picked.map { it.id })
        // A video while «hide videos» is on: playQueue would drop it after the weave, so it is never picked.
        val withoutVideo = SmartMixWeave.pickSuggestions(
            candidates = candidates,
            limit = 3,
            id = { it.id },
            excludedIds = setOf("in-list"),
            isOwned = { it.owned },
            isDisliked = { DislikeMatch.isDisliked(disliked, it.id, listOf(it.artist), it.album) },
            isUnavailable = { it == "gone" },
            isHidden = { it.id == "ok-2" },
        )
        assertEquals(listOf("ok-1", "ok-3", "ok-4"), withoutVideo.map { it.id })
        assertTrue(SmartMixWeave.pickSuggestions(candidates, 0, { it.id }, emptySet(), { false }, { false }, { false }).isEmpty())
    }

    @Test
    fun `remove-all takes every suggestion but the playing one, from the end first`() {
        val flags = listOf(false, false, true, false, true, true, false, true, true)
        assertEquals(listOf(7..8, 4..5, 2..2), SmartMixWeave.removalRanges(flags, keep = 0))
        assertEquals(listOf(8..8, 4..5, 2..2), SmartMixWeave.removalRanges(flags, keep = 7))
        assertEquals(listOf(7..8, 5..5, 2..2), SmartMixWeave.removalRanges(flags, keep = 4))
        assertTrue(SmartMixWeave.removalRanges(listOf(false, true), keep = 1).isEmpty())
        // Applying them in order leaves exactly the own songs plus the kept one, in their order.
        val queue = flags.indices.toMutableList()
        SmartMixWeave.removalRanges(flags, keep = 4).forEach { r -> repeat(r.count()) { queue.removeAt(r.first) } }
        assertEquals(listOf(0, 1, 3, 4, 6), queue)
    }

    /** Row 94(e): the list's coverage follows which suggestions on the timeline are in the list now, each once. */
    @Test
    fun `coverage counts the suggestions in the list, added or taken out by any road`() {
        val queued = listOf("sug-1", "sug-2", "sug-3")
        assertEquals(40, SmartMixWeave.coverageWithAdded(40, queued, listOf("own-1", "own-2")))
        // «+» on sug-1, then «Añadir a lista» on sug-2: both count.
        assertEquals(42, SmartMixWeave.coverageWithAdded(40, queued, listOf("own-1", "sug-1", "sug-2")))
        // sug-1 taken out of the list again: it stops counting (shuffle-on then removes it from the queue).
        assertEquals(41, SmartMixWeave.coverageWithAdded(40, queued, listOf("own-1", "sug-2")))
        // In the list twice, or twice on the timeline: once.
        assertEquals(41, SmartMixWeave.coverageWithAdded(40, queued + "sug-2", listOf("sug-2", "sug-2")))
        // A song of the list that is not a suggestion on the timeline is already in the base.
        assertEquals(40, SmartMixWeave.coverageWithAdded(40, emptyList(), listOf("sug-9")))
    }

    @Test
    fun `the source playlist is read only from an own playlist's context`() {
        assertEquals("p1", SmartMixWeave.sourcePlaylistId("PL:p1"))
        assertEquals(null, SmartMixWeave.sourcePlaylistId("OL:PLx"))
        assertEquals(null, SmartMixWeave.sourcePlaylistId("AL:MPREb"))
        assertEquals(null, SmartMixWeave.sourcePlaylistId("PL:"))
        assertEquals(null, SmartMixWeave.sourcePlaylistId(null))
    }

    /** Registry row 2072: «Me gusta» is a source too, and no other automatic list is. */
    @Test
    fun `the liked songs are a source of their own`() {
        assertEquals("LP_LIKED", SmartMixWeave.sourcePlaylistId("AP:liked"))
        for (other in listOf("AP:downloaded", "AP:cached", "AP:taste-mix", "AP:liked2")) assertEquals(other, null, SmartMixWeave.sourcePlaylistId(other))
    }

    @Test
    fun `the related songs are taken one lane at a time, once each, and no artist fills the head`() {
        val artist = mapOf("a" to "X", "b" to "x ", "c" to "X", "d" to "Y", "e" to null, "f" to null, "g" to null)
        val out = SmartMixWeave.blend(listOf(listOf("a", "b", "c"), listOf("d", "a", "e"), listOf("f", "g")), { it }, { artist[it] })
        assertEquals(listOf("a", "d", "f", "b", "g", "e", "c"), out)
        assertEquals(emptyList<String>(), SmartMixWeave.blend(emptyList<List<String>>(), { it }, { null }))
    }

    /** Registry row 2070: the tempo pass moves only measured own songs, a few places, and never a suggestion. */
    @Test
    fun `the tempo pass smooths the own songs and leaves every suggestion in its place`() {
        val tempo = mapOf("a" to 80.0, "b" to 160.0, "c" to 82.0, "d" to 158.0)
        val items = listOf("a", "b", "S1", "c", "d", "S2", "e", "f")
        val out = SmartMixWeave.smoothTempo(items, tempoOf = { tempo[it] }, artistOf = { "artist-$it" })
        assertEquals(items.toSet(), out.toSet())
        assertEquals(items.size, out.size)
        for (fixed in listOf("S1", "S2", "e", "f")) assertEquals(fixed, items.indexOf(fixed), out.indexOf(fixed))
        fun jumps(l: List<String>) = l.mapNotNull { tempo[it] }.zipWithNext { x, y -> kotlin.math.abs(x - y) }.sum()
        assertTrue("$out", jumps(out) < jumps(items))
        // Nothing measured: the order is untouched.
        assertEquals(items, SmartMixWeave.smoothTempo(items, tempoOf = { null }, artistOf = { null }))
    }

    @Test
    fun `the tempo pass never puts an artist beside itself, block borders included`() {
        repeat(200) { round ->
            val random = Random(round)
            val own = SmartMixWeave.orderOwn(List(120) { it }, heard = { false }, artistOf = { "a${it % 8}" }, random = random)
            val tempo = own.associateWith { 60.0 + random.nextInt(120) }
            fun pairs(l: List<Int>) = l.zipWithNext().count { (x, y) -> x % 8 == y % 8 }
            val out = SmartMixWeave.smoothTempo(own, tempoOf = { tempo[it] }, artistOf = { "a${it % 8}" })
            assertTrue("round $round", pairs(out) <= pairs(own))
        }
    }

    @Test
    fun `the tempo pass keeps every song of a long list and stays cheap`() {
        val items = List(5000) { it }
        val started = System.nanoTime()
        val out = SmartMixWeave.smoothTempo(items, tempoOf = { 70.0 + (it * 37) % 110 }, artistOf = { "a${it % 40}" })
        assertEquals(items, out.sorted())
        assertTrue(items.indices.all { kotlin.math.abs(out.indexOf(it) - it) <= QueueEnergy.MAX_SHIFT })
        assertTrue("took too long", System.nanoTime() - started < 20_000_000_000L)
    }
}
