package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1410 (owner 2026-12-16: «estoy escuchando merengue y se me desvía por ratos a salsa, bachata y cumbia… eso solo es un ejemplo,
 * quiero que se cumpla en general para todos los que detecte… y si hay varios géneros también»). The rules are general: every case
 * below goes through the same taxonomy ([MusicStyle]) and the same verdict ([StyleContinuity.verdict]), for several genre families.
 */
class SessionStyleTest {

    private fun target(vararg styles: String, language: String? = null, christian: Boolean = false) =
        StyleContinuity.Target(styles.toSet(), language, christian)

    /** A candidate whose ARTIST is known as [artistStyle] (learned from titles, or its Last.fm / MusicBrainz tags). */
    private fun artist(artistStyle: String?, family: String? = null, language: String? = null, own: Boolean = false, year: Int? = null) =
        StyleContinuity.Candidate(
            textStyle = null,
            learnedStyle = artistStyle,
            genre = MusicStyle.GenreInfo(null, family),
            language = language,
            ownArtist = own,
            fromSearch = false,
            year = year,
        )

    private fun play(
        id: String,
        style: String?,
        kept: Boolean = true,
        artist: String? = "a$id",
        family: String? = MusicStyle.familyOf(style),
        chosen: Boolean = true,
    ) = SessionStyle.Play(id, artist, style, family, kept, chosen)

    // --- Classification: what the artists' tags (MusicBrainz / Last.fm) and iTunes genres say ----------------------------------

    @Test
    fun `tags name the sub-genre, iTunes umbrella genres only the family`() {
        assertEquals("merengue", MusicStyle.fromText("merengue"))
        assertEquals("salsa", MusicStyle.fromText("salsa"))
        assertEquals("bachata", MusicStyle.fromText("bachata"))
        assertEquals("cumbia", MusicStyle.fromText("cumbia"))
        assertEquals("metal", MusicStyle.fromText("heavy metal"))
        assertEquals("rock", MusicStyle.fromText("hard rock"))
        assertEquals("trap", MusicStyle.fromText("trap"))
        assertEquals("rap", MusicStyle.fromText("hip hop"))
        assertEquals("house", MusicStyle.fromText("deep house"))
        // «Tropical» and «Salsa y Tropical» (iTunes) say only the family: the cause of the merengue drift when nothing else is known.
        assertEquals(MusicStyle.GenreInfo(null, MusicStyle.FAMILY_TROPICAL), MusicStyle.fromGenre("Tropical"))
        assertEquals(MusicStyle.GenreInfo(null, MusicStyle.FAMILY_TROPICAL), MusicStyle.fromGenre("Salsa y Tropical"))
        // Every one of them is the SAME family: only the sub-genre tells them apart.
        val tropical = listOf("merengue", "salsa", "bachata", "cumbia", "vallenato").map { MusicStyle.familyOf(it) }.toSet()
        assertEquals(setOf(MusicStyle.FAMILY_TROPICAL), tropical)
    }

    // --- Single-genre session: strict -----------------------------------------------------------------------------------------

    @Test
    fun `a merengue session turns away salsa, bachata and cumbia artists, keeps merengue and its own artists`() {
        val merengue = target("merengue", language = TitleLanguage.ES)
        assertEquals(StyleContinuity.Verdict.MATCH, StyleContinuity.verdict(merengue, artist("merengue")))
        for (other in listOf("salsa", "bachata", "cumbia", "vallenato", "reggaeton")) {
            assertEquals(other, StyleContinuity.Verdict.OFF, StyleContinuity.verdict(merengue, artist(other)))
        }
        // The seed's own artist stays whatever its tags say.
        assertEquals(StyleContinuity.Verdict.MATCH, StyleContinuity.verdict(merengue, artist("bachata", own = true)))
    }

    @Test
    fun `an unknown sub-genre is neutral, never a reject, unless its family is plainly another`() {
        val merengue = target("merengue")
        assertEquals(StyleContinuity.Verdict.UNKNOWN, StyleContinuity.verdict(merengue, artist(null)))
        assertEquals(StyleContinuity.Verdict.UNKNOWN, StyleContinuity.verdict(merengue, artist(null, family = MusicStyle.FAMILY_TROPICAL)))
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(merengue, artist(null, family = MusicStyle.FAMILY_REGIONAL)))
    }

    @Test
    fun `the same rule holds in other genre families`() {
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(target("metal"), artist("pop")))
        assertEquals(StyleContinuity.Verdict.MATCH, StyleContinuity.verdict(target("metal"), artist("metal")))
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(target("trap"), artist("rnb")))
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(target("rap"), artist("reggaeton")))
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(target("house"), artist("trance")))
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(target("jazz"), artist("classical")))
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(target("corridos"), artist("cumbia")))
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(target("kpop"), artist("jpop")))
    }

    // --- Mixed session: every cluster the user plays, nothing in between ------------------------------------------------------

    @Test
    fun `a merengue plus bachata session accepts both and still turns away salsa and cumbia`() {
        val mixed = target("merengue", "bachata")
        assertEquals(StyleContinuity.Verdict.MATCH, StyleContinuity.verdict(mixed, artist("merengue")))
        assertEquals(StyleContinuity.Verdict.MATCH, StyleContinuity.verdict(mixed, artist("bachata")))
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(mixed, artist("salsa")))
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(mixed, artist("cumbia")))
    }

    @Test
    fun `the session follows what the user keeps playing, never a skip, a lone song or a generic style`() {
        // Merengue seed; the user keeps two bachatas among merengues: bachata joins the session.
        val plays = listOf(play("1", "merengue"), play("2", "bachata"), play("3", "merengue"), play("4", "bachata"))
        assertEquals(setOf("bachata"), SessionStyle.joined(plays, setOf("merengue")))
        // One kept salsa is not enough; skipped salsas never count.
        val skipped = listOf(play("1", "merengue"), play("2", "salsa"), play("3", "salsa", kept = false), play("4", "salsa", kept = false))
        assertTrue(SessionStyle.joined(skipped, setOf("merengue")).isEmpty())
        // Unknown and generic styles add nothing.
        assertTrue(SessionStyle.joined(listOf(play("1", null), play("2", null), play("3", "pop"), play("4", "pop")), setOf("merengue")).isEmpty())
        // Three kept songs in a row of one style the user changed to: that style joins even as a small share.
        val many = (1..20).map { play("m$it", "rock") } + listOf(play("x1", "metal"), play("x2", "metal"), play("x3", "metal"))
        assertEquals(setOf("metal"), SessionStyle.joined(many, setOf("rock")))
        // A single-style session the user keeps listening to stays strict.
        assertTrue(SessionStyle.joined((1..10).map { play("$it", "merengue") }, setOf("merengue")).isEmpty())
        // With the seed's style unknown, what the user kept decides.
        assertEquals(setOf("merengue"), SessionStyle.joined(listOf(play("1", "merengue"), play("2", "merengue"), play("3", null)), null))
    }

    // Row 1414: only what the USER chose counts; what the smart queue put there never locks in its own drift.
    @Test
    fun `fillers the queue let in never join the session, however they were heard`() {
        // Merengue seed; the queue let in salsas as unknown fillers that were later found to be salsa, all heard to the end.
        val fillers = listOf(play("1", "merengue")) + (1..6).map { play("s$it", "salsa", chosen = false) }
        assertTrue(SessionStyle.joined(fillers, setOf("merengue")).isEmpty())
        // Not even three in a row, and not when the seed's own style is unknown (the first leaked style never becomes the session's).
        assertTrue(SessionStyle.joined((1..3).map { play("c$it", "cumbia", chosen = false) }, setOf("merengue")).isEmpty())
        assertTrue(SessionStyle.joined(listOf(play("seed", null)) + (1..4).map { play("c$it", "cumbia", chosen = false) }, null).isEmpty())
        // A real mixed session the user plays himself still works, with the fillers around it ignored.
        val mixed = listOf(play("m1", "merengue"), play("b1", "bachata"), play("f1", "salsa", chosen = false), play("b2", "bachata"))
        assertEquals(setOf("bachata"), SessionStyle.joined(mixed, setOf("merengue")))
        // Three songs in a row the user chose of a new style: he changed genre.
        assertEquals(setOf("metal"), SessionStyle.joined((1..3).map { play("x$it", "metal") }, setOf("rock")))
        // A stray pick (2 of 10 of the user's own kept songs) is below the share a list's profile needs: no second genre.
        val stray = (1..4).map { play("m$it", "merengue") } + listOf(play("s1", "salsa")) + (5..8).map { play("m$it", "merengue") } +
            listOf(play("s2", "salsa"))
        assertTrue(SessionStyle.joined(stray, setOf("merengue")).isEmpty())
        assertTrue(SessionStyle.JOIN_MIN_SHARE > StyleContinuity.COLLECTION_STYLE_FLOOR)
    }

    @Test
    fun `a style shared by too small a part of the kept songs does not join`() {
        val plays = (1..15).map { play("m$it", "merengue") } + listOf(play("s1", "salsa"), play("x", "merengue"), play("s2", "salsa"))
        // 2 of 18 known kept songs is below the share a mixed playlist needs (COLLECTION_STYLE_FLOOR).
        assertTrue(SessionStyle.joined(plays, setOf("merengue")).isEmpty())
    }

    // --- Other axes stay as they were: language, era, faith -------------------------------------------------------------------

    @Test
    fun `a known other language, a known year outside the era and the language of a mixed session`() {
        val es = target("pop", language = TitleLanguage.ES)
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(es, artist(null, language = TitleLanguage.EN)))
        // A Spanish + English session (language unknown = mixed) judges no language.
        val mixed = target("pop")
        assertEquals(StyleContinuity.Verdict.UNKNOWN, StyleContinuity.verdict(mixed, artist(null, language = TitleLanguage.EN)))
        val eighties = StyleContinuity.Target(setOf("rock"), null, false, era = iad1tya.echo.music.playlistimport.MusicRequestEra.Range(1980, 1989))
        assertEquals(StyleContinuity.Verdict.OFF, StyleContinuity.verdict(eighties, artist("rock", year = 2015)))
        assertEquals(StyleContinuity.Verdict.MATCH, StyleContinuity.verdict(eighties, artist("rock", year = 1984)))
        assertEquals(StyleContinuity.Verdict.MATCH, StyleContinuity.verdict(eighties, artist("rock", year = null)))
    }

    // --- Seeds and the queued tail --------------------------------------------------------------------------------------------

    @Test
    fun `re-seeds come from kept songs that fit the session, never from a filler playing now`() {
        val plays = listOf(
            play("m1", "merengue"),
            play("s1", "salsa"), // kept but another style
            play("m2", "merengue", kept = false), // skipped
            play("u1", null, artist = "seed artist"), // unknown style, the seed's own artist
            play("m3", "merengue"),
        )
        val kept = SessionStyle.keptSeeds(plays, setOf("merengue"), setOf(MusicStyle.FAMILY_TROPICAL), setOf("seed artist"))
        assertEquals(listOf("m3", "u1", "m1"), kept)
        assertEquals("m3", SessionStyle.driftProofSeed("filler", kept, emptySet()))
        assertEquals("u1", SessionStyle.driftProofSeed("filler", kept, setOf("m3")))
        assertEquals("filler", SessionStyle.driftProofSeed("filler", emptyList(), emptySet()))
        // Row 1422 (supersedes row 1415's fallback): every kept seed already spent (the anchor among them): never the filler playing
        // now, whose radio is the drift. Row 1462 (supersedes row 1422's «the playing kept song, else the newest»): the kept seed
        // spent longest ago ([used] is in the order spent; a seed spent again counts at its last place), so the re-seeds rotate.
        assertEquals("anchor", SessionStyle.driftProofSeed("filler", listOf("anchor"), setOf("anchor")))
        assertEquals("m3", SessionStyle.driftProofSeed("filler", kept, kept.toSet()))
        assertEquals("m3", SessionStyle.driftProofSeed("u1", kept, kept.toSet()))
        assertEquals("m1", SessionStyle.driftProofSeed("u1", kept, listOf("anchor", "m1", "m3", "u1")))
        assertEquals("u1", SessionStyle.driftProofSeed("filler", kept, listOf("m3", "u1", "m1", "m3")))
        // With the style unknown the family decides; with nothing known only the own artists seed.
        assertEquals(listOf("m3", "s1", "m1"), SessionStyle.keptSeeds(plays, null, setOf(MusicStyle.FAMILY_TROPICAL), emptySet()))
        assertTrue(SessionStyle.keptSeeds(plays, null, emptySet(), emptySet()).isEmpty())
    }

    @Test
    fun `a song the smart queue added seeds only when its style is proven the session's`() {
        val plays = listOf(
            play("m1", "merengue"), // the user's
            play("f-merengue", "merengue", chosen = false), // a filler proven merengue
            play("f-salsa", "salsa", chosen = false), // a filler of the same family, another sub-genre
            play("f-unknown", null, family = MusicStyle.FAMILY_TROPICAL, chosen = false), // a filler known only by its family
            play("f-own", null, artist = "seed artist", chosen = false), // a filler by the context's own artist
        )
        // Row 1426: by the family alone (style unknown) only what the user chose seeds.
        assertEquals(listOf("m1"), SessionStyle.keptSeeds(plays, null, setOf(MusicStyle.FAMILY_TROPICAL), emptySet()))
        assertEquals(
            listOf("f-own", "f-merengue", "m1"),
            SessionStyle.keptSeeds(plays, setOf("merengue"), setOf(MusicStyle.FAMILY_TROPICAL), setOf("seed artist")),
        )
    }

    @Test
    fun `queued songs later proven another sub-genre leave, unknown and own ones stay`() {
        val queued = listOf(
            SessionStyle.Queued("merengue", "merengue", ownArtist = false),
            SessionStyle.Queued("salsa", "salsa", ownArtist = false),
            SessionStyle.Queued("cumbia", "cumbia", ownArtist = false),
            SessionStyle.Queued("bachata-own", "bachata", ownArtist = true),
            SessionStyle.Queued("unknown", null, ownArtist = false),
        )
        assertEquals(setOf("salsa", "cumbia"), SessionStyle.offStyleQueued(queued, setOf("merengue")))
        assertEquals(setOf("salsa", "cumbia"), SessionStyle.offStyleQueued(queued, setOf("merengue", "bachata")))
        assertTrue(SessionStyle.offStyleQueued(queued, null).isEmpty())
    }

    @Test
    fun `style lookups are bounded and never repeat an artist`() {
        val names = listOf("A", "a ", "B", "C", "D", "E", "F", "G")
        assertEquals(listOf("A", "B", "C", "D", "E"), SessionStyle.styleLookups(names, emptySet()))
        assertEquals(listOf("C", "D"), SessionStyle.styleLookups(names, setOf("a", "b"), max = 2))
        assertTrue(SessionStyle.styleLookups(names, emptySet(), max = -3).isEmpty())
        assertFalse(SessionStyle.STYLE_LOOKUPS_PER_BATCH > SessionStyle.STYLE_LOOKUPS_PER_QUEUE)
    }
}
