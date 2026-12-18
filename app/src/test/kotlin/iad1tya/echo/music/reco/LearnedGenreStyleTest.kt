package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1670 — owner 2026-12-18: «si sale algo nuevo también lo reconocería?» → «Que aprenda géneros nuevos». An iTunes genre
 * Aura does not know becomes a style of its own ([MusicStyle.learnedFromGenre]); umbrella labels never do, a known style is never
 * replaced, and the queue keeps such a genre together only when its seed follows it.
 */
class LearnedGenreStyleTest {

    private fun cand(genre: String?, learned: String? = null, text: String? = null, search: Boolean = false) =
        StyleContinuity.Candidate(
            textStyle = MusicStyle.fromText(text),
            learnedStyle = learned,
            // As the gate builds it: what [MusicStyle.fromGenre] reads, else the learned style.
            genre = MusicStyle.fromGenre(genre).let { g ->
                if (g.style == null && g.family == null) MusicStyle.GenreInfo(MusicStyle.learnedFromGenre(genre), null) else g
            },
            language = null,
            ownArtist = false,
            fromSearch = search,
        )

    private fun target(vararg styles: String) = StyleContinuity.Target(styles.toSet(), null, christian = false)

    @Test
    fun `an unknown concrete genre becomes a stable prefixed style`() {
        assertEquals("new:schlager", MusicStyle.learnedFromGenre("Schlager"))
        assertEquals("new:schlager", MusicStyle.learnedFromGenre("  SCHLAGER "))
        assertEquals("new:zydeco", MusicStyle.learnedFromGenre("Zydeco"))
        assertTrue(MusicStyle.isLearned(MusicStyle.learnedFromGenre("Schlager")))
        assertEquals("Schlager", MusicStyle.displayName("new:schlager"))
    }

    @Test
    fun `umbrella, Christian and known genres never become a learned style`() {
        listOf(
            "Pop", "Pop Latino", "Latin", "World", "Música del mundo", "Singer/Songwriter", "Cantautores", "Soundtrack",
            "Holiday", "Christmas", "Kids", "Family", "Oldies", "Acoustic", "Fitness",
            "Christian & Gospel", "Praise & Worship", "CCM", "Inspirational", "Música cristiana",
            "Música tropical", "Urbano latino", "Alternative", "Dance", "Regional Mexicano", "Salsa y Tropical",
            "Música Llanera", "Rock", "Hip-Hop/Rap", "Bachata", "K-Pop", "Reggaeton", "Electronic",
            "", "  ",
        ).forEach { assertNull(it, MusicStyle.learnedFromGenre(it)) }
        assertNull(MusicStyle.learnedFromGenre(null))
    }

    @Test
    fun `more iTunes umbrellas stay unknown and a learned id logs as new`() {
        for (g in listOf("Brazilian", "Vocal", "Instrumental", "Adult Contemporary", "Comedy", "Spoken Word", "Karaoke", "Easy Listening")) {
            assertNull(g, MusicStyle.learnedFromGenre(g))
        }
        assertEquals("new", MusicStyle.logId(MusicStyle.LEARNED_PREFIX + "hyperpop"))
        assertEquals("salsa", MusicStyle.logId("salsa"))
    }

    @Test
    fun `no learned id collides with a known style`() {
        MusicStyle.ALL.forEach { assertFalse(it.id, MusicStyle.isLearned(it.id)) }
    }

    @Test
    fun `a learned seed keeps its own genre and leaves the others out`() {
        val seed = target("new:schlager")
        assertEquals(StyleContinuity.Verdict.MATCH, StyleContinuity.verdict(seed, cand("Schlager")))
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(seed, cand("Zydeco")))
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(seed, cand("Rock")))
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(seed, cand("Pop", text = "Cumbia del amor")))
        // A known style wins over the learned genre of its artist, as anywhere else.
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(seed, cand("Schlager", learned = "rock")))
        // Unknown stays eligible: an umbrella genre, or nothing at all.
        assertEquals(StyleContinuity.Verdict.UNKNOWN, StyleContinuity.verdict(seed, cand("Pop")))
        assertEquals(StyleContinuity.Verdict.UNKNOWN, StyleContinuity.verdict(seed, cand(null)))
    }

    @Test
    fun `a known seed treats a learned genre as unknown, as before`() {
        val salsa = target("salsa")
        assertEquals(StyleContinuity.Verdict.UNKNOWN, StyleContinuity.verdict(salsa, cand("Schlager")))
        assertEquals(
            StyleContinuity.verdict(salsa, cand(null)),
            StyleContinuity.verdict(salsa, cand("Schlager")),
        )
        // A search result of the known style is judged as if its artist's genre were unknown.
        assertEquals(StyleContinuity.Verdict.MATCH, StyleContinuity.verdict(salsa, cand("Schlager", search = true)))
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(salsa, cand("Rock")))
    }

    @Test
    fun `queued songs of another learned genre leave a learned session, never a known one`() {
        val queued = listOf(
            SessionStyle.Queued("same", "new:schlager", ownArtist = false),
            SessionStyle.Queued("other", "new:zydeco", ownArtist = false),
            SessionStyle.Queued("rock", "rock", ownArtist = false),
            SessionStyle.Queued("unknown", null, ownArtist = false),
        )
        assertEquals(setOf("other", "rock"), SessionStyle.offStyleQueued(queued, setOf("new:schlager")))
        assertEquals(setOf("rock"), SessionStyle.offStyleQueued(queued, setOf("salsa")))
    }

    // Guard: the gate reads the learned style where the queue's styles are decided and judged, and never lets it stand in for a known one.
    @Test
    fun `the gate is wired to the learned style`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        val gate = File(root, "app/src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText()
        assertTrue(gate.contains("fun styleOrLearned(t: TrackText): String? = styleOf(t) ?: MusicStyle.learnedFromGenre(GenreLane.lookupGenre(genres, t.primary))"))
        // Fresh review: a learned style counts only where the known styles decide nothing (a list or session of a known style is
        // judged as before), the logs carry «new» instead of genre text, and a chip or a mood puts nothing out.
        assertTrue(gate.contains("val knownTrackStyles = poolTexts.map { styleOf(it) }"))
        assertTrue(gate.contains("val trackStyles = if ((StyleContinuity.collectionStyles(knownTrackStyles, nameStyle) ?: ContextLane.fewKnownStyles(knownTrackStyles)) != null) {"))
        assertTrue(gate.contains("val followsLearned = (st.lockedStyles.orEmpty() + detected.styles.orEmpty()).any { MusicStyle.isLearned(it) }"))
        assertTrue(gate.contains("val style = if (followsLearned) styleOrLearned(t) else styleOf(t)"))
        assertTrue(gate.contains("gateTarget.styles?.map { MusicStyle.logId(it) }?.sorted()?.joinToString(\"+\") ?: \"unknown\","))
        assertTrue(gate.contains("out for this queue (out=%d)\", MusicStyle.logId(style), st.skipRunStyles.size)"))
        assertTrue(gate.contains("val chipAsked = if (styleFree) st.skipRunStyles.toList() else listOfNotNull("))
        assertTrue(gate.contains("styles = styleOrLearned(t)?.let { setOf(it) },"))
        assertTrue(gate.contains("if (g.style == null && g.family == null) MusicStyle.GenreInfo(MusicStyle.learnedFromGenre(GenreLane.lookupGenre(genres, t.primary)), null) else g"))
        // MusicBrainz still asks about an anchor whose style is only learned (row 1463), and its known answer replaces the learned lock.
        assertTrue(gate.contains("val sessionTarget = target.styles?.filterNotTo(HashSet()) { MusicStyle.isLearned(it) }"))
        assertTrue(gate.contains("st.writeFor(generation) { if (st.lockedStyles.let { it == null || it.all { s -> MusicStyle.isLearned(s) } }) st.lockedStyles = setOf(style) }"))
        // No search is made of a learned style's id.
        assertTrue(gate.contains("val styles = gateTarget.styles?.filterNot { MusicStyle.isLearned(it) }"))
        assertTrue(gate.contains("val style = follow?.applied?.sorted()?.firstOrNull { !MusicStyle.isLearned(it) }"))
        val verdict = File(root, "app/src/main/kotlin/com/music/echo/reco/StyleContinuity.kt").readText()
        assertTrue(verdict.contains("?.takeUnless { MusicStyle.isLearned(it) && styles.none { s -> MusicStyle.isLearned(s) } }"))
    }
}
