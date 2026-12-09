package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1040 (owner 2026-12-09): «Lo que dijo la crítica». The fixtures are the real critical-reception sections of en.wikipedia
 * «Lauren Daigle (album)» and «1989 (Taylor's Version)» and es.wikipedia «El mal querer», fetched on 2026-12-09 (the last two cut
 * after the sentences the test needs). Wikipedia text, CC BY-SA 4.0.
 */
class WikipediaCriticReceptionTest {
    @Test
    fun `Lauren Daigle - the best-rated review and Alex Caldwell's quote`() {
        assertEquals(
            WikipediaCriticReception.Parsed(
                scoreSource = "JubileeCast",
                score = "4.25/5",
                quote = "Daigle's return after a few years away is a welcome, refreshing moment and this is a great album to turn up",
                critic = "Alex Caldwell",
                publication = "Jesus Freak Hideout",
            ),
            WikipediaCriticReception.parse(LAUREN_DAIGLE),
        )
    }

    @Test
    fun `1989 Taylor's Version - Metacritic first, and only a quote whose reference names its critic`() {
        val parsed = WikipediaCriticReception.parse(NINETEEN_EIGHTY_NINE)!!
        assertEquals("Metacritic", parsed.scoreSource)
        assertEquals("90/100", parsed.score)
        // «universal acclaim» is Metacritic's (no author); «the highly engineered setting…» is said by «the lattermost» (no name
        // before it); «pop masterclass» is too short: the first quote a critic is named for is Ed Power's.
        assertEquals("bright, brash, smart and catchy", parsed.quote)
        assertEquals("Ed Power", parsed.critic)
        assertEquals("i", parsed.publication)
    }

    @Test
    fun `El mal querer - Spanish box and Spanish citation parameters`() {
        assertEquals(
            WikipediaCriticReception.Parsed(
                scoreSource = "Metacritic",
                score = "89/100",
                quote = "la tarjeta de presentación de un talento nuevo y único",
                critic = "Alexis Petridis",
                publication = "The Guardian",
            ),
            WikipediaCriticReception.parse(EL_MAL_QUERER),
        )
    }

    @Test
    fun `without an aggregate the best number wins, the first on a tie, a letter grade never`() {
        val box = "==Critical reception==\n{{Album ratings|rev1=[[Robert Christgau]]|rev1score=A+|rev2=''[[Pitchfork (website)|Pitchfork]]''" +
            "|rev2score=8.0/10<ref>{{cite web|title=x}}</ref>|rev3=NME|rev3Score={{rating|4|5}}}}\nThe album was well received."
        val parsed = WikipediaCriticReception.parse(box)!!
        assertEquals("Pitchfork", parsed.scoreSource)
        assertEquals("8.0/10", parsed.score)
        assertNull(parsed.quote)
    }

    @Test
    fun `nothing it can read means no card`() {
        assertNull(WikipediaCriticReception.parse("==Reception==\nThe album was well received by critics."))
        // A quote whose reference is someone else's is never attributed.
        assertNull(
            WikipediaCriticReception.parse(
                "==Reception==\nJane Roe of ''Mag'' said it was \"a bold and confident record from start to end\"." +
                    "<ref>{{cite web|last=Doe|first=John|work=Other Mag}}</ref>",
            ),
        )
        // A quote without a publication in its reference is not shown either.
        assertNull(
            WikipediaCriticReception.parse(
                "==Reception==\nJohn Doe said it was \"a bold and confident record from start to end\".<ref>{{cite web|last=Doe|first=John}}</ref>",
            ),
        )
    }

    @Test
    fun `a long quote is cut at a word`() {
        val long = (1..80).joinToString(" ") { "word$it" }
        val parsed = WikipediaCriticReception.parse(
            "==Reception==\nJohn Doe of ''Mag'' wrote \"$long\".<ref>{{cite web|last=Doe|first=John|work=''Mag''}}</ref>",
        )!!
        val quote = parsed.quote!!
        assertTrue(quote.length <= WikipediaCriticReception.MAX_QUOTE_CHARS)
        assertTrue(quote.endsWith("…"))
        assertTrue(long.startsWith(quote.removeSuffix("…")))
        assertEquals("John Doe", parsed.critic)
        assertEquals("Mag", parsed.publication)
    }

    @Test
    fun `the reception section is found in English and Spanish, the parent heading first`() {
        fun s(index: String, level: Int, line: String) = WikipediaCriticReception.Section(index, level, line)
        // en.wikipedia «Lauren Daigle (album)», as listed on 2026-12-09.
        val daigle = listOf(
            s("1", 2, "Background"), s("2", 2, "Title and artwork"), s("3", 2, "Release and promotion"), s("4", 3, "Singles"),
            s("5", 2, "Critical reception"), s("6", 2, "Commercial performance"), s("7", 2, "Accolades"),
        )
        assertEquals("5", WikipediaCriticReception.receptionSection(daigle))
        assertEquals(
            "4",
            WikipediaCriticReception.receptionSection(
                listOf(s("3", 2, "Release"), s("4", 2, "Reception"), s("5", 3, "Critical reception"), s("6", 3, "Commercial performance")),
            ),
        )
        assertEquals(
            "2",
            WikipediaCriticReception.receptionSection(listOf(s("1", 2, "Información del álbum"), s("2", 2, "Recepción crítica"))),
        )
        assertEquals("3", WikipediaCriticReception.receptionSection(listOf(s("T-1", 2, "Reception"), s("3", 2, "<i>Critical</i> response"))))
        assertNull(WikipediaCriticReception.receptionSection(listOf(s("1", 2, "Background"), s("2", 2, "Track listing"))))
    }

    @Test
    fun `the critics record keeps what it found, and nothing is asked again only after a month`() {
        val review = AlbumCriticReview("en", "Lauren Daigle (album)", "JubileeCast", "4.25/5", "Tab\tand\nline \\ end", "Alex Caldwell", "Jesus Freak Hideout")
        val found = AlbumCriticMemo("es", 20_600L, review)
        assertEquals(found, AlbumCriticMemo.decode(found.encode()))
        val nothing = AlbumCriticMemo("es", 20_600L, null)
        assertEquals(nothing, AlbumCriticMemo.decode(nothing.encode()))
        assertNull(AlbumCriticMemo.decode("garbage"))
        assertNull(AlbumCriticMemo.decode(null))
        assertTrue(AlbumCriticMemo.needsLookup(null, "es", 20_600L))
        assertFalse("found is kept", AlbumCriticMemo.needsLookup(found, "es", 30_000L))
        assertTrue("another app language", AlbumCriticMemo.needsLookup(found, "en", 20_600L))
        assertFalse(AlbumCriticMemo.needsLookup(nothing, "es", 20_629L))
        assertTrue(AlbumCriticMemo.needsLookup(nothing, "es", 20_630L))
    }

    @Test
    fun `the article link and the description record keep the article`() {
        assertEquals("https://en.wikipedia.org/wiki/Lauren_Daigle_%28album%29", wikipediaArticleUrl("en", "Lauren Daigle (album)"))
        assertEquals("https://es.wikipedia.org/wiki/El_mal_querer", AlbumCriticReview("es", "El mal querer").url)
        val wiki = AlbumDescriptionMemo("en", "es", fromApple = false, checkedDay = 20_600L, wikiArticle = "Lauren Daigle (album)")
        assertEquals(wiki, AlbumDescriptionMemo.decode(wiki.encode()))
        val none = AlbumDescriptionMemo(null, "es", fromApple = false, checkedDay = 20_600L, wikiArticle = "")
        assertEquals(none, AlbumDescriptionMemo.decode(none.encode()))
        assertFalse(wiki.wikiArticleUnknown)
        assertTrue("a Wikipedia text saved before the article was kept", AlbumDescriptionMemo.decode("en|es||20600")!!.wikiArticleUnknown)
        assertFalse("Apple's", AlbumDescriptionMemo.decode("es|es|a|20600")!!.wikiArticleUnknown)
    }

    private companion object {
        val LAUREN_DAIGLE = """==Critical reception==
{{Music ratings
| rev1 = [[AllMusic]]
| rev1Score = {{rating|3.5|5}}<ref>{{cite web|last=Staff| first=TiVo |url=https://www.allmusic.com/album/lauren-daigle-mw0003947016|title=Lauren Daigle - Lauren Daigle &#124; Songs, Reviews, Credits, Awards |website=[[AllMusic]] |access-date= June 4, 2023}}</ref>
| rev2 = Jesus Freak Hideout
| rev2score = {{rating|4|5|size=11px|full=Red_star_b.svg|empty=Grey star unboxed.svg|rating=star}}<ref name="JFH Review">{{cite web |url=https://www.jesusfreakhideout.com/cdreviews/LaurenDaigleVolume1.asp|title= Lauren Daigle – Lauren Daigle {{!}} Jesus Freak Hideout |last= Caldwell |first= Alex |date= 11 May 2023 |website= Jesus Freak Hideout |access-date= 20 May 2023}}</ref>
| rev3 = JubileeCast
| rev3score = 4.25/5<ref name="JubileeCast Review">{{cite web |url= https://jubileecast.com/articles/29359/20230512/lauren-daigle-lauren-daigle-album-review.htm |title= Lauren Daigle ''Lauren Daigle'' Album Review : Exclusives : JubileeCast |last= Yap |first= Timothy |date= 12 May 2023 |website= JubileeCast |access-date= 20 May 2023}}</ref>
}}
Jesus Freak Hideout's Alex Caldwell gave a favorable review of the album, saying: "Daigle's return after a few years away is a welcome, refreshing moment and this is a great album to turn up". While calling it "musically as interesting and wild as the spectrum of colors on the album cover."<ref name="JFH Review" /> Timothy Yap of JubileeCast said, "'In sum, Daigle's eponymous album does show growth but more importantly she doesn't let her label dictate what she should sing. She still sings about Jesus loud and proud and more." He highlighted the songs, Kaleidoscope Jesus, To Know Me, and Thank God I Do.<ref name="JubileeCast Review" />
"""

        val NINETEEN_EIGHTY_NINE = """== Critical reception ==
{{Music ratings
| title = Professional ratings
| ADM = 8.1/10<ref name="ADM">{{cite web|url=http://www.anydecentmusic.com/review/13806/Taylor-Swift-1989-Taylors-Version-.aspx|title=''1989 (Taylor's Version)'' by Taylor Swift Reviews|publisher=AnyDecentMusic?|access-date=October 20, 2023|archive-date=October 29, 2023|archive-url=https://web.archive.org/web/20231029143947/http://www.anydecentmusic.com/review/13806/Taylor-Swift-1989-Taylors-Version-.aspx|url-status=live}}</ref>
| MC = 90/100<ref name="MC">{{cite web|url=https://www.metacritic.com/music/1989-taylors-version/taylor-swift|title=''1989 (Taylor's Version)'' by Taylor Swift Reviews and Tracks|publisher=[[Metacritic]]|access-date=October 30, 2023|archive-date=October 27, 2023|archive-url=https://web.archive.org/web/20231027055401/https://www.metacritic.com/music/1989-taylors-version/taylor-swift|url-status=live}}</ref>
| rev1 = [[AllMusic]]
| rev1score = {{Rating|5|5}}<ref name="allmusicreview"/>
| rev2 = ''[[Clash (magazine)|Clash]]''
| rev2score = 9/10<ref name="Clash review"/>
| rev3 = ''[[The Daily Telegraph]]''
| rev3score = {{Rating|5|5}}<ref name="Telegraph"/>
| rev4 = ''[[The Guardian]]''
| rev4score = {{Rating|5|5}}<ref name="Guardian review"/>
| rev5 = ''[[The Independent]]''
| rev5score = {{Rating|3|5}}<ref name="Independent review"/>
| rev6 = ''[[NME]]''
| rev6score = {{rating|5|5}}<ref name="NME review"/>
| rev7 = ''[[Paste (magazine)|Paste]]''
| rev7score = 9/10<ref name="Paste review"/>
| rev8 = ''[[Pitchfork (website)|Pitchfork]]''
| rev8score = 7.7/10<ref name="Pitchfork"/>
| rev9 = ''[[Rolling Stone]]''
| rev9score = {{Rating|5|5}}<ref name="RS review"/>
| rev10 = ''[[The Times]]''
| rev10score = {{Rating|5|5}}<ref name="Times review"/>
}}
''1989 (Taylor's Version)'' was met with widespread acclaim from critics. On the review aggregator [[Metacritic]], it received a [[weighted mean]] score of 90 out of 100 based on 15 reviews, indicating "universal acclaim".<ref name="MC"/> The review aggregator site AnyDecentMusic? compiled 14 reviews and gave the album an 8.1 out of 10.<ref name="ADM"/>

Most critics appreciated the production for remaining faithful to the original.<ref name="RS review" /> ''NME''{{'s}} Hollie Geraghty, ''[[The Daily Telegraph]]''{{'s}} [[Neil McCormick]], and Ludovic Hunter-Tilney of ''[[Financial Times]]'' regarded ''1989 (Taylor's Version)'' as Swift's best record;<ref name="NME review">{{Cite magazine |last=Geraghty |first=Hollie |date=October 27, 2023 |title=Taylor Swift – ''1989 (Taylor's Version)'' Review: Her Best Album Will Never Go Out of Style |url=https://www.nme.com/reviews/album/taylor-swift-1989-taylors-version-review-lyrics-tracklist-3522001 |url-status=live |magazine=[[NME]] |archive-url=https://web.archive.org/web/20231027055855/https://www.nme.com/reviews/album/taylor-swift-1989-taylors-version-review-lyrics-tracklist-3522001 |archive-date=October 27, 2023 |access-date=October 27, 2023}}</ref><ref name="Telegraph">{{cite news |last=McCormick |first=Neil |author-link=Neil McCormick |date=October 27, 2023 |title=Taylor Swift's ''1989'': An Impeccable Remake of Her Best Album – With Five Clever New Songs |newspaper=[[The Daily Telegraph]] |url=https://www.telegraph.co.uk/music/what-to-listen-to/taylor-swift-1989-taylors-version-review/ |access-date=October 27, 2023 |archive-date=October 27, 2023 |archive-url=https://web.archive.org/web/20231027055853/https://www.telegraph.co.uk/music/what-to-listen-to/taylor-swift-1989-taylors-version-review/ |url-status=live }}</ref> the lattermost said that the album showcased "the highly engineered setting of the perfect pop song".<ref>{{Cite news |last=Hunter-Tilney |first=Ludovic |date=October 27, 2023 |title=Taylor Swift: ''1989 (Taylor's Version)''—Our Critic Changes His Mind on the Pop Star's Magnum Opus |newspaper=[[Financial Times]] |url=https://www.ft.com/content/44c4ae65-9de9-4f5d-a56e-6bb4facd3ff2 |url-status=live |url-access=subscription |access-date=October 27, 2023 |archive-url=https://web.archive.org/web/20231027052744/http://www.ft.com/content/44c4ae65-9de9-4f5d-a56e-6bb4facd3ff2 |archive-date=October 27, 2023}}</ref> [[Will Hodgkinson]] of ''[[The Times]]'' dubbed the album a "pop masterclass",<ref name="Times review">{{Cite news |last=Hodgkinson |first=Will |author-link=Will Hodgkinson |date=October 27, 2023 |title=Taylor Swift: ''1989 (Taylor's Version)'' Review – A Pop Masterclass |newspaper=[[The Times]] |url=https://www.thetimes.com/culture/music/article/taylor-swift-1989-taylors-version-review-0hrz0nxf8 |url-status=live |url-access=subscription |access-date=October 27, 2023 |archive-url=https://web.archive.org/web/20231027124936/https://www.thetimes.co.uk/article/taylor-swift-1989-taylors-version-review-0hrz0nxf8 |archive-date=October 27, 2023}}</ref> and Ed Power of the ''[[I (newspaper)|i]]'' described it as "bright, brash, smart and catchy".<ref name="Power">{{Cite news |last=Power |first=Ed |date=October 27, 2023 |title=Taylor Swift's ''1989 (Taylor's Version)'' Is Still Thrilling – No Wonder It Went Supernova |newspaper=[[i (newspaper)|i]] |url=https://inews.co.uk/culture/music/taylor-swift-1989-taylors-version-review-2713958 |access-date=October 27, 2023 |archive-date=October 27, 2023 |archive-url=https://web.archive.org/web/20231027122214/https://inews.co.uk/culture/music/taylor-swift-1989-taylors-version-review-2713958 |url-status=live }}</ref>
"""

        val EL_MAL_QUERER = """== Recepción crítica ==
{{Calificaciones profesionales 
| título = 
| subtitulo = <!-- Calificaciones agregadas --> 
| MC = 89/100<ref>{{cita web|url=https://www.metacritic.com/music/el-mal-querer/rosalia|título=El Mal Querer by Rosalía|obra=[[Metacritic]]|fechaacceso=14 de mayo de 2019}}</ref>
| rev1 = [[Album of the Year (sitio web)|AOTY]]
| rev1Score = 84/100<ref name="aoty">{{cita web|url=https://www.albumoftheyear.org/album/121472-rosalia-el-mal-querer.php|título=Rosalía - El Mal Querer - Reviews|obra=[[Album of the Year (sitio web)|AOTY]]|fechaacceso=14 de mayo de 2019}}</ref>
| rev2 = [[AllMusic]]
| rev2Score = {{Rating|4|5}}<ref name="allmusic">{{cita web|url=https://www.allmusic.com/album/el-mal-querer-mw0003212018|title=El Mal Querer - Rosalía|autor=Jurek, Thom|obra=[[AllMusic]]|fechaacceso=14 de mayo de 2019}}</ref>
| rev3 = ''[[The Guardian]]''
| rev3Score = {{Rating|5|5}}<ref name="theguardian">{{cita web|url=https://www.theguardian.com/music/2018/nov/01/rosalia-el-mal-querer-review-flamenco-pop-star-is-a-formidable-new-talent|título=Rosalía: El Mal Querer review – flamenco-pop star is a formidable new talent|idioma=en|autor=Petridis, Alexis|fecha=1 de noviembre de 2018|fechaacceso=14 de mayo de 2019|sitio web=[[The Guardian]]}}</ref>
| rev4 = ''MondoSonoro''
| rev4Score = 9/10<ref name="mondosonorocritica">{{cita web|url=https://www.mondosonoro.com/criticas/discos-musica/rosalia-el-mal-querer/|título=Rosalía, crítica del disco El Mal Querer|fecha=31 de octubre de 2018|fechaacceso=14 de mayo de 2019|obra=MondoSonoro|lugar=España|autor=Iborra, Yeray S.}}</ref>
| rev5 = ''[[Pitchfork]]''
| rev5Score = 8.8/10<ref name="pitchfork">{{cita web|url=https://pitchfork.com/reviews/albums/rosalia-el-mal-querer/|fechaacceso=14 de mayo de 2019|autor=Escobedo Shepherd, Julianne|fecha=8 de noviembre de 2018|título=Rosalía: El Mal Querer|obra=[[Pitchfork]]}}</ref>
| rev6 = ''[[Q (revista)|Q]]''
| rev6Score = {{Rating|4|5}}<ref name="q">{{cita publicación|título=Rosalía: El Mal Querer|autor=Snapes, Laura|obra=[[Q (revista)|Q]]|issue=393|fecha=enero de 2019|page=113}}</ref>
| rev7 = ''[[Rolling Stone]]''
| rev7Score = {{Rating|4|5}}<ref name="rollingstone">{{cita web|url=https://www.rollingstone.com/music/music-album-reviews/rosalia-el-mal-querer-album-review-750981/|fechaacceso=14 de mayo de 2019|fecha=2 de noviembre de 2018|obra=[[Rolling Stone]]|autor=Leigh, Elias|título=Review: Rosalía Stuns With ‘El Mal Querer’}}</ref>
}}

El álbum fue generalmente aclamado por los críticos de música. Alexis Petridis de ''[[The Guardian]]'', elogió el álbum, le otorgó la calificación más alta y lo describió como "la tarjeta de presentación de un talento nuevo y único". Elogió las voces de Rosalía por darle al álbum "una gran frescura", señalando que su estilo de canto "está audiblemente arraigado en una tradición musical diferente a los estilos habituales en que actúan los vocalistas pop".<ref name="theguardian"/>
"""
    }
}
