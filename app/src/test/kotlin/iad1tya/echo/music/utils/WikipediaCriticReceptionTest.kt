package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1040 (owner 2026-12-09): «Lo que dijo la crítica». The fixtures are the real critical-reception sections of en.wikipedia
 * «Lauren Daigle (album)» and «1989 (Taylor's Version)» and es.wikipedia «El mal querer», fetched on 2026-12-09 (the last two cut
 * after the sentences the test needs). Wikipedia text, CC BY-SA 4.0. The review's cases (titles, interviews, templates, sections,
 * scores, the record's parser version) are short made-up wikitext shaped like the real thing.
 */
class WikipediaCriticReceptionTest {
    @Test
    fun `Lauren Daigle - Alex Caldwell's quote with his own outlet's score`() {
        assertEquals(
            WikipediaCriticReception.Parsed(
                scoreSource = "Jesus Freak Hideout",
                score = "4/5",
                quote = "Daigle's return after a few years away is a welcome, refreshing moment and this is a great album to turn up",
                critic = "Alex Caldwell",
                publication = "Jesus Freak Hideout",
            ),
            WikipediaCriticReception.parse(LAUREN_DAIGLE, WikipediaCriticReception.Context("Lauren Daigle", listOf("Lauren Daigle"))),
        )
    }

    @Test
    fun `1989 Taylor's Version - the quoted outlet is not in the box, so Metacritic`() {
        val parsed = WikipediaCriticReception.parse(NINETEEN_EIGHTY_NINE, WikipediaCriticReception.Context("Taylor Swift"))!!
        assertEquals("Metacritic", parsed.scoreSource)
        assertEquals("90/100", parsed.score)
        // «universal acclaim» is Metacritic's (no author); «the highly engineered setting…» is said by «the lattermost» (no name
        // before it); «pop masterclass» is too short: the first quote a critic is named for is Ed Power's.
        assertEquals("bright, brash, smart and catchy", parsed.quote)
        assertEquals("Ed Power", parsed.critic)
        assertEquals("i", parsed.publication)
    }

    @Test
    fun `El mal querer - Spanish box and Spanish citation parameters, The Guardian's own score`() {
        assertEquals(
            WikipediaCriticReception.Parsed(
                scoreSource = "The Guardian",
                score = "5/5",
                quote = "la tarjeta de presentación de un talento nuevo y único",
                critic = "Alexis Petridis",
                publication = "The Guardian",
            ),
            WikipediaCriticReception.parse(EL_MAL_QUERER, WikipediaCriticReception.Context("Rosalía")),
        )
    }

    @Test
    fun `the score is the quoted outlet's or the aggregate, never another outlet's best`() {
        val box = "{{Album ratings|rev1=[[Robert Christgau]]|rev1score=A+|rev2=''[[Pitchfork (website)|Pitchfork]]''" +
            "|rev2score=8.0/10<ref>{{cite web|title=x}}</ref>|rev3=NME|rev3Score={{rating|4|5}}}}\n"
        // No quote and no aggregate: nothing to show.
        assertNull(WikipediaCriticReception.parse("==Critical reception==\n${box}The album was well received."))
        val quoted = "John Doe of ''Mag'' wrote that it was \"a bold and confident record from start to end\"." +
            "<ref>{{cite web|last=Doe|first=John|work=''Mag''}}</ref>"
        val noScore = WikipediaCriticReception.parse("==Critical reception==\n$box$quoted")!!
        assertNull(noScore.scoreSource)
        assertNull(noScore.score)
        assertEquals("a bold and confident record from start to end", noScore.quote)
        val withMc = WikipediaCriticReception.parse("==Critical reception==\n${box.replace("{{Album ratings|", "{{Album ratings|MC=77/100|")}$quoted")!!
        assertEquals("Metacritic", withMc.scoreSource)
        assertEquals("77/100", withMc.score)
        val ownOutlet = WikipediaCriticReception.parse("==Critical reception==\n${box.replace("|rev3=NME|", "|rev3=''Mag''|")}$quoted")!!
        assertEquals("Mag", ownOutlet.scoreSource)
        assertEquals("4/5", ownOutlet.score)
    }

    @Test
    fun `a song title is never the quote, and a title before the real quote does not hide it`() {
        val nyt = "<ref>{{cite news|last=Pareles|first=Jon|work=[[The New York Times]]}}</ref>"
        // Review fix 1: «praised "Style (Taylor's Version)"» is a title; the critic's words come after it in the same sentence.
        val praised = WikipediaCriticReception.parse(
            "==Critical reception==\nJon Pareles of ''[[The New York Times]]'' praised \"Style (Taylor's Version)\" and called the album " +
                "\"a lovely, sharp portrait of pop at its peak\".$nyt",
        )!!
        assertEquals("a lovely, sharp portrait of pop at its peak", praised.quote)
        assertEquals("Jon Pareles", praised.critic)
        assertEquals("The New York Times", praised.publication)
        // A quoted link is a title.
        assertEquals(
            "a lovely, sharp portrait of pop at its peak",
            WikipediaCriticReception.parse(
                "==Reception==\nPareles thought \"[[Wildest Dreams (Taylor Swift song)|Wildest Dreams]] (Taylor's Version) was always the best\" " +
                    "and wrote \"a lovely, sharp portrait of pop at its peak\".$nyt",
            )!!.quote,
        )
        // A lower-case track title is known from the page's own track listing.
        val page = "{{Infobox album\n| name = 1989 (Taylor's Version)\n| artist = [[Taylor Swift]]\n}}\n'''''1989 (Taylor's Version)''''' is…\n" +
            "==Critical reception==\nPareles found \"you're on your own, kid\" the saddest moment and wrote \"a lovely, sharp portrait of pop " +
            "at its peak\".$nyt\n==Track listing==\n{{Track listing\n| title1 = Welcome to New York\n| title2 = you're on your own, kid\n}}\n"
        assertEquals("a lovely, sharp portrait of pop at its peak", WikipediaCriticReception.parsePage(page, "1989 (Taylor's Version)", "Taylor Swift")!!.quote)
        assertEquals(
            "without the track listing the title would read as a sentence",
            "you're on your own, kid",
            WikipediaCriticReception.parse(WikipediaCriticReception.receptionText(page)!!)!!.quote,
        )
        // Only titles, nothing else: no card.
        assertNull(
            WikipediaCriticReception.parse(
                "==Reception==\nPareles praised the songs \"Is It Over Now? (Taylor's Version)\" and \"Slut! (Taylor's Version)\".$nyt",
            ),
        )
    }

    @Test
    fun `the artist's own words are never a critic's`() {
        val billboard = "<ref>{{cite web|last=Doe|first=Jane|work=''Billboard''}}</ref>"
        val swift = WikipediaCriticReception.Context("Taylor Swift")
        // Review fix 6: an interview's words are the artist's, even with the interviewer's name before them.
        assertNull(
            WikipediaCriticReception.parse(
                "==Reception==\nIn an interview with Jane Doe of ''Billboard'', Swift said \"I wanted to make the record I always dreamed of\".$billboard",
                swift,
            ),
        )
        assertNull(
            WikipediaCriticReception.parse(
                "==Reception==\nJane Doe of ''Billboard'' wrote that Swift later told her \"this is the record I always dreamed of making\".$billboard",
                swift,
            ),
        )
        assertNull(
            WikipediaCriticReception.parse(
                "==Reception==\nJane Doe of ''Billboard'' noted that, according to Swift, \"this is the record I always dreamed of making\".$billboard",
                swift,
            ),
        )
        // A reference written by the artist.
        assertNull(
            WikipediaCriticReception.parse(
                "==Reception==\nTaylor Swift wrote \"this is the record I always dreamed of making\".<ref>{{cite web|last=Swift|first=Taylor|work=Tumblr}}</ref>",
                swift,
            ),
        )
        // The critic saying it is still the critic.
        assertEquals(
            "this is the record she always dreamed of making",
            WikipediaCriticReception.parse(
                "==Reception==\nJane Doe of ''Billboard'' said \"this is the record she always dreamed of making\".$billboard",
                swift,
            )!!.quote,
        )
    }

    @Test
    fun `templates keep their words, entities are decoded, and a quote with markup left is dropped`() {
        val mag = "<ref>{{cite web|last=Doe|first=John|work=''Mag''}}</ref>"
        // Review fix 5: {{not a typo|…}}, {{sic|…}} and {{lang|…}} keep the word; &quot; &#39; &amp; are real characters.
        assertEquals(
            "it recieved every bit of the praise & the noise it's got, c'est la vie",
            WikipediaCriticReception.parse(
                "==Reception==\nJohn Doe of ''Mag'' wrote &quot;it {{not a typo|recieved}} every bit of the praise &amp; the noise it&#39;s got, " +
                    "{{lang|fr|c'est la vie}}&quot;.$mag",
            )!!.quote,
        )
        assertEquals("definately", WikipediaCriticReception.plain("{{sic|defin|ately}}"))
        assertEquals("wrote it", WikipediaCriticReception.plain("wrote{{efn|A footnote.}} it{{citation needed|date=May 2024}}"))
        assertEquals("Ludovic Hunter-Tilney", WikipediaCriticReception.plain("[[Ludovic Hunter-Tilney|Ludovic&nbsp;Hunter-Tilney]]"))
        // Markup the parser cannot read stays out of the card.
        assertNull(
            WikipediaCriticReception.parse("==Reception==\nJohn Doe of ''Mag'' wrote \"a record that [[sounds like nothing else around today\".$mag"),
        )
        assertNull(
            WikipediaCriticReception.parse("==Reception==\nJohn Doe of ''Mag'' wrote \"a record where &lt;everything&gt; sounds like nothing else\".$mag"),
        )
    }

    @Test
    fun `each quote is tied to its own clause and reference, never to the critic named before`() {
        val rs = "<ref name=RS>{{cite magazine|last=Sheffield|first=Rob|magazine=[[Rolling Stone]]}}</ref>"
        val pf = "<ref name=PF>{{cite web|last=Cox|first=Jamieson|website=[[Pitchfork (website)|Pitchfork]]}}</ref>"
        val box = "{{Music ratings|rev1=''[[Rolling Stone]]''|rev1score={{Rating|5|5}}|rev2=''[[Pitchfork (website)|Pitchfork]]''|rev2score=8.0/10}}\n"
        // Re-review fix 1: two critics in one sentence with stacked references — Cox's words are Cox's, with Pitchfork's score.
        val stacked = WikipediaCriticReception.parse(
            "==Critical reception==\n${box}Rob Sheffield of ''Rolling Stone'' called it \"a gem\", and ''Pitchfork'''s Jamieson Cox described it " +
                "as \"a carefully calibrated pop record that never quite lets go\".$rs$pf\n",
        )!!
        assertEquals("a carefully calibrated pop record that never quite lets go", stacked.quote)
        assertEquals("Jamieson Cox", stacked.critic)
        assertEquals("Pitchfork", stacked.publication)
        assertEquals("Pitchfork", stacked.scoreSource)
        assertEquals("8.0/10", stacked.score)
        // The same with a Title Case title first (the reviewer's T5): the title does not end Cox's clause.
        val t5 = WikipediaCriticReception.parse(
            "==Critical reception==\nRob Sheffield of ''Rolling Stone'' called it \"Swift's Best\", while Jamieson Cox found it " +
                "\"a carefully calibrated pop record that never quite lets go\".<ref>{{cite magazine|last=Sheffield|first=Rob|magazine=[[Rolling Stone]]}}</ref>" +
                "<ref>{{cite web|last=Cox|first=Jamieson|website=[[Pitchfork (website)|Pitchfork]]}}</ref>\n",
            WikipediaCriticReception.Context("Taylor Swift"),
        )!!
        assertEquals("Jamieson Cox", t5.critic)
        assertEquals("a carefully calibrated pop record that never quite lets go", t5.quote)
        // Cox's reference is the only one, after Sheffield's words: Cox's own quote is too short, and the clause that introduces the
        // second quote names Sheffield, not Cox — so Sheffield's words are never given to Cox.
        assertNull(
            WikipediaCriticReception.parse(
                "==Critical reception==\nJamieson Cox found the album \"a gem\", and Sheffield said it " +
                    "\"never quite lets go of the listener at all\".$pf\n",
            ),
        )
        // Three references for two quotes: they cannot be paired, so nothing is attributed.
        assertNull(
            WikipediaCriticReception.parse(
                "==Critical reception==\nRob Sheffield called it \"a gem of a record from start to end\", and Jamieson Cox called it " +
                    "\"a carefully calibrated pop record\".$rs$pf<ref>{{cite web|last=Roe|first=Jane|work=Mag}}</ref>\n",
            ),
        )
    }

    @Test
    fun `a reference inside a quote before stacked references never crashes the page`() {
        // Third review: quote 1 holds a reference and quotes 2 and 3 share two stacked ones — quote 1 is not among the quotes those
        // references serve, and indexOf gave -1 (IndexOutOfBoundsException, the album page crashed on every open).
        val smith = "<ref>{{cite web|last=Smith|first=Jo|work=Mag}}</ref>"
        val roe = "<ref>{{cite web|last=Roe|first=Jane|work=Other}}</ref>"
        val text = "==Critical reception==\nSmith wrote \"a great album$smith indeed full of hooks\", \"second quote words here today\", and " +
            "\"third quote words here today\"$smith$roe\n"
        assertNull(WikipediaCriticReception.parse(text))
        assertNull(WikipediaCriticReception.parsePage(text, "Album", "Artist"))
    }

    @Test
    fun `an inch mark or an unpaired straight quote never turns narration into the quote`() {
        val rs = "<ref name=RS>{{cite magazine|last=Sheffield|first=Rob|magazine=[[Rolling Stone]]}}</ref>"
        // Re-review fix 2 (the reviewer's T4): before, the quote was «, writing that the whole album is».
        val t4 = WikipediaCriticReception.parse(
            "==Critical reception==\nThe deluxe 12\" vinyl drew praise. Sheffield called it \"a gem\", writing that the whole album is " +
                "\"a record that never lets go\".$rs\n",
        )
        assertTrue(t4?.quote == null || !t4.quote!!.startsWith(","))
        assertNull(t4)
        // An inch mark in the paragraph does not hide a well-formed quote.
        assertEquals(
            "a record that never lets go of you",
            WikipediaCriticReception.parse(
                "==Critical reception==\nThe 7\" single drew praise, and Rob Sheffield called the album \"a record that never lets go of you\".$rs\n",
            )!!.quote,
        )
        // An unpaired straight quote that is no inch mark: the paragraph's straight quotes are ignored.
        assertNull(
            WikipediaCriticReception.parse(
                "==Critical reception==\nIt sold 5\" units. Rob Sheffield said \"a record that never lets go of you\".$rs\n",
            ),
        )
        // A quote may open on an ellipsis (es.wikipedia «Motomami», Mark Richardson); narration opening on a comma or full stop may not.
        assertEquals(
            "... the variety of future pop blends rap and flamenco",
            WikipediaCriticReception.parse(
                "==Critical reception==\nRob Sheffield writes: \"... the variety of future pop blends rap and flamenco\".$rs\n",
            )!!.quote,
        )
        assertNull(
            WikipediaCriticReception.parse(
                "==Critical reception==\nRob Sheffield called it \"good\"\". the whole album is a long record\".$rs\n",
            ),
        )
        // Curly quotes still work in such a paragraph.
        assertEquals(
            "a record that never lets go of you",
            WikipediaCriticReception.parse(
                "==Critical reception==\nIt sold 5\" units. Rob Sheffield said “a record that never lets go of you”.$rs\n",
            )!!.quote,
        )
    }

    @Test
    fun `an outlet's score is only its own, never a namesake's`() {
        fun scoreFor(boxName: String, citeWork: String): String? = WikipediaCriticReception.parse(
            "==Critical reception==\n{{Music ratings|rev1=''$boxName''|rev1score={{Rating|5|5}}}}\nJohn Doe of ''$citeWork'' wrote " +
                "\"a bold and confident record from start to end\".<ref>{{cite web|last=Doe|first=John|work=''$citeWork''}}</ref>\n",
        )!!.scoreSource
        // Re-review fix 3.
        assertNull(scoreFor("Spinner", "Spin"))
        assertNull(scoreFor("Rolling Stone Australia", "Rolling Stone"))
        assertNull(scoreFor("The Times of India", "The Times"))
        assertNull(scoreFor("Independent Weekly", "The Independent"))
        assertEquals("Pitchfork Media", scoreFor("Pitchfork Media", "Pitchfork"))
        assertEquals("Paste", scoreFor("Paste", "Paste Magazine"))
        assertEquals("The Guardian", scoreFor("The Guardian", "Guardian"))
        assertEquals("Albumism.com", scoreFor("Albumism.com", "Albumism"))
        assertEquals("Clash", scoreFor("[[Clash (magazine)|Clash]]", "Clash (magazine)"))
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
    fun `the critics' sections are read, never the commercial, chart or controversy ones`() {
        val kind = WikipediaCriticReception::sectionKind
        assertEquals(WikipediaCriticReception.SectionKind.CRITICAL, kind("Critical reception"))
        assertEquals(WikipediaCriticReception.SectionKind.CRITICAL, kind("<i>Critical</i> response"))
        assertEquals(WikipediaCriticReception.SectionKind.CRITICAL, kind("Recepción crítica"))
        assertEquals(WikipediaCriticReception.SectionKind.CRITICAL, kind("Comentarios de la crítica"))
        assertEquals(WikipediaCriticReception.SectionKind.CRITICAL, kind("Crítica"))
        assertEquals(WikipediaCriticReception.SectionKind.CRITICAL, kind("Critical and commercial reception"))
        assertEquals(WikipediaCriticReception.SectionKind.GENERAL, kind("Reception"))
        assertEquals(WikipediaCriticReception.SectionKind.GENERAL, kind("Recepción"))
        // Review fix 3: these start like a reception but are not the critics.
        assertEquals(WikipediaCriticReception.SectionKind.EXCLUDED, kind("Recepción comercial"))
        assertEquals(WikipediaCriticReception.SectionKind.EXCLUDED, kind("Críticas y controversias"))
        assertEquals(WikipediaCriticReception.SectionKind.EXCLUDED, kind("Commercial performance"))
        assertEquals(WikipediaCriticReception.SectionKind.EXCLUDED, kind("Year-end lists"))
        assertEquals(WikipediaCriticReception.SectionKind.OTHER, kind("Track listing"))

        val page = "Lead.\n==Background==\nB.\n==Recepción==\nGENERAL LEAD\n===Recepción comercial===\nSALES\n===Críticas y controversias===\n" +
            "SCANDAL\n====Respuesta====\nNESTED SCANDAL\n===Recepción crítica===\nCRITICS\n====Reseñas====\nMORE CRITICS\n" +
            "==Lista de canciones==\nTRACKS\n"
        val text = WikipediaCriticReception.receptionText(page)!!
        assertTrue(text.indexOf("CRITICS") in 0 until text.indexOf("MORE CRITICS"))
        assertTrue("the critics come before the general lead", text.indexOf("MORE CRITICS") < text.indexOf("GENERAL LEAD"))
        for (out in listOf("SALES", "SCANDAL", "TRACKS", "Lead.", "B.")) assertFalse(out, text.contains(out))
        assertNull(WikipediaCriticReception.receptionText("==Background==\nB.\n==Track listing==\nT.\n"))
    }

    @Test
    fun `the critics record keeps what it found with its parser, and asks again when either is old`() {
        val version = WikipediaCriticReception.PARSER_VERSION
        val review = AlbumCriticReview("en", "Lauren Daigle (album)", "Jesus Freak Hideout", "4/5", "Tab\tand\nline \\ end", "Alex Caldwell", "Jesus Freak Hideout")
        val found = AlbumCriticMemo("es", 20_600L, review)
        assertEquals(version, found.parserVersion)
        assertEquals(found, AlbumCriticMemo.decode(found.encode()))
        val nothing = AlbumCriticMemo("es", 20_600L, null)
        assertEquals(nothing, AlbumCriticMemo.decode(nothing.encode()))
        assertNull(AlbumCriticMemo.decode("garbage"))
        assertNull(AlbumCriticMemo.decode(null))
        assertTrue(AlbumCriticMemo.needsLookup(null, "es", 20_600L))
        assertFalse("found is kept three months", AlbumCriticMemo.needsLookup(found, "es", 20_689L))
        assertTrue("then read again", AlbumCriticMemo.needsLookup(found, "es", 20_690L))
        assertTrue("another app language", AlbumCriticMemo.needsLookup(found, "en", 20_600L))
        assertFalse(AlbumCriticMemo.needsLookup(nothing, "es", 20_629L))
        assertTrue(AlbumCriticMemo.needsLookup(nothing, "es", 20_630L))
        // Review fix 2: a card stored by the first parser (nine fields, no version) is neither shown nor kept.
        val legacy = AlbumCriticMemo.decode(found.encode().substringBeforeLast('\t'))!!
        assertEquals(1, legacy.parserVersion)
        assertEquals(review, legacy.review)
        assertNull(AlbumCriticMemo.shown(legacy))
        assertTrue(AlbumCriticMemo.needsLookup(legacy, "es", 20_601L))
        assertTrue(AlbumCriticMemo.needsLookup(found.copy(parserVersion = version - 1), "es", 20_601L))
        assertEquals(review, AlbumCriticMemo.shown(found))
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
