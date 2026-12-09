package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03: «la biografía del artista no siempre aparece; que la jale de la web cuando no la encuentre». The parsing and the
 * page choice of [ArtistBioFallback] (Wikipedia) — no network here.
 */
class ArtistBioFallbackTest {

    @Test
    fun `a disambiguation page is never the bio`() {
        // Real es.wikipedia `page/summary/Maná` answer (2026-12-03), trimmed to the fields read.
        val body = """{"type":"disambiguation","title":"Maná","description":"página de desambiguación de Wikimedia",""" +
            """"extract":"El término maná o mana puede referirse a:"}"""
        val summary = ArtistBioFallback.parseSummary(body)
        assertEquals("disambiguation", summary?.type)
        assertNull(ArtistBioFallback.acceptSummary(summary))
    }

    @Test
    fun `an article about a music act is taken, one about something else is not`() {
        val singer = ArtistBioFallback.parseSummary(
            """{"type":"standard","title":"Marcos Witt","description":"cantante y pastor estadounidense-mexicano",""" +
                """"extract":"Jonathan Marcos Witt Holder es un cantautor de música cristiana."}""",
        )
        assertEquals("Jonathan Marcos Witt Holder es un cantautor de música cristiana.", ArtistBioFallback.acceptSummary(singer))
        val city = ArtistBioFallback.parseSummary(
            """{"type":"standard","title":"Barak","description":"city in Israel","extract":"Barak is a moshav in northern Israel."}""",
        )
        assertNull(ArtistBioFallback.acceptSummary(city))
        assertNull(ArtistBioFallback.acceptSummary(ArtistBioFallback.parseSummary("""{"type":"standard","extract":""}""")))
        assertNull(ArtistBioFallback.parseSummary("<html>429</html>"))
    }

    @Test
    fun `the search hit is the same name with a music description, a qualifier in brackets allowed`() {
        val hits = ArtistBioFallback.parseSearch(
            """{"pages":[""" +
                """{"key":"Maná","title":"Maná","description":"página de desambiguación de Wikimedia"},""" +
                """{"key":"Maná_(alimento)","title":"Maná (alimento)","description":"alimento bíblico"},""" +
                """{"key":"Maná_(banda)","title":"Maná (banda)","description":"banda de rock mexicana"}]}""",
        )
        assertEquals(3, hits.size)
        assertEquals("Maná_(banda)", ArtistBioFallback.pickSearchHit(hits, "Maná"))
        assertEquals("Maná_(banda)", ArtistBioFallback.pickSearchHit(hits, "MANA"))
        assertNull("another name is never taken", ArtistBioFallback.pickSearchHit(hits, "Maná Rock"))
        assertTrue(ArtistBioFallback.parseSearch("not json").isEmpty())
    }

    @Test
    fun `a hit without a short description is judged by its excerpt without the search markup`() {
        val hits = ArtistBioFallback.parseSearch(
            """{"pages":[{"key":"Su_Presencia","title":"Su Presencia",""" +
                """"excerpt":"<span class=\"searchmatch\">Su</span> Presencia es un grupo de música cristiana"}]}""",
        )
        assertEquals("Su Presencia es un grupo de música cristiana", hits.single().description)
        assertEquals("Su_Presencia", ArtistBioFallback.pickSearchHit(hits, "Su Presencia"))
    }

    @Test
    fun `music words are recognised in several languages and without accents`() {
        assertTrue(ArtistBioFallback.isMusicText("Cantante colombiano"))
        assertTrue(ArtistBioFallback.isMusicText("British rock band"))
        assertTrue(ArtistBioFallback.isMusicText("chanteuse française"))
        assertTrue(ArtistBioFallback.isMusicText("deutscher Sänger"))
        assertTrue(ArtistBioFallback.isMusicText("músico y compositor"))
        assertFalse(ArtistBioFallback.isMusicText("bandera de México"))
        assertFalse(ArtistBioFallback.isMusicText("Israeli politician"))
        assertFalse(ArtistBioFallback.isMusicText(null))
    }

    @Test
    fun `the Wikipedia edition follows the app language`() {
        assertEquals("es", ArtistBioFallback.wikiLanguage("es-419"))
        assertEquals("pt", ArtistBioFallback.wikiLanguage("pt-BR"))
        assertEquals("he", ArtistBioFallback.wikiLanguage("iw"))
        assertEquals("en", ArtistBioFallback.wikiLanguage(""))
        assertEquals("en", ArtistBioFallback.wikiLanguage(null))
    }

    /** Owner 2026-12-09: «el Acerca de de algunos artistas sale vacío» — a list of pages is never the bio, whatever its type says. */
    @Test
    fun `a disambiguation page is rejected by its type, its intro or its description`() {
        // Real es.wikipedia «Barak» (2026-12-09): an action-API page, «disambiguation» only in its pageprops.
        val byText = ArtistBioFallback.WikiSummary("standard", "Barak", null, "Este término puede referirse a:\n\nBarac, personaje bíblico.")
        assertTrue(ArtistBioFallback.isDisambiguation(byText))
        assertNull(ArtistBioFallback.acceptSummary(byText, "Barak"))
        val byDescription = ArtistBioFallback.WikiSummary("standard", "Maná", "página de desambiguación de Wikimedia", "Maná, grupo.")
        assertNull(ArtistBioFallback.acceptSummary(byDescription, "Maná"))
        val english = ArtistBioFallback.WikiSummary("standard", "Living", null, "Living may refer to: a band, a film.")
        assertNull(ArtistBioFallback.acceptSummary(english, "Living"))
    }

    @Test
    fun `a genre page, a blank text or the bare name is never the bio`() {
        // Real en.wikipedia «Funky» (2026-12-09): it redirects to «Funk», «Music genre», whose intro speaks of musicians.
        val funk = ArtistBioFallback.WikiSummary("standard", "Funk", "Music genre", "Funk is a music genre played by a band of musicians.")
        assertNull(ArtistBioFallback.acceptSummary(funk, "Funky"))
        assertNull(ArtistBioFallback.acceptSummary(ArtistBioFallback.WikiSummary("standard", "X", "singer", "  \n "), "X"))
        assertFalse(ArtistBioFallback.isReadableBio(" … ", "Funky"))
        assertFalse(ArtistBioFallback.isReadableBio("FUNKY", "Funky"))
        assertTrue(ArtistBioFallback.isReadableBio("Funky es un rapero puertorriqueño.", "Funky"))
    }

    @Test
    fun `the music titles tried follow the edition and never double a qualifier`() {
        assertEquals(
            listOf("Funky (singer)", "Funky (rapper)", "Funky (musician)", "Funky (band)", "Funky (group)"),
            InfoSourceOrder.wikipediaArtistTitles("Funky", "en"),
        )
        assertEquals(
            listOf("Funky (cantante)", "Funky (rapero)", "Funky (músico)", "Funky (banda)", "Funky (grupo)", "Funky (grupo musical)"),
            InfoSourceOrder.wikipediaArtistTitles(" Funky ", "es"),
        )
        assertTrue(InfoSourceOrder.wikipediaArtistTitles("Funky", "de").isEmpty())
        assertTrue(InfoSourceOrder.wikipediaArtistTitles("Maná (banda)", "es").isEmpty())
        assertTrue(InfoSourceOrder.wikipediaArtistTitles(" ", "en").isEmpty())
    }

    @Test
    fun `the music titles' answer is read in the order asked, through redirects, without missing pages`() {
        // Real en.wikipedia action-API answer (2026-12-09), trimmed: «Funky (singer)» redirects to «Funky (rapper)».
        val body = """{"batchcomplete":true,"query":{"redirects":[{"from":"Funky (singer)","to":"Funky (rapper)"}],"pages":[""" +
            """{"ns":0,"title":"Funky (band)","missing":true},""" +
            """{"pageid":1,"ns":0,"title":"Funky (rapper)","description":"Puerto Rican rapper (born 1974)",""" +
            """"extract":"Luis Raúl Marrero, also known by his stage name Funky, is a Puerto Rican rapper. He has collaborated with """ +
            """Marcos Witt, Redimi2 and Alex Zurdo."}]}}"""
        val titles = listOf("Funky (singer)", "Funky (rapper)", "Funky (band)")
        val pages = ArtistBioFallback.parseQueryPages(body, titles)
        assertEquals(listOf("Funky (rapper)", "Funky (rapper)"), pages.map { it.title })
        assertTrue(ArtistBioFallback.acceptSummary(pages.first(), "Funky")!!.startsWith("Luis Raúl Marrero"))
        // Real es.wikipedia «Maná» (2026-12-09): the disambiguation is in its pageprops.
        val mana = ArtistBioFallback.parseQueryPages(
            """{"query":{"pages":[{"title":"Maná","description":"página de desambiguación de Wikimedia",""" +
                """"pageprops":{"disambiguation":""},"extract":"El término maná o mana puede referirse a:"}]}}""",
            listOf("Maná"),
        ).single()
        assertEquals("disambiguation", mana.type)
        assertNull(ArtistBioFallback.acceptSummary(mana, "Maná"))
        assertTrue(ArtistBioFallback.parseQueryPages("<html>429</html>", titles).isEmpty())
    }

    @Test
    fun `a page found under a music title must name something of the artist page`() {
        val page = com.music.innertube.pages.ArtistPage(
            artist = com.music.innertube.models.ArtistItem(
                id = "UC", title = "Lead", thumbnail = null, shuffleEndpoint = null, radioEndpoint = null,
            ),
            sections = listOf(
                com.music.innertube.pages.ArtistSection(
                    "Canciones",
                    listOf(
                        com.music.innertube.models.SongItem(
                            id = "s", title = "La cruz",
                            artists = listOf(com.music.innertube.models.Artist("Marcos Brunet", "m"), com.music.innertube.models.Artist("Lead", "UC")),
                            thumbnail = "t",
                        ),
                        com.music.innertube.models.SongItem(id = "t", title = "Yo", artists = emptyList(), thumbnail = "t"),
                    ),
                    null,
                ),
            ),
            description = null,
            subscriberCountText = null,
        )
        val evidence = ArtistBioFallback.evidenceOf(page)
        assertEquals(listOf("la cruz", "marcos brunet"), evidence)
        // Real es.wikipedia «Lead (banda)» (2026-12-09): another «Lead».
        assertFalse(ArtistBioFallback.corroborates("Lead es un grupo de hip-hop japonés de Pony Canyon.", evidence))
        assertTrue(ArtistBioFallback.corroborates("Lead, grupo de adoración, grabó con MARCOS BRUNET.", evidence))
        assertFalse("whole words only", ArtistBioFallback.corroborates("la cruzada", evidence))
    }

    /** Review fix (row 1043): the evidence is what tells this artist apart — never a common title, an edition or a similar artist. */
    @Test
    fun `the evidence leaves out common titles, editions and similar artists, and one plain title is not enough`() {
        val page = com.music.innertube.pages.ArtistPage(
            artist = com.music.innertube.models.ArtistItem(
                id = "UC", title = "Lead", thumbnail = null, shuffleEndpoint = null, radioEndpoint = null,
            ),
            sections = listOf(
                com.music.innertube.pages.ArtistSection(
                    "Canciones",
                    listOf(
                        com.music.innertube.models.SongItem(id = "a", title = "Gloria (En Vivo)", artists = emptyList(), thumbnail = "t"),
                        com.music.innertube.models.SongItem(id = "b", title = "Live", artists = emptyList(), thumbnail = "t"),
                        com.music.innertube.models.SongItem(id = "c", title = "Santo Espíritu", artists = emptyList(), thumbnail = "t"),
                        com.music.innertube.models.SongItem(id = "d", title = "Fuego", artists = emptyList(), thumbnail = "t"),
                    ),
                    null,
                ),
                com.music.innertube.pages.ArtistSection(
                    "Fans también escuchan",
                    listOf(
                        com.music.innertube.models.ArtistItem(
                            id = "UCx", title = "Miel San Marcos", thumbnail = null, shuffleEndpoint = null, radioEndpoint = null,
                        ),
                    ),
                    null,
                ),
            ),
            description = null,
            subscriberCountText = null,
        )
        val evidence = ArtistBioFallback.evidenceOf(page)
        assertEquals(listOf("santo espiritu", "fuego"), evidence)
        assertFalse("one short title alone", ArtistBioFallback.corroborates("Lead canta Fuego en Japón.", evidence))
        assertTrue("two of them", ArtistBioFallback.corroborates("Lead grabó «Fuego» y «Santo Espíritu».", evidence))
        assertTrue("one distinctive title", ArtistBioFallback.corroborates("Su canción Santo Espíritu.", evidence))
        assertFalse(ArtistBioFallback.corroborates(null, evidence))
    }

    /** Review fix (row 1043): a page Wikipedia redirects to is another artist's; a «(rapper)» qualifier is still the same name. */
    @Test
    fun `the page answered must carry the artist's own name, a qualifier aside`() {
        // Real es.wikipedia «Josh Morales» (2026-12-09): it redirects to his band.
        val band = ArtistBioFallback.WikiSummary("standard", "Miel San Marcos", "banda guatemalteca", "Miel San Marcos es una banda.")
        assertFalse(ArtistBioFallback.isTitleOf(band, "Josh Morales"))
        assertTrue(ArtistBioFallback.isTitleOf(ArtistBioFallback.WikiSummary("standard", "Funky (rapper)", null, null), "Funky"))
        assertTrue(ArtistBioFallback.isTitleOf(ArtistBioFallback.WikiSummary("standard", "Funky_(rapero)", null, null), "FUNKY"))
        assertTrue(ArtistBioFallback.isTitleOf(ArtistBioFallback.WikiSummary("standard", null, null, null), "Funky"))
    }

    /**
     * Review fix (row 1043, rounds 2-3): a stage name that redirects to the artist's own page is kept; a band is never its member's
     * bio, whatever it names — only a page that gives the artist's name as its subject's other name, right after the alias phrase.
     */
    @Test
    fun `a redirect is kept only when the page gives the artist as its subject's other name`() {
        // Real en.wikipedia «2Pac» → «Tupac Shakur» (2026-12-09), trimmed.
        val tupac = ArtistBioFallback.WikiSummary(
            "standard", "Tupac Shakur", "American rapper and actor (1971–1996)",
            "Tupac Amaru Shakur, also known by his stage names 2Pac and Makaveli, was an American rapper and actor.",
        )
        assertTrue(ArtistBioFallback.isAbout(tupac, "2Pac"))
        assertTrue("a short list of other names", ArtistBioFallback.isAbout(tupac, "Makaveli"))
        // Real es.wikipedia «Josh Morales» → «Miel San Marcos» (2026-12-09), trimmed: the band he is in, not him.
        val band = ArtistBioFallback.WikiSummary(
            "standard", "Miel San Marcos", "banda de música cristiana",
            "Miel San Marcos es un grupo guatemalteco de música cristiana integrado por los tres hermanos Josh, Luis y Sammy Morales. " +
                "El nombre Miel se deriva de las siglas de Ministerios Elim, nombre inicial de la iglesia Tabernáculo de Avivamiento.",
        )
        assertFalse(ArtistBioFallback.isAbout(band, "Josh Morales"))
        // Round 3: naming the page's evidence no longer makes another name's page the artist's.
        assertNull(ArtistBioFallback.qualifiedBio(band, "Josh Morales", listOf("tabernaculo de avivamiento", "ministerios elim")))
        assertNull(ArtistBioFallback.heldBio(band, "Josh Morales"))
        // An alias phrase followed by another clause does not give the name that comes later.
        val msm = band.copy(
            extract = "Miel San Marcos, también conocido como MSM, es un grupo de los hermanos Josh Morales, Luis Morales y Sammy Morales.",
        )
        assertFalse(ArtistBioFallback.namesAsAlias(msm.extract, "Josh Morales"))
        assertFalse(ArtistBioFallback.isAbout(msm, "Josh Morales"))
        assertTrue("the group's own other name", ArtistBioFallback.isAbout(msm, "MSM"))
        // A group's intro is never a person's page, even when it gives the name as an alias.
        val group = band.copy(extract = "Miel San Marcos, conocidos como «Josh Morales y hermanos», es un grupo guatemalteco de música cristiana.")
        assertTrue(ArtistBioFallback.namesAsAlias(group.extract, "Josh Morales"))
        assertFalse(ArtistBioFallback.isAbout(group, "Josh Morales"))
        assertTrue(ArtistBioFallback.looksLikePerson("Josh Morales"))
        assertFalse(ArtistBioFallback.looksLikePerson("Los Vencedores"))
        assertFalse(ArtistBioFallback.looksLikePerson("MSM"))
        assertFalse("whole words only", ArtistBioFallback.namesAsAlias("also known as 2Packs", "2Pac"))
    }

    /**
     * Row 1043, round 2 — the owner's own case: Funky, the Puerto Rican Christian rapper. His page's credits (Redimi2, Marcos Witt,
     * Alex Zurdo: his own songs' artists, not similar artists) are the evidence; the real en «Funky (rapper)» intro names them, the
     * real es «Funky (rapero)» one does not (it is held, by its Wikidata item, for the English page that does).
     */
    @Test
    fun `Funky's page credits find his Wikipedia page`() {
        fun song(id: String, title: String, vararg artists: String) = com.music.innertube.models.SongItem(
            id = id, title = title, artists = artists.map { com.music.innertube.models.Artist(it, null) }, thumbnail = "t",
        )
        val page = com.music.innertube.pages.ArtistPage(
            artist = com.music.innertube.models.ArtistItem(
                id = "UCf", title = "Funky", thumbnail = null, shuffleEndpoint = null, radioEndpoint = null,
            ),
            sections = listOf(
                com.music.innertube.pages.ArtistSection(
                    "Canciones",
                    listOf(
                        song("a", "Paso a Paso", "Funky", "Redimi2"),
                        song("b", "Al Que Está Sentado", "Funky", "Marcos Witt"),
                        song("c", "Corre (En Vivo)", "Funky", "Alex Zurdo"),
                    ),
                    null,
                ),
                com.music.innertube.pages.ArtistSection(
                    "Álbumes",
                    listOf(
                        com.music.innertube.models.AlbumItem(
                            browseId = "MPREb_f", playlistId = "OLAK5uy_f", title = "Indestructible",
                            artists = listOf(com.music.innertube.models.Artist("Funky", "UCf")), year = 2009, thumbnail = "t",
                        ),
                    ),
                    null,
                ),
            ),
            description = null,
            subscriberCountText = null,
        )
        val evidence = ArtistBioFallback.evidenceOf(page)
        for (credit in listOf("redimi2", "marcos witt", "alex zurdo", "indestructible", "paso a paso")) {
            assertTrue(credit, credit in evidence)
        }
        assertFalse("his own name is no evidence", "funky" in evidence)
        // Real en.wikipedia «Funky (rapper)» (2026-12-09), trimmed.
        val english = ArtistBioFallback.parseSummary(
            """{"type":"standard","title":"Funky (rapper)","description":"Puerto Rican rapper (born 1974)","wikibase_item":"Q506405",""" +
                """"extract":"Luis Raúl Marrero, also known by his stage name Funky, is a Puerto Rican rapper. Funky has collaborated and """ +
                """produced for singers Vico C, Manny Montes, KJ-52, Marcos Witt, Redimi2, Musiko, Alex Zurdo, and others."}""",
        )!!
        assertEquals("Q506405", english.wikidata)
        assertTrue(ArtistBioFallback.qualifiedBio(english, "Funky", evidence)!!.startsWith("Luis Raúl Marrero"))
        // Real es.wikipedia «Funky (rapero)» (2026-12-09), trimmed: his stage name, none of his credits.
        val spanish = ArtistBioFallback.parseSummary(
            """{"type":"standard","title":"Funky (rapero)","description":"cantante y compositor puertorriqueño","wikibase_item":"Q506405",""" +
                """"extract":"Luis Raúl Marrero Cosmey, más conocido por su nombre artístico Funky es un rapero y compositor """ +
                """puertorriqueño de hip hop y reguetón cristiano."}""",
        )!!
        assertNull(ArtistBioFallback.qualifiedBio(spanish, "Funky", evidence))
        assertTrue(ArtistBioFallback.heldBio(spanish, "Funky")!!.startsWith("Luis Raúl Marrero Cosmey"))
        assertTrue(ArtistBioFallback.namesAsAlias(spanish.extract, "Funky"))
        // The action API answer carries the item too.
        val queried = ArtistBioFallback.parseQueryPages(
            """{"query":{"pages":[{"title":"Funky (rapero)","pageprops":{"wikibase_item":"Q506405"},"extract":"Funky es un rapero."}]}}""",
            listOf("Funky (rapero)"),
        ).single()
        assertEquals("Q506405", queried.wikidata)
        assertEquals("standard", queried.type)
    }

    /** Review fix (row 1043): the search's page is judged as the music titles' are — the old search took this one. */
    @Test
    fun `a qualified page from the search needs the artist page's evidence`() {
        // Real en.wikipedia «Kenny Smith (bluegrass)» (2026-12-09), trimmed.
        val bluegrass = ArtistBioFallback.WikiSummary(
            "standard", "Kenny Smith (bluegrass)", "American bluegrass guitarist",
            "Kenny Smith is an American bluegrass guitarist who has played with Claire Lynch.",
        )
        assertNull(ArtistBioFallback.qualifiedBio(bluegrass, "Kenny Smith", listOf("tu presencia", "dios de pactos")))
        assertTrue(ArtistBioFallback.qualifiedBio(bluegrass, "Kenny Smith", listOf("claire lynch"))!!.startsWith("Kenny Smith"))
        assertNull("another name", ArtistBioFallback.qualifiedBio(bluegrass, "Kenny", listOf("claire lynch")))
    }

    @Test
    fun `a blank bio of YouTube Music is none`() {
        fun page(description: String?, runs: List<String>?) = com.music.innertube.pages.ArtistPage(
            artist = com.music.innertube.models.ArtistItem(id = "UC", title = "A", thumbnail = null, shuffleEndpoint = null, radioEndpoint = null),
            sections = emptyList(),
            description = description,
            subscriberCountText = null,
            descriptionRuns = runs?.map { com.music.innertube.models.Run(it, null) },
        )
        assertFalse(ArtistBioFallback.hasOwnBio(page(" ", listOf(" "))))
        assertFalse(ArtistBioFallback.hasOwnBio(page(null, emptyList())))
        assertTrue(ArtistBioFallback.hasOwnBio(page("Bio", listOf("Bio"))))
        assertTrue(ArtistBioFallback.hasOwnBio(page("Bio", null)))
    }

    /** Owner 2026-12-03, round 2: the Spotify biography when nothing else has one. A real fragment of Juanes' (2026-12-03). */
    @Test
    fun `Spotify's biography keeps the text of its links and its paragraphs, without HTML`() {
        val raw = " his father to cancer.\r\n\nAs a teenager, Juanes and his guitar playing drifted toward heavy metal, influenced greatly by " +
            "<a href=\"spotify:artist:2ye2Wgw4gimLv2eAKyk1NB\">Metallica</a> and other bands of that ilk &amp; more."
        assertEquals(
            "his father to cancer.\n\nAs a teenager, Juanes and his guitar playing drifted toward heavy metal, influenced greatly by " +
                "Metallica and other bands of that ilk & more.",
            ArtistBioFallback.cleanSpotifyBio(raw),
        )
        assertNull(ArtistBioFallback.cleanSpotifyBio(" <a href=\"spotify:artist:x\"></a> "))
        assertNull(ArtistBioFallback.cleanSpotifyBio(null))
    }
}
