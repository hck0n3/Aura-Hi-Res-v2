package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 526 — the playlist footer's «Canciones sugeridas» read what the playlist is (style, language, faith). */
class SuggestionFitTest {
    private fun e(title: String, artist: String, album: String? = null) = SuggestionFit.Entry(title, listOf(artist), album)

    private val salsa = listOf(
        e("Salsa para mi Dios", "A"), e("Salsa de la fe", "B"), e("Mi salsa cristiana", "C"),
        e("Salsa brava de alabanza", "D"), e("Salsa de gloria", "E"),
    )

    @Test
    fun `a playlist of salsa is read as salsa and a reggaeton song does not fit it`() {
        val profile = SuggestionFit.profileOf(salsa, emptyMap())
        assertTrue(profile.active)
        assertEquals(setOf("salsa"), profile.target.styles)
        assertFalse(SuggestionFit.fits(profile, e("Reggaeton para bailar", "Z")))
        assertTrue(SuggestionFit.fits(profile, e("Otra salsa más", "Y")))
        // nothing known about it: never held against it
        assertTrue(SuggestionFit.fits(profile, e("Un título cualquiera", "X")))
    }

    @Test
    fun `a small or mixed playlist is not judged at all`() {
        assertFalse(SuggestionFit.profileOf(salsa.take(3), emptyMap()).active)
        val mixed = listOf(
            e("Salsa uno", "A"), e("Cumbia uno", "B"), e("Rock uno", "C"), e("Merengue uno", "D"),
            e("Bachata uno", "E"), e("Trap uno", "F"), e("Punk uno", "G"), e("Metal uno", "H"),
        )
        val profile = SuggestionFit.profileOf(mixed, emptyMap())
        // many styles each under the 25 % share: no single style is imposed
        assertTrue(profile.target.styles == null || profile.target.styles!!.size >= 2 || !profile.target.active)
    }

    @Test
    fun `the songs that fit keep their order and go first, the others go last and none is dropped`() {
        val profile = SuggestionFit.profileOf(salsa, emptyMap())
        val entries = mapOf(
            "1" to e("Reggaeton uno", "Z1"), "2" to e("Salsa dos", "Z2"),
            "3" to e("Reggaeton tres", "Z3"), "4" to e("Salsa cuatro", "Z4"),
        )
        val ordered = SuggestionFit.order(profile, listOf("1", "2", "3", "4")) { entries[it] }
        assertEquals(listOf("2", "4", "1", "3"), ordered)
        // an unreadable playlist leaves the order alone
        val none = SuggestionFit.profileOf(emptyList(), emptyMap())
        assertEquals(listOf("1", "2", "3", "4"), SuggestionFit.order(none, listOf("1", "2", "3", "4")) { entries[it] })
    }

    // Owner 2026-12-16: «Mejorar lista … tiene que ser inteligente: ofrece de acuerdo al contenido de la lista: género, años, artistas,
    // idioma, religión».
    private fun n(title: String, artist: String, album: String? = null, year: Int? = null) =
        SuggestionFit.Entry(title, listOf(artist), album, year)
    private val neutral = listOf("A", "B", "C", "D", "E").map { n("Xq$it", it) }

    // Row 1410 (owner 2026-12-16: «merengue… se me desvía a salsa, bachata y cumbia», for every genre, «también la Mezcla inteligente»):
    // the artists' sub-genre tags (MusicBrainz, stored Last.fm) read the list and judge the candidates, as in the smart queue; a list of
    // two sub-genres keeps both and nothing in between.
    @Test
    fun `the artists' sub-genre tags read the list, single or mixed, and judge the candidates`() {
        val one = SuggestionFit.Knowledge(
            musicBrainzStyles = mapOf("a" to "merengue", "b" to "merengue", "c" to "merengue", "d" to "merengue",
                "s" to "salsa", "k" to "bachata", "u" to "cumbia", "m" to "merengue"),
        )
        val merengue = SuggestionFit.profileOf(neutral, emptyMap(), knowledge = one)
        assertEquals(setOf("merengue"), merengue.target.styles)
        assertTrue(SuggestionFit.fits(merengue, n("Mm", "M")))
        assertFalse(SuggestionFit.fits(merengue, n("Ss", "S")))
        assertFalse(SuggestionFit.fits(merengue, n("Kk", "K")))
        assertFalse(SuggestionFit.fits(merengue, n("Uu", "U")))
        assertTrue("unknown sub-genre: neutral", SuggestionFit.fits(merengue, n("Ww", "W")))

        val two = one.copy(musicBrainzStyles = one.musicBrainzStyles + mapOf("c" to "bachata", "d" to "bachata"))
        val mixed = SuggestionFit.profileOf(neutral, emptyMap(), knowledge = two)
        assertEquals(setOf("merengue", "bachata"), mixed.target.styles)
        assertTrue(SuggestionFit.fits(mixed, n("Mm", "M")))
        assertTrue(SuggestionFit.fits(mixed, n("Kk", "K")))
        assertFalse(SuggestionFit.fits(mixed, n("Ss", "S")))
        assertFalse(SuggestionFit.fits(mixed, n("Uu", "U")))

        // Same order as the queue's gate: stored Last.fm tags, then the titles' memory, then MusicBrainz.
        val order = SuggestionFit.Knowledge(
            styles = mapOf("x" to mapOf("rock" to 3)), lastFmStyles = mapOf("x" to "metal"), musicBrainzStyles = mapOf("x" to "pop", "y" to "trap"),
        )
        assertEquals("metal", SuggestionFit.artistStyle(order, "X"))
        assertEquals("trap", SuggestionFit.artistStyle(order, " Y "))
        assertEquals(null, SuggestionFit.artistStyle(order, "Z"))
    }

    // Row 1412 (owner 2026-12-16: «todas las funciones que tengan que ver con música actúen inteligente así mismo»): «Para ti», the daily
    // mixes, the weekly discovery and the AI list judge what a seed brings by that seed's own profile, and the rest by the clusters of
    // the user's recent listening.
    @Test
    fun `one seed's profile keeps its sub-genre and judges nothing when nothing is known`() {
        val k = SuggestionFit.Knowledge(musicBrainzStyles = mapOf("elvis" to "merengue", "s" to "salsa", "k" to "bachata", "u" to "cumbia", "m" to "merengue"))
        val seed = SuggestionFit.seedProfile(n("Suavemente", "Elvis"), emptyMap(), k)
        assertEquals(setOf("merengue"), seed.target.styles)
        assertTrue(SuggestionFit.fits(seed, n("Mm", "M")))
        assertFalse(SuggestionFit.fits(seed, n("Ss", "S")))
        assertFalse(SuggestionFit.fits(seed, n("Kk", "K")))
        assertFalse(SuggestionFit.fits(seed, n("Uu", "U")))
        assertTrue("its own artist", SuggestionFit.fits(seed, n("Otra", "Elvis")))
        assertTrue("unknown: neutral", SuggestionFit.fits(seed, n("Ww", "W")))
        val unknown = SuggestionFit.seedProfile(n("Xq", "Nobody"), emptyMap(), k)
        assertFalse(unknown.judges)
        assertTrue(SuggestionFit.fits(unknown, n("Ss", "S")))
        // A seed whose artist iTunes files as Christian: a song known secular does not fit it.
        val genres = mapOf("church" to "Christian & Gospel", "rocker" to "Rock")
        val faith = SuggestionFit.seedProfile(n("Xq", "Church"), genres, k)
        assertTrue(faith.target.christian)
        assertFalse(SuggestionFit.fits(faith, n("Yy", "Rocker")))
    }

    @Test
    fun `a taste context keeps every style the user really plays and nothing in between`() {
        // 7 merengue, 2 bachata, 1 salsa: the playlist share (25 %) keeps only merengue; the taste share (15 %) keeps both.
        val artists = listOf("a", "b", "c", "d", "e", "f", "g", "h", "i", "j")
        val styles = listOf("merengue", "merengue", "merengue", "merengue", "merengue", "merengue", "merengue", "bachata", "bachata", "salsa")
        val k = SuggestionFit.Knowledge(musicBrainzStyles = artists.zip(styles).toMap() + mapOf("u" to "cumbia", "k" to "bachata", "s" to "salsa"))
        val entries = artists.map { n("Xq$it", it.uppercase()) }
        assertEquals(setOf("merengue"), SuggestionFit.profileOf(entries, emptyMap(), knowledge = k).target.styles)
        val taste = SuggestionFit.profileOf(entries, emptyMap(), knowledge = k, styleShare = SuggestionFit.TASTE_STYLE_SHARE)
        assertEquals(setOf("merengue", "bachata"), taste.target.styles)
        assertTrue(SuggestionFit.fits(taste, n("Kk", "K")))
        assertFalse("one salsa among ten is not a cluster", SuggestionFit.fits(taste, n("Ss", "S")))
        assertFalse(SuggestionFit.fits(taste, n("Uu", "U")))
    }

    // Row 1430 (review of rows 1412-1413; owner 2026-12-16: keep real mixed tastes, unknown never counts against a song): a taste
    // context keeps every language the user really plays and judges the faith only when the listening is clearly one way.
    @Test
    fun `a taste context keeps every language the user plays and judges faith only when clearly one way`() {
        val artists = listOf("a", "b", "c", "d", "e", "f", "g", "h")
        // 6 Spanish + 2 English (75 / 25): a playlist (70 %) reads Spanish only; the taste keeps both.
        val k = SuggestionFit.Knowledge(
            languages = artists.zip(listOf("es", "es", "es", "es", "es", "es", "en", "en")).associate { (a, l) -> a to mapOf(l to 3) } +
                mapOf("z" to mapOf("en" to 3), "p" to mapOf("pt" to 3)),
        )
        val entries = artists.map { n("Xq$it", it.uppercase()) }
        val playlist = SuggestionFit.profileOf(entries, emptyMap(), knowledge = k)
        assertEquals(TitleLanguage.ES, playlist.target.language)
        assertFalse(SuggestionFit.fits(playlist, n("Zz", "Z")))
        val taste = SuggestionFit.profileOf(entries, emptyMap(), knowledge = k, styleShare = SuggestionFit.TASTE_STYLE_SHARE, taste = true)
        assertEquals(setOf("es", "en"), taste.languages)
        assertTrue("English is one of the user's languages", SuggestionFit.fits(taste, n("Zz", "Z")))
        assertFalse("a language the user never plays", SuggestionFit.fits(taste, n("Pp", "P")))
        assertTrue("unknown language: neutral", SuggestionFit.fits(taste, n("Ww", "W")))

        // 7 proven Christian + 2 known secular + 1 unknown (70 %): a playlist is Christian and keeps a known rock song out; the taste does not.
        val faith = SuggestionFit.Knowledge(christianTags = artists.take(7).associateWith { true } + mapOf("i" to false, "j" to false, "k" to false))
        val ten = (artists + listOf("i", "j", "k")).take(10).map { n("Xq$it", it.uppercase()) }
        val rock = mapOf("rocker" to "Rock")
        assertTrue(SuggestionFit.profileOf(ten, rock, knowledge = faith).target.christian)
        assertFalse(SuggestionFit.fits(SuggestionFit.profileOf(ten, rock, knowledge = faith), n("Yy", "Rocker")))
        val christianTaste = SuggestionFit.profileOf(ten, rock, knowledge = faith, styleShare = SuggestionFit.TASTE_STYLE_SHARE, taste = true)
        assertFalse(christianTaste.target.christian)
        assertTrue(SuggestionFit.fits(christianTaste, n("Yy", "Rocker")))

        // 7 known secular + 2 proven Christian + 1 unknown: a playlist is secular and keeps a proven Christian song out; the taste does not.
        val secular = SuggestionFit.Knowledge(christianTags = artists.take(7).associateWith { false } + mapOf("i" to true, "j" to true, "k" to true, "t" to true))
        assertTrue(SuggestionFit.profileOf(ten, emptyMap(), knowledge = secular).secular)
        assertFalse(SuggestionFit.fits(SuggestionFit.profileOf(ten, emptyMap(), knowledge = secular), n("Tt", "T")))
        val secularTaste = SuggestionFit.profileOf(ten, emptyMap(), knowledge = secular, styleShare = SuggestionFit.TASTE_STYLE_SHARE, taste = true)
        assertFalse(secularTaste.secular)
        assertTrue(SuggestionFit.fits(secularTaste, n("Tt", "T")))
        // Clearly one way (10 of 10 secular): the taste judges the faith.
        val allSecular = SuggestionFit.Knowledge(christianTags = (artists + listOf("i", "j")).associateWith { false } + mapOf("t" to true))
        val tenSecular = (artists + listOf("i", "j")).map { n("Xq$it", it.uppercase()) }
        val clearTaste = SuggestionFit.profileOf(tenSecular, emptyMap(), knowledge = allSecular, styleShare = SuggestionFit.TASTE_STYLE_SHARE, taste = true)
        assertTrue(clearTaste.secular)
        assertFalse(SuggestionFit.fits(clearTaste, n("Tt", "T")))
    }

    @Test
    fun `a seed's language is its artist's unless two of its own words say one`() {
        val k = SuggestionFit.Knowledge(languages = mapOf("laura" to mapOf("en" to 3)))
        assertEquals(TitleLanguage.EN, SuggestionFit.seedProfile(n("Gloria", "Laura"), emptyMap(), k).target.language)
        assertEquals(TitleLanguage.ES, SuggestionFit.seedProfile(n("Quiero estar contigo", "Laura"), emptyMap(), k).target.language)
        assertEquals(null, SuggestionFit.seedProfile(n("Gloria", "Nobody"), emptyMap(), k).target.language)
    }

    @Test
    fun `an unknown seed keeps only the taste's languages and faith, never its style clusters`() {
        val k = SuggestionFit.Knowledge(musicBrainzStyles = mapOf("elvis" to "merengue", "s" to "salsa"), languages = mapOf("z" to mapOf("en" to 3)))
        val taste = SuggestionFit.Profile(StyleContinuity.Target(setOf("merengue"), null, false), emptySet(), emptyMap(), knowledge = k, languages = setOf("es"))
        val known = SuggestionFit.seedProfile(n("Suavemente", "Elvis"), emptyMap(), k)
        assertTrue(SuggestionFit.seedOrTaste(known, taste) === known)
        val unknown = SuggestionFit.seedOrTaste(SuggestionFit.seedProfile(n("Xq", "Nobody"), emptyMap(), k), taste)
        assertEquals(null, unknown.target.styles)
        assertTrue("the taste's style clusters do not judge an unknown seed", SuggestionFit.fits(unknown, n("Ss", "S")))
        assertFalse("the taste's language does", SuggestionFit.fits(unknown, n("Zz", "Z")))
        // A list too short to keep may take back what only its language held out.
        val spanish = SuggestionFit.Profile(StyleContinuity.Target(setOf("merengue"), TitleLanguage.ES, false), emptySet(), emptyMap(), knowledge = k)
        assertFalse(SuggestionFit.fits(spanish, n("Zz", "Z")))
        assertTrue(SuggestionFit.fits(SuggestionFit.withoutLanguage(spanish), n("Zz", "Z")))
        assertFalse("a known other style stays out", SuggestionFit.fits(SuggestionFit.withoutLanguage(spanish), n("Ss", "S")))
    }

    @Test
    fun `a suggestion with no seed is judged by the taste's languages and faith, never by its style clusters`() {
        val k = SuggestionFit.Knowledge(
            musicBrainzStyles = mapOf("s" to "salsa"), languages = mapOf("z" to mapOf("en" to 3)), christianTags = mapOf("t" to true),
        )
        val taste = SuggestionFit.Profile(
            StyleContinuity.Target(setOf("merengue"), null, false), emptySet(), emptyMap(), secular = true, knowledge = k, languages = setOf("es"),
        )
        val fit = SuggestionFit.languageAndFaith(taste)
        assertEquals(null, fit.target.styles)
        assertTrue("another style of the user's language stays", SuggestionFit.fits(fit, n("Ss", "S")))
        assertFalse("a language the user does not play", SuggestionFit.fits(fit, n("Zz", "Z")))
        assertFalse("proven Christian in a secular taste", SuggestionFit.fits(fit, n("Tt", "T")))
        assertTrue("unknown is never held against a song", SuggestionFit.fits(fit, n("Ww", "W")))
        // A taste that says nothing judges nothing.
        val silent = SuggestionFit.languageAndFaith(SuggestionFit.profileOf(emptyList(), emptyMap(), taste = true))
        assertTrue(SuggestionFit.fits(silent, n("Zz", "Z")) && SuggestionFit.fits(silent, n("Tt", "T")))
    }

    // Row 1432 (review of row 1431; owner 2026-12-16: keep real mixed tastes): the user's own forgotten favourites are judged only by
    // the faith, and only when the taste is clearly one way — never by the styles or languages they play now.
    @Test
    fun `the user's own forgotten favourites keep every style and language and are judged only by a clear faith`() {
        val k = SuggestionFit.Knowledge(
            musicBrainzStyles = mapOf("s" to "salsa"),
            languages = mapOf("z" to mapOf("en" to 3)),
            christianTags = mapOf("t" to true, "r" to false),
        )
        val clearlySecular = SuggestionFit.Profile(
            StyleContinuity.Target(setOf("merengue"), null, false), setOf("own"), emptyMap(), secular = true, knowledge = k, languages = setOf("es"),
        )
        assertFalse(SuggestionFit.fits(clearlySecular, n("Zz", "Z")))
        assertFalse(SuggestionFit.fits(clearlySecular, n("Ss", "S")))
        val forgotten = SuggestionFit.faithOnly(clearlySecular)
        assertTrue("a language the user plays less now", SuggestionFit.fits(forgotten, n("Zz", "Z")))
        assertTrue("a style the user plays less now", SuggestionFit.fits(forgotten, n("Ss", "S")))
        assertFalse("a proven Christian song against a clearly secular taste", SuggestionFit.fits(forgotten, n("Tt", "T")))
        assertTrue("one of the taste's own artists", SuggestionFit.verdictOf(forgotten, n("Oo", "Own")) == StyleContinuity.Verdict.MATCH)
        // A taste whose faith is not clearly one way judges nothing.
        val mixed = SuggestionFit.Profile(StyleContinuity.Target(setOf("merengue"), null, false), emptySet(), emptyMap(), knowledge = k, languages = setOf("es"))
        assertFalse(SuggestionFit.faithOnly(mixed).judges)
        assertTrue(SuggestionFit.fits(SuggestionFit.faithOnly(mixed), n("Tt", "T")))
    }

    // Row 1436: a seed's «two own words» are its title's, without the album or the credits in brackets.
    @Test
    fun `a seed's two own words are read from its title without the album or a featured credit`() {
        val k = SuggestionFit.Knowledge(languages = mapOf("laura" to mapOf("en" to 3)))
        assertEquals(TitleLanguage.EN, SuggestionFit.seedProfile(n("Gloria", "Laura", album = "Quiero contigo"), emptyMap(), k).target.language)
        assertEquals(TitleLanguage.EN, SuggestionFit.seedProfile(n("Quiero (feat. Yo Contigo)", "Laura"), emptyMap(), k).target.language)
        assertEquals(TitleLanguage.EN, SuggestionFit.seedProfile(n("Quiero [con Yo Contigo]", "Laura"), emptyMap(), k).target.language)
        assertEquals(TitleLanguage.ES, SuggestionFit.seedProfile(n("Quiero contigo (feat. Someone)", "Laura"), emptyMap(), k).target.language)
    }

    @Test
    fun `what is learned of the artists reads the list and judges a song whose title says nothing`() {
        val salsa = MusicStyle.fromText("salsa")!!
        val reggaeton = MusicStyle.fromText("reggaeton")!!
        val styles = SuggestionFit.Knowledge(
            styles = mapOf("a" to mapOf(salsa to 3), "b" to mapOf(salsa to 3), "c" to mapOf(salsa to 3), "d" to mapOf(salsa to 3), "z" to mapOf(reggaeton to 3)),
        )
        assertFalse("without what is learned, nothing is read", SuggestionFit.profileOf(neutral, emptyMap()).active)
        val profile = SuggestionFit.profileOf(neutral, emptyMap(), knowledge = styles)
        assertEquals(setOf(salsa), profile.target.styles)
        assertFalse(SuggestionFit.fits(profile, n("Zz", "Z")))
        assertTrue("nothing known: never held against it", SuggestionFit.fits(profile, n("Ww", "W")))

        val languages = SuggestionFit.Knowledge(
            languages = mapOf("a" to mapOf("es" to 3), "b" to mapOf("es" to 3), "c" to mapOf("es" to 3), "d" to mapOf("es" to 3), "z" to mapOf("en" to 3)),
        )
        val spanish = SuggestionFit.profileOf(neutral, emptyMap(), knowledge = languages)
        assertEquals(TitleLanguage.ES, spanish.target.language)
        assertFalse(SuggestionFit.fits(spanish, n("Zz", "Z")))
        assertTrue(SuggestionFit.fits(spanish, n("Ww", "W")))
    }

    @Test
    fun `a secular list keeps out songs proven Christian, never by a name`() {
        val genres = mapOf("a" to "Pop", "b" to "Pop", "c" to "Pop", "d" to "Pop", "e" to "Pop", "h" to "Christian & Gospel")
        val profile = SuggestionFit.profileOf(neutral, genres)
        assertTrue(profile.secular)
        assertFalse("iTunes says Christian", SuggestionFit.fits(profile, n("Xq", "H")))
        assertFalse("stored tags say Christian", SuggestionFit.fits(SuggestionFit.profileOf(neutral, genres, knowledge = SuggestionFit.Knowledge(christianTags = mapOf("t" to true))), n("Xq", "T")))
        assertFalse("the seed study says Christian", SuggestionFit.fits(SuggestionFit.profileOf(neutral, genres, knowledge = SuggestionFit.Knowledge(seedChristian = mapOf("t" to true))), n("Xq", "T")))
        // Row 41: a name is no proof.
        assertTrue(SuggestionFit.fits(profile, n("Xq", "Christian Nodal")))
        // One of the list's own artists always fits.
        assertTrue(SuggestionFit.fits(SuggestionFit.profileOf(neutral + n("Xq", "H"), genres), n("Yq", "H")))
        // Unknown faith is unknown: too few songs with a known faith is not a secular list.
        val unknown = SuggestionFit.profileOf(neutral, mapOf("a" to "Pop", "b" to "Pop"))
        assertFalse(unknown.secular)
        assertTrue(SuggestionFit.fits(unknown, n("Xq", "H")))
    }

    /** Owner 2026-12-17: the faith is the vote of every stored source; strong sources in conflict prove nothing either way. */
    @Test
    fun `strong sources in conflict neither prove a song Christian nor keep it out`() {
        val genres = mapOf("a" to "Pop", "b" to "Pop", "c" to "Pop", "d" to "Pop", "e" to "Pop", "h" to "Christian & Gospel")
        val conflict = SuggestionFit.Knowledge(musicBrainzFaith = mapOf("h" to false))
        val secular = SuggestionFit.profileOf(neutral, genres, knowledge = conflict)
        assertTrue(secular.secular)
        assertTrue("iTunes Christian, MusicBrainz secular: unknown", SuggestionFit.fits(secular, n("Xq", "H")))
        val record = SuggestionFit.Knowledge(itunesArtistGenres = mapOf("h" to "Salsa y Tropical"))
        // Row 1720 (owner 2026-12-20, «Género de iTunes como pista débil»): an ordinary iTunes genre on the artist's record no longer
        // outweighs a Christian source — iTunes albums say Christian, so the song is Christian and stays out of a secular list.
        assertFalse("an ordinary iTunes genre is only a hint", SuggestionFit.fits(SuggestionFit.profileOf(neutral, genres, knowledge = record), n("Xq", "H")))
        val mb = SuggestionFit.Knowledge(musicBrainzFaith = mapOf("m" to true))
        assertFalse("MusicBrainz alone proves it", SuggestionFit.fits(SuggestionFit.profileOf(neutral, genres, knowledge = mb), n("Xq", "M")))
    }

    /** Owner 2026-12-21 («verifica si la función de mejorar lista coincide con el contenido»): the faith is judged as the queue judges it. */
    @Test
    fun `a Christian list keeps out an artist voted secular without an iTunes genre, and the user's word on the faith counts`() {
        val list = listOf("uno", "dos", "tres", "cuatro").map { e("Gloria a Dios $it", it) }
        val mb = SuggestionFit.profileOf(list, emptyMap(), knowledge = SuggestionFit.Knowledge(musicBrainzFaith = mapOf("m" to false)))
        assertTrue(mb.target.christian)
        assertFalse("MusicBrainz says secular, no iTunes genre known", SuggestionFit.fits(mb, e("Xq", "M")))
        assertTrue("the song's own words are Christian", SuggestionFit.fits(mb, e("Gloria a Dios siempre", "M")))
        assertTrue("nothing known: never held against it", SuggestionFit.fits(mb, e("Xq", "Z")))
        val user = SuggestionFit.Knowledge(userFaith = mapOf("u" to false, "c" to true))
        val byUser = SuggestionFit.profileOf(list, mapOf("c" to "Pop"), knowledge = user)
        assertFalse("the user said «No es cristiana»", SuggestionFit.fits(byUser, e("Xq", "U")))
        assertEquals("the user said «Es cristiana»", StyleContinuity.Verdict.MATCH, SuggestionFit.verdictOf(byUser, e("Xq", "C")))
        // A secular list: the user's «Es cristiana» keeps the artist out; without it, iTunes «Pop» says secular and it fits.
        val genres = mapOf("a" to "Pop", "b" to "Pop", "c" to "Pop", "d" to "Pop", "e" to "Pop", "k" to "Pop")
        val secular = SuggestionFit.profileOf(neutral, genres, knowledge = SuggestionFit.Knowledge(userFaith = mapOf("k" to true)))
        assertTrue(secular.secular)
        assertFalse(SuggestionFit.fits(secular, n("Xq", "K")))
        assertTrue(SuggestionFit.fits(SuggestionFit.profileOf(neutral, genres), n("Xq", "K")))
        // The stored knowledge reads the user's word.
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        val fit = File(root, "app/src/main/kotlin/com/music/echo/reco/SuggestionFit.kt").readText()
        assertTrue(fit.contains("userFaith = runCatching { UserFaith.snapshot(context) }.getOrDefault(emptyMap()),"))
    }

    /** Owner 2026-12-21: a song whose title says the list's style is still off in a known other language. */
    @Test
    fun `a song that says the list's style in its title is off in a known other language`() {
        val list = listOf(
            "Salsa eres todo para mí", "Salsa quiero estar contigo", "Salsa cuán grande es él", "Eres todo para mí en salsa", "Quiero estar contigo en salsa",
        ).mapIndexed { i, t -> e(t, "A$i") }
        val profile = SuggestionFit.profileOf(list, emptyMap())
        assertEquals(setOf("salsa"), profile.target.styles)
        assertEquals(TitleLanguage.ES, profile.target.language)
        assertFalse(SuggestionFit.fits(profile, e("I Will Always Love You salsa", "Z")))
        assertEquals(StyleContinuity.Verdict.MATCH, SuggestionFit.verdictOf(profile, e("Salsa quiero estar contigo", "Z")))
        assertEquals("unknown language says nothing", StyleContinuity.Verdict.MATCH, SuggestionFit.verdictOf(profile, e("Salsa", "Z")))
        assertEquals("one title word is not enough", StyleContinuity.Verdict.MATCH, SuggestionFit.verdictOf(profile, e("Salsa dos", "Z")))
    }

    /** Owner 2026-12-21 (chose «Solo las que encajan seguro»): what the backfills of «Mejorar lista» take. */
    @Test
    fun `a backfill song must be known to fit, and in a Christian list known to be Christian`() {
        val salsaList = SuggestionFit.profileOf(listOf("uno", "dos", "tres", "cuatro", "cinco").map { e("Salsa $it", it.uppercase()) }, emptyMap())
        assertTrue(SuggestionFit.surelyFits(salsaList, e("Otra salsa", "Y")))
        assertFalse("unknown style", SuggestionFit.surelyFits(salsaList, e("Xq", "Y")))
        assertTrue("one of the list's artists", SuggestionFit.surelyFits(salsaList, e("Xq", "UNO")))
        // A Spanish Christian list: Spanish words alone say nothing of the faith.
        val christian = SuggestionFit.profileOf(listOf("uno", "dos", "tres", "cuatro").map { e("Gloria a Dios $it", it) }, emptyMap())
        assertTrue(christian.target.christian)
        assertFalse(SuggestionFit.surelyFits(christian, e("Te quiero tanto mi amor", "Z")))
        assertTrue(SuggestionFit.surelyFits(christian, e("Gloria a Dios siempre", "Z")))
        assertTrue("the user said «Es cristiana»", SuggestionFit.surelyFits(
            SuggestionFit.profileOf(listOf("uno", "dos", "tres", "cuatro").map { e("Gloria a Dios $it", it) }, emptyMap(), knowledge = SuggestionFit.Knowledge(userFaith = mapOf("c" to true))),
            e("Xq", "C"),
        ))
    }

    @Test
    fun `the list's years only order, never keep a song out, and an unknown year is never judged`() {
        val list = listOf(
            n("Salsa uno", "A", "Al1", 1984), n("Salsa dos", "B", "Al2", 1986), n("Salsa tres", "C", "Al3", 1987),
            n("Salsa cuatro", "D", "Al4", 1990), n("Salsa cinco", "E", "Al4", 1990),
        )
        val profile = SuggestionFit.profileOf(list, emptyMap())
        assertTrue(profile.target.era != null)
        // Review 2026-12-16: the era only ORDERS (as in the smart queue): another era is never first, but never left out.
        assertTrue(SuggestionFit.fits(profile, n("Otra salsa", "Z", year = 2020)))
        assertEquals(StyleContinuity.Verdict.UNKNOWN, SuggestionFit.verdictOf(profile, n("Otra salsa", "Z", year = 2020)))
        assertEquals(StyleContinuity.Verdict.MATCH, SuggestionFit.verdictOf(profile, n("Otra salsa", "Z", year = 1988)))
        val byId = mapOf("new" to n("Tema", "Z1", year = 2020), "same" to n("Tema", "Z2", year = 1988), "none" to n("Tema", "Z3"))
        assertEquals(listOf("same", "none", "new"), SuggestionFit.order(profile, listOf("new", "same", "none")) { byId[it] })
        assertTrue(SuggestionFit.fits(profile, n("Otra salsa", "Z", year = 1988)))
        assertTrue(SuggestionFit.fits(profile, n("Otra salsa", "Z")))
        // Years alone do not make a list readable (nothing else would be judged).
        // (No album names here: «Al1» reads as the Spanish word «al», which would make the list Spanish-language.)
        assertFalse(SuggestionFit.profileOf(list.map { it.copy(title = "Xq", album = null) }, emptyMap()).judges)
        // A reissue's year is the reissue's.
        assertEquals(null, SuggestionFit.trustedYear("Thriller 25 Super Deluxe Edition", 2008))
        assertEquals(1982, SuggestionFit.trustedYear("Thriller", 1982))
    }

    @Test
    fun `songs that clearly fit go first, then unknown ones, misfits last, each in relatedness order`() {
        val profile = SuggestionFit.profileOf(salsa, emptyMap())
        val entries = mapOf(
            "1" to e("Tema uno", "Z1"), "2" to e("Reggaeton dos", "Z2"), "3" to e("Salsa tres", "Z3"), "4" to e("Tema cuatro", "Z4"),
        )
        assertEquals(listOf("3", "1", "4", "2"), SuggestionFit.order(profile, listOf("1", "2", "3", "4")) { entries[it] })
        // A refresh's never-shown songs stay ahead of the ones already shown.
        assertEquals(
            listOf("1", "4", "2", "3"),
            SuggestionFit.order(profile, listOf("1", "2", "3", "4"), group = { if (it == "3") 1 else 0 }) { entries[it] },
        )
        // A Christian list ranks a song first by its own words, never by an artist's name (row 41).
        val christian = SuggestionFit.profileOf(listOf("uno", "dos", "tres", "cuatro").map { e("Gloria a Dios $it", it) }, emptyMap())
        assertTrue(christian.target.christian)
        val nodal = e("Xq", "Christian Nodal")
        assertEquals(StyleContinuity.Verdict.UNKNOWN, SuggestionFit.verdictOf(christian, nodal))
        assertEquals(StyleContinuity.Verdict.MATCH, SuggestionFit.verdictOf(christian, e("Gloria a Dios cinco", "Z")))
        // Review 2026-12-16: nor is the LIST Christian by its artists' names.
        val names = listOf("Azul", "Adiós amor", "Por amarte así", "Esta noche").map { e(it, "Cristian Castro") }
        assertFalse(SuggestionFit.profileOf(names, emptyMap()).target.christian)
        assertFalse(SuggestionFit.profileOf(names.map { it.copy(artists = listOf("Christian Nodal")) }, emptyMap()).target.christian)
    }

    @Test
    fun `the list is read with what is learned of its artists, and no song already in it is offered again`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        val s = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/LocalPlaylistViewModel.kt").readText()
        // Both the footer/«Mejorar» path and the smart mix read the learned style, language and faith, and the years.
        assertEquals(2, Regex(Regex.escape("knowledge = fitKnowledge(),")).findAll(s).count())
        // Row 1410: the stored knowledge is read in one shared place (also by the queue's RELACIONADOS), sub-genre tags included.
        assertTrue(s.contains("iad1tya.echo.music.reco.SuggestionFit.storedKnowledge(context)"))
        val stored = File(root, "app/src/main/kotlin/com/music/echo/reco/SuggestionFit.kt").readText()
            .substringAfter("fun storedKnowledge(context: android.content.Context): Knowledge = Knowledge(").substringBefore("\n    )\n")
        assertTrue(stored.contains("ArtistStyleMemory.snapshot(context)"))
        assertTrue(stored.contains("ArtistLanguageMemory.snapshot(context)"))
        assertTrue(stored.contains("musicBrainzStyles = runCatching { ListenBrainzSimilar.styleSnapshot(context) }"))
        assertTrue(s.contains("year = iad1tya.echo.music.reco.SuggestionFit.trustedYear("))
        assertTrue(s.contains("group = { id -> if (freshGroup?.contains(id) == false) 1 else 0 },"))
        // A list only known to be secular is judged in the picks; its backfills keep the own-artists rule.
        assertTrue(s.contains("val profileActive = fitProfile != null && fitProfile.judges"))
        // Owner 2026-12-21 (chose «Solo las que encajan seguro»): with a readable list, a backfill song must clearly fit (MATCH).
        assertTrue(s.contains("fitProfile.active -> iad1tya.echo.music.reco.SuggestionFit.surelyFits(fitProfile, fitEntry(song))"))
        // Owner 2026-12-15/16: never a song already in the list (title + artist), in the picks, both backfills and the smart mix.
        assertTrue(s.contains("val seenSongKeys = HashSet(inListKeys)"))
        assertTrue(s.contains("if (keyOf(id)?.let(seenSongKeys::add) == false) continue"))
        assertTrue(s.contains("val chosenKeys = HashSet(inListKeys)"))
        assertEquals(2, Regex(Regex.escape("fitsPlaylist(it) && newSong(it)")).findAll(s).count())
        assertTrue(s.contains("val items = found.filter { itemKey(it) !in mixKeys }.distinctBy(::itemKey)"))
        // The smart queue and the suggestions share one secular rule.
        val gate = File(root, "app/src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText()
        assertTrue(gate.contains("faithKnownSecular(poolTexts.count { knownSecular(it) }, poolTexts.count { christianEvidence(it) })"))
        val fit = File(root, "app/src/main/kotlin/com/music/echo/reco/SuggestionFit.kt").readText()
        assertTrue(fit.contains("iad1tya.echo.music.playback.faithKnownSecular(knownSecular, christian)"))
        assertTrue(fit.contains("iad1tya.echo.music.playback.knownSecularFaith("))
    }

    @Test
    fun `the footer applies the fit before its artist-diversity pass and logs counts only`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        val s = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/LocalPlaylistViewModel.kt").readText()
        assertTrue(s.indexOf("SuggestionFit.order(") in 1 until s.indexOf("for (id in fittedForPicking)"))
        // Row 586 + owner 2026-12-10: with an active profile, misfits are left out entirely (no secular/misfit fallback).
        // Owner 2026-12-21: the picks are only the songs known to fit once there are enough of them for the footer.
        assertTrue(s.contains("val fittedForPicking = if (profileActive) sureOnly else fitted"))
        assertTrue(s.contains("}.takeIf { sure -> pickable(sure.filter { freshGroup?.contains(it) != false }) >= FOOTER_SUGGESTIONS } ?: fittingOnly"))
        assertTrue(s.contains("lastComputeRelatednessCount = minOf(limit, pickable(if (profileActive) fittingOnly else fitted))"))
        assertTrue(s.contains("?.let { iad1tya.echo.music.reco.SuggestionFit.surelyFits(fitProfile, it) } == true"))
        assertTrue(s.contains("fitsPlaylist(it)"))
        assertFalse(Regex("""SUGGEST_FIT[^\n]*(title|artist\b)""").containsMatchIn(s))
    }
}
