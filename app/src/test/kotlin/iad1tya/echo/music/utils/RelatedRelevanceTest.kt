package iad1tya.echo.music.utils

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import iad1tya.echo.music.utils.RelatedRelevance.PageSong
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1205 (owner 2026-12-14): «En quisas te interese lo que está debajo de playlist álbumes ep canciones me salen
 * recomendaciones que nada que ver» and «Los álbumes tiene información genérica eso no me gusta». The foot of a page shows only what is
 * tied to its own artists, and the album page never writes a made-up «Acerca de».
 */
class RelatedRelevanceTest {
    private val bunny = Artist("Bad Bunny", "UCbunny")
    private val feid = Artist("Feid", "UCfeid")
    private val mora = Artist("Mora", "UCmora")

    private fun album(id: String, vararg by: Artist) = AlbumItem(browseId = id, playlistId = "OLAK$id", title = "Album $id", artists = by.toList(), thumbnail = "t")
    private fun list(id: String, title: String, author: Artist? = null) =
        PlaylistItem(id = id, title = title, author = author, songCountText = null, thumbnail = null, playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null)
    private fun artist(a: Artist) = ArtistItem(id = a.id!!, title = a.name, thumbnail = null, shuffleEndpoint = null, radioEndpoint = null)
    private fun song(id: String, vararg by: Artist) = SongItem(id = id, title = "s", artists = by.toList(), thumbnail = "t")

    @Test
    fun `the seed is the first song of the page's most credited artist, never a local file`() {
        val songs = listOf(
            PageSong("aaaaaaaaaa1", listOf(feid)),
            PageSong("bbbbbbbbbb2", listOf(bunny)),
            PageSong("cccccccccc3", listOf(bunny, feid)),
            PageSong("dddddddddd4", listOf(bunny)),
        )
        assertEquals("bbbbbbbbbb2", RelatedRelevance.seedOf(songs))
        // A song of this device has no YouTube id to ask about.
        assertEquals("aaaaaaaaaa1", RelatedRelevance.seedOf(listOf(PageSong("/sdcard/x.flac", listOf(bunny)), PageSong("aaaaaaaaaa1", listOf(feid)))))
        assertNull(RelatedRelevance.seedOf(listOf(PageSong("local-1", listOf(bunny)))))
        assertNull(RelatedRelevance.seedOf(emptyList()))
        // No artist at all: the first song that can be asked about.
        assertEquals("eeeeeeeeee5", RelatedRelevance.seedOf(listOf(PageSong("eeeeeeeeee5", emptyList()), PageSong("ffffffffff6", emptyList()))))
    }

    @Test
    fun `the foot keeps similar artists, albums tied to the page and lists naming its artists, and drops generic lists`() {
        val anchors = RelatedRelevance.anchorsOf(listOf(PageSong("aaaaaaaaaa1", listOf(bunny))))
        val related = listOf(
            list("PLhits", "Éxitos de hoy"),
            list("PLthisis", "This Is Bad Bunny"),
            list("PLmora", "Mora: lo esencial"),
            list("PLauthor", "Perreo", author = bunny),
            album("own", bunny),
            album("similar", mora),
            album("other", Artist("Somebody Else", "UCelse")),
            artist(mora),
        )
        val shown = RelatedRelevance.footerItems(related, anchors, max = 16).map { it.id }
        // «Mora: lo esencial» names only a one-word common name (review 1): dropped.
        assertEquals(listOf("PLthisis", "PLauthor", "own", "similar", "UCmora"), shown)
        assertEquals(2, RelatedRelevance.footerItems(related, anchors, max = 2).size)
        // Nothing tied to the page: nothing, rather than something unrelated.
        assertTrue(RelatedRelevance.footerItems(listOf(list("PLhits", "Éxitos de hoy"), album("other", Artist("X Y Z", null))), anchors, 16).isEmpty())
    }

    @Test
    fun `names match whole words only, and placeholder or too short names never anchor anything`() {
        val anchors = RelatedRelevance.anchorsOf(
            listOf(PageSong("aaaaaaaaaa1", listOf(Artist("Eve", null), Artist("Various Artists", null), Artist("VA", null), Artist("XO", null)))),
        )
        assertTrue(anchors.mentionedIn("Best of Eve"))
        assertFalse(anchors.mentionedIn("Steve's mix"))
        assertFalse(anchors.mentionedIn("Various Artists Hits"))
        assertFalse(anchors.matches(Artist("Various Artists", null)))
        assertFalse(anchors.matches(Artist("XO", null)))
        assertTrue(anchors.matches(Artist("EVE", "UCother")))
    }

    @Test
    fun `an album's other releases are only its artists' own`() {
        val releases = listOf(album("a", bunny), album("b", mora), album("c", Artist("Bad Bunny", null)), album("d", feid, bunny))
        assertEquals(listOf("a", "c", "d"), RelatedRelevance.ownArtistReleases(releases, listOf(bunny)).map { it.id })
        assertTrue(RelatedRelevance.ownArtistReleases(releases, null).isEmpty())
        assertTrue(RelatedRelevance.ownArtistReleases(releases, listOf(Artist("Various Artists", null))).isEmpty())
    }

    @Test
    fun `a YouTube Music list's author's lists only when the author is an artist of the list`() {
        val songs = listOf(song("aaaaaaaaaa1", bunny), song("bbbbbbbbbb2", feid, bunny))
        assertTrue(RelatedRelevance.creatorIsListArtist("UCbunny", songs))
        // YouTube Music's own channel, or a listener's.
        assertFalse(RelatedRelevance.creatorIsListArtist("UC-9-kyTW8ZkZNDHQJ6FgpwQ", songs))
        assertFalse(RelatedRelevance.creatorIsListArtist("UCbunny", emptyList()))
    }

    @Test
    fun `review 1 - a one-word common name alone in a list's title is not enough`() {
        val queen = Artist("Queen", "UCqueen")
        // Bad Bunny leads the page; Queen, Abba and Love are credited once.
        val anchors = RelatedRelevance.anchorsOf(
            listOf(
                PageSong("aaaaaaaaaa1", listOf(bunny)),
                PageSong("bbbbbbbbbb2", listOf(bunny)),
                PageSong("cccccccccc3", listOf(queen, Artist("Abba", null), Artist("Love", null))),
            ),
        )
        val related = listOf(
            list("PLthisIs", "This Is Queen"),
            list("PLlove", "Love Songs"),
            list("PLtwo", "Queen and Abba"),
            list("PLauthor", "Greatest", author = queen),
            list("PLauthorName", "Live", author = Artist("Queen", null)),
        )
        assertEquals(listOf("PLtwo", "PLauthor", "PLauthorName"), RelatedRelevance.footerItems(related, anchors, 16).map { it.id })
        assertTrue(RelatedRelevance.weak("queen"))
        assertFalse(RelatedRelevance.weak("rosalia"))
        assertFalse(RelatedRelevance.weak("bad bunny"))
    }

    @Test
    fun `review 1 - names in any script, without accents, and every artist of a credit line`() {
        // Accents and punctuation do not matter.
        val rosalia = RelatedRelevance.anchorsOf(listOf(PageSong("aaaaaaaaaa1", listOf(Artist("Rosalía", null), Artist("AC/DC", null)))))
        assertTrue(rosalia.mentionedIn("Lo mejor de Rosalia"))
        assertTrue(rosalia.mentionedIn("Best of AC-DC"))
        // Cyrillic is a script with spaces: whole words, and a short one-word name is weak like a Latin one (unless it leads the page).
        val kino = RelatedRelevance.anchorsOf(
            listOf(
                PageSong("aaaaaaaaaa1", listOf(Artist("Сплин", null))),
                PageSong("bbbbbbbbbb2", listOf(Artist("Сплин", null))),
                PageSong("cccccccccc3", listOf(Artist("Кино", null))),
            ),
        )
        assertTrue(kino.mentionedIn("Группа Кино"))
        assertEquals(listOf("PLs"), RelatedRelevance.footerItems(listOf(list("PLk", "Кино — лучшее"), list("PLs", "Сплин: лучшее")), kino, 16).map { it.id })
        assertEquals(listOf("k"), RelatedRelevance.footerItems(listOf(album("k", Artist("КИНО", null))), kino, 16).map { it.id })
        // Hangul and Han are written without spaces: the name anywhere in the title (Korean particles stick to it).
        val iu = RelatedRelevance.anchorsOf(listOf(PageSong("aaaaaaaaaa1", listOf(Artist("아이유", null), Artist("周杰伦", null)))))
        assertEquals(
            listOf("PLiu", "PLjay"),
            RelatedRelevance.footerItems(listOf(list("PLiu", "아이유의 노래"), list("PLjay", "周杰伦精选"), list("PLx", "K-pop 2024")), iu, 16).map { it.id },
        )
        // «feat.», «ft.», «&», «x», «,» split one credit line into its artists; «Daft Punk» is not «Da» + «Punk».
        assertEquals(listOf("bad bunny feat drake", "bad bunny", "drake"), RelatedRelevance.nameKeys("Bad Bunny feat. Drake"))
        assertEquals(listOf("peso pluma x natanael cano", "peso pluma", "natanael cano"), RelatedRelevance.nameKeys("Peso Pluma x Natanael Cano"))
        assertEquals(listOf("simon garfunkel", "simon", "garfunkel"), RelatedRelevance.nameKeys("Simon & Garfunkel"))
        assertEquals(listOf("abc bcd ft cde", "abc", "bcd", "cde"), RelatedRelevance.nameKeys("Abc, Bcd ft. Cde"))
        assertEquals(listOf("daft punk"), RelatedRelevance.nameKeys("Daft Punk"))
        assertEquals(listOf("lefty sm"), RelatedRelevance.nameKeys("Lefty SM"))
        val credit = RelatedRelevance.anchorsOf(listOf(PageSong("aaaaaaaaaa1", listOf(Artist("Bad Bunny feat. Drake", null)))))
        assertTrue(credit.matches(Artist("Drake", "UCdrake")))
        assertTrue(credit.matches(Artist("Drake & Future", null)))
        // Songs of a related answer: by the page's artists only.
        val shown = RelatedRelevance.footerItems(listOf(song("bbbbbbbbbb2", Artist("Drake", null)), song("cccccccccc3", Artist("Other", null))), credit, 16)
        assertEquals(listOf("bbbbbbbbbb2"), shown.map { it.id })
    }

    @Test
    fun `review 1 - a related page is kept per seed for a while and bounded, and a song is tried once a day`() {
        val now = 1_000_000L
        assertNull(RelatedPageCache.cached("seedReview1", now))
        RelatedPageCache.put("seedReview1", RelatedPageCache.Answer(null, null), now)
        assertTrue(RelatedPageCache.cached("seedReview1", now + 1) != null)
        assertNull(RelatedPageCache.cached("seedReview1", now + RelatedPageCache.TTL_MS))
        // A clock that went back expires the entry instead of keeping it for good.
        RelatedPageCache.put("seedReview1b", RelatedPageCache.Answer(null, null), now)
        assertNull(RelatedPageCache.cached("seedReview1b", now - 1))
        // Bounded.
        val last = 2 * RelatedPageCache.MAX_SEEDS - 1
        for (i in 0..last) RelatedPageCache.put("seedBound$i", RelatedPageCache.Answer(null, null), now)
        assertNull(RelatedPageCache.cached("seedBound0", now))
        assertTrue(RelatedPageCache.cached("seedBound$last", now) != null)

        assertTrue(RelatedLookupMemo.firstToday("songReview1", now))
        assertFalse(RelatedLookupMemo.firstToday("songReview1", now + 60_000))
        assertTrue(RelatedLookupMemo.firstToday("songReview1", now + RelatedLookupMemo.PERIOD_MS))
        assertTrue(RelatedLookupMemo.firstToday("songReview1b", now))
        assertTrue(RelatedLookupMemo.firstToday("songReview1b", now - 1))
    }

    @Test
    fun `review 2 - the page's lead artist's own short name stands alone in a list title, another short word does not`() {
        val feid = Artist("Feid", "UCfeid")
        // A Feid album with one song featuring someone called «Love».
        val anchors = RelatedRelevance.anchorsOf(
            listOf(
                PageSong("aaaaaaaaaa1", listOf(feid)),
                PageSong("bbbbbbbbbb2", listOf(feid, Artist("Love", null))),
                PageSong("cccccccccc3", listOf(feid)),
            ),
        )
        assertEquals(setOf("feid"), anchors.lead)
        val related = listOf(
            // YouTube Music's own editorial list of the artist: its author is YouTube Music, not Feid.
            list("PLessentials", "Feid: lo esencial", author = Artist("YouTube Music", "UC-9-kyTW8ZkZNDHQJ6FgpwQ")),
            list("PLlove", "Love Songs"),
            list("PLdrama", "Drama Queen"),
        )
        assertEquals(listOf("PLessentials"), RelatedRelevance.footerItems(related, anchors, 16).map { it.id })
        // The lead is the one the seed is asked about.
        assertEquals("aaaaaaaaaa1", RelatedRelevance.seedOf(listOf(PageSong("aaaaaaaaaa1", listOf(feid)))))
        // A page of no song that can be asked about has no lead.
        assertTrue(RelatedRelevance.anchorsOf(listOf(PageSong("local-1", listOf(feid)))).lead.isEmpty())
    }

    @Test
    fun `review 2 - an artist with its own id is one artist, its name never split`() {
        assertEquals(listOf("florence the machine"), RelatedRelevance.keysOf(Artist("Florence + The Machine", "UCflorence")))
        assertEquals(listOf("belle sebastian"), RelatedRelevance.keysOf(Artist("Belle & Sebastian", "UCbelle")))
        assertEquals(listOf("earth wind fire"), RelatedRelevance.keysOf(Artist("Earth, Wind & Fire", "UCewf")))
        val page = RelatedRelevance.anchorsOf(
            listOf(PageSong("aaaaaaaaaa1", listOf(Artist("Florence + The Machine", "UCflorence"), Artist("Belle & Sebastian", "UCbelle")))),
        )
        assertFalse(page.matches(Artist("Sebastian", null)))
        assertFalse(page.mentionedIn("The Machine Mix"))
        assertTrue(page.mentionedIn("Florence + The Machine: lo esencial"))
        // A credit line with no id of its own still names each of its artists.
        assertEquals(listOf("bad bunny feat drake", "bad bunny", "drake"), RelatedRelevance.keysOf(Artist("Bad Bunny feat. Drake", null)))
        // A similar artist from the related answer is one artist too.
        val similar = RelatedRelevance.footerItems(
            listOf(artist(Artist("Florence + The Machine", "UCflorence")), album("machine", Artist("The Machine", null))),
            RelatedRelevance.anchorsOf(listOf(PageSong("aaaaaaaaaa1", listOf(feid)))),
            16,
        )
        assertEquals(listOf("UCflorence"), similar.map { it.id })
    }

    @Test
    fun `review 2 - Hangul is folded by syllable, not by jamo, and a kana keeps its voicing`() {
        assertEquals("아이유", RelatedRelevance.fold("아이유"))
        assertEquals("ガ", RelatedRelevance.fold("ガ"))
        assertEquals("rosalia", RelatedRelevance.fold("Rosalía"))
        // «비» (Rain) is one syllable: too short to tie anything (by name; its id still does), never a match for «빈», «빛», «빌».
        assertTrue(RelatedRelevance.nameKeys("비").isEmpty())
        val two = RelatedRelevance.anchorsOf(listOf(PageSong("aaaaaaaaaa1", listOf(Artist("태여", null)))))
        assertFalse(two.mentionedIn("태연 베스트"))
        assertTrue(two.mentionedIn("태여 베스트"))
        // A Thai vowel sign stays in its word.
        assertEquals("ศิลปิน", RelatedRelevance.fold("ศิลปิน"))
    }

    @Test
    fun `review 2 - one read per seed at a time, shared by every caller, and a failed read is not kept`() = runBlocking {
        val reads = java.util.concurrent.atomic.AtomicInteger()
        val release = CompletableDeferred<Unit>()
        val first = async {
            RelatedPageCache.shared("review2Shared") { reads.incrementAndGet(); release.await(); RelatedPageCache.Answer(null, null) }
        }
        val second = async {
            RelatedPageCache.shared("review2Shared") { reads.incrementAndGet(); RelatedPageCache.Answer(null, null) }
        }
        repeat(5) { yield() }
        release.complete(Unit)
        val a = first.await()
        val b = second.await()
        assertEquals(1, reads.get())
        assertTrue(a != null && a === b)
        // Kept: a later caller does not read again.
        assertTrue(RelatedPageCache.shared("review2Shared") { reads.incrementAndGet(); null } === a)
        assertEquals(1, reads.get())
        // A failed read is not kept: the next caller reads again.
        assertNull(RelatedPageCache.shared("review2Failed") { reads.incrementAndGet(); null })
        assertTrue(RelatedPageCache.shared("review2Failed") { reads.incrementAndGet(); RelatedPageCache.Answer(null, null) } != null)
        assertEquals(3, reads.get())
    }

    @Test
    fun `review 3 - only a YouTube channel id makes a credit one artist, a library-made id does not`() {
        // `ArtistEntity.generateArtistId()`: «LA» + 8 letters, for a name with no channel.
        assertEquals(
            listOf("bad bunny jhay cortez", "bad bunny", "jhay cortez"),
            RelatedRelevance.keysOf(Artist("Bad Bunny, Jhay Cortez", "LAabcdefgh")),
        )
        assertEquals(listOf("bad bunny jhay cortez"), RelatedRelevance.keysOf(Artist("Bad Bunny, Jhay Cortez", "UCxyz")))
        assertEquals(listOf("belle sebastian"), RelatedRelevance.keysOf(Artist("Belle & Sebastian", "UCbelle")))
        // A Me gusta page whose song came from the library with that credit line ties an album by either artist.
        val liked = RelatedRelevance.anchorsOf(listOf(PageSong("aaaaaaaaaa1", listOf(Artist("Bad Bunny, Jhay Cortez", "LAabcdefgh")))))
        assertTrue(liked.matches(Artist("Jhay Cortez", "UCjhay")))
        assertTrue(liked.matches(Artist("Bad Bunny", null)))
    }

    @Test
    fun `review 3 - symbols, variation selectors, harakat and niqqud never stay in a name`() {
        assertEquals("feid hits", RelatedRelevance.fold("⭐\uFE0FFeid hits"))
        assertEquals("feid", RelatedRelevance.fold("Feid ❤\uFE0F"))
        assertEquals(listOf("feid"), RelatedRelevance.nameKeys("Feid ❤\uFE0F"))
        assertEquals("葛", RelatedRelevance.fold("葛\uDB40\uDD00"))
        assertEquals("فيروز", RelatedRelevance.fold("فَيْرُوز"))
        assertEquals(RelatedRelevance.fold("فيروز"), RelatedRelevance.fold("فَيْرُوز"))
        assertEquals("שלום", RelatedRelevance.fold("שָׁלוֹם"))
        // A mark with nothing before it goes too.
        assertEquals("a", RelatedRelevance.fold("\u0301a"))
        // Hangul and kana as before: by syllable, with their voicing.
        assertEquals("아이유", RelatedRelevance.fold("아이유"))
        assertEquals("ガ", RelatedRelevance.fold("ガ"))
        assertEquals("ศิลปิน", RelatedRelevance.fold("ศิลปิน"))
        val page = RelatedRelevance.anchorsOf(listOf(PageSong("aaaaaaaaaa1", listOf(Artist("Feid ❤\uFE0F", null)))))
        assertTrue(page.mentionedIn("⭐\uFE0FFeid hits"))
    }

    @Test
    fun `1205 review 3 - pin - the foot's page waits for a whole list and coalesces a burst, and stale text is gone`() {
        val external = main("ui/newui/AuraExternalListScreen.kt")
        // Row 1716 (owner 2026-12-20, «siento que tardó»): reached while still filling, the foot works from ONE snapshot of the songs
        // found by then (never each row as it arrives); whole, it follows the list as before.
        assertTrue(external.contains("val footSongs = if (page != null && page.continuation == null) songs else reachedFootSongs"))
        assertTrue(external.contains("rememberFooterPage<SongItem>(if (bitChordRelease && footSongs != null) footSongs else emptyList())"))
        assertTrue(external.contains("LaunchedEffect(Unit) { if (reachedFootSongs == null && songs.isNotEmpty()) reachedFootSongs = songs }"))
        val footer = main("ui/newui/AuraSuggestedFooter.kt")
        assertTrue(footer.contains("if (footerPageSettles(walked[0])) delay(FOOTER_PAGE_SETTLE_MS)"))
        assertFalse(main("viewmodels/HomeViewModel.kt").contains("two at a time"))
        assertFalse(main("utils/RelatedPageCache.kt").contains("about one round"))
        val rules = main("utils/RelatedRelevance.kt")
        assertTrue(rules.contains("nameKeys(artist.name, split = artist.id?.let { ArtistSyncPolicy.channelKey(it).startsWith(\"UC\") } != true)"))
        assertTrue(rules.contains("variationSelector(cp) -> Unit"))
    }

    @Test
    fun `review 4 - a library alias of a channel («MPLAUC…») is one artist too`() {
        assertEquals(listOf("earth wind fire"), RelatedRelevance.keysOf(Artist("Earth, Wind & Fire", "MPLAUCewf")))
        // An «MPLA» id that is not a channel's proves nothing.
        assertEquals(listOf("abc bcd", "abc", "bcd"), RelatedRelevance.keysOf(Artist("Abc & Bcd", "MPLAxyz")))
    }

    @Test
    fun `review 4 - a title costs its own words, and finds the same names as before`() {
        // A long page: thousands of names, as at the end of a big «Me gusta».
        val many = (1..5000).map { PageSong("v%010d".format(it), listOf(Artist("Artist Number $it", null))) }
        val anchors = RelatedRelevance.anchorsOf(many + PageSong("aaaaaaaaaa1", listOf(Artist("Bad Bunny feat. Drake", null), Artist("아이유", null))))
        assertEquals(setOf("artist number 4321"), anchors.mentionedNames("Best of Artist Number 4321"))
        assertEquals(setOf("bad bunny", "drake"), anchors.mentionedNames("Bad Bunny y Drake"))
        assertEquals(setOf("아이유"), anchors.mentionedNames("아이유의 노래"))
        assertTrue(anchors.mentionedNames("Number 43 hits").isEmpty())
        assertTrue(anchors.mentionedNames("").isEmpty())
        val lists = (1..15).map { list("PL$it", "Mix $it of Artist Number ${it * 100}") } + list("PLother", "Reggaeton Hits")
        assertEquals(15, RelatedRelevance.footerItems(lists, anchors, 64).size)
    }

    @Test
    fun `review 4 - the shelf of an answer and a page is kept by their identity and read back without filtering again`() {
        val page = RelatedRelevance.footerPage(listOf(PageSong("aaaaaaaaaa1", listOf(bunny))))
        val answer = listOf(list("PLthisis", "This Is Bad Bunny"), list("PLhits", "Éxitos de hoy"), album("own", bunny))
        assertNull(RelatedShownMemo.get(answer, page, emptySet(), 16))
        val first = RelatedShownMemo.filter(answer, page, emptySet(), 16)
        assertEquals(listOf("PLthisis", "own"), first.map { it.id })
        // The item coming back: same answer, same page, same ids left out → the very same list, nothing filtered again.
        assertTrue(RelatedShownMemo.get(answer, page, setOf(), 16) === first)
        assertTrue(RelatedShownMemo.filter(answer, page, emptySet(), 16) === first)
        // The page's own ids are left out inside.
        assertEquals(listOf("PLthisis"), RelatedShownMemo.filter(answer, page, setOf("own"), 16).map { it.id })
        // An equal but different answer, or another page, is another entry.
        assertNull(RelatedShownMemo.get(answer.toList(), page, emptySet(), 16))
        assertNull(RelatedShownMemo.get(answer, RelatedRelevance.footerPage(listOf(PageSong("aaaaaaaaaa1", listOf(bunny)))), emptySet(), 16))
        // Bounded.
        repeat(RelatedShownMemo.MAX_ENTRIES) { RelatedShownMemo.filter(listOf(album("x$it", bunny)), page, emptySet(), 16) }
        assertNull(RelatedShownMemo.get(answer, page, emptySet(), 16))
    }

    @Test
    fun `review 4 - the foot's page waits for a burst only after a pass over real songs`() {
        // Every page first passes an empty list while it loads: its first real songs are walked at once.
        assertFalse(iad1tya.echo.music.ui.newui.footerPageSettles(0))
        assertTrue(iad1tya.echo.music.ui.newui.footerPageSettles(1))
        assertTrue(iad1tya.echo.music.ui.newui.footerPageSettles(1000))
    }

    @Test
    fun `1205 review 4 - pin - nothing is filtered on the main thread, and the memo is read first`() {
        val footer = main("ui/newui/AuraSuggestedFooter.kt")
        val remembered = footer.substringAfter("internal fun rememberRelatedForPage(").substringBefore("\n}\n")
        // The first frame only reads the memo; the only filtering is inside withContext(Dispatchers.Default).
        assertTrue(remembered.contains("var shown by remember { mutableStateOf(page?.let { RelatedShownMemo.get(related, it, excludeIds, max) }.orEmpty()) }"))
        assertFalse(remembered.contains("RelatedRelevance.footerItems("))
        assertEquals(1, Regex(Regex.escape("RelatedShownMemo.filter(")).findAll(remembered).count())
        assertTrue(remembered.contains("?: withContext(Dispatchers.Default) { RelatedShownMemo.filter(related, page, excludeIds, max) }"))
        assertFalse(footer.contains("SYNC_FILTER_MAX"))
        assertTrue(footer.contains("walked[0] = current.size"))
        // The page's set is never copied per call.
        val rules = main("utils/RelatedRelevance.kt")
        assertFalse(rules.contains("anchors.names + "))
        assertTrue(rules.contains("val found = anchors.namesIn(title) + near.namesIn(title)"))
    }

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path se movió: actualiza este test", f.isFile)
        return f.readText()
    }

    @Test
    fun `1205 - pin - the shelves go through the relevance rules and the album page writes no made-up About`() {
        val footer = main("ui/newui/AuraSuggestedFooter.kt")
        // Review 1: the page's seed and artists are worked out off the main thread, again only when the list's length or ends change.
        assertTrue(footer.contains("LaunchedEffect(songs.size, first, last) {"))
        // Row 1717 (owner 2026-12-20): the page and its style filter are worked out together, off the main thread.
        assertTrue(footer.contains("page = withContext(Dispatchers.Default) {\n            val pageSongs = current.map(asFooterSong)"))
        assertTrue(footer.contains("RelatedRelevance.footerPage(pageSongs) { item -> FootStyleFit.fits(profile, item) }"))
        assertTrue(footer.contains("?: withContext(Dispatchers.Default) { RelatedShownMemo.filter(related, page, excludeIds, max) }"))
        // Row 1717 (owner 2026-12-20): the songs of the page's most credited artists, not one song.
        assertTrue(footer.contains("val seeds = footerPage?.seeds.orEmpty()"))
        assertTrue(footer.contains("items = rememberRelatedForPage(online, footerPage, AuraFooterSuggestions.MAX_ITEMS, excludeIds),"))
        // One request per seed and session, as before (row 1082): the answer is kept whole, the page filters it.
        assertTrue(footer.contains("synchronized(bySeed) { bySeed[seedVideoId] = items }"))
        assertTrue(footer.contains("val answer = RelatedPageCache.related(seedVideoId) ?: return@withLock emptyList()"))
        // Review 2: at screen level, never inside the foot's list item (it would come back with no page on every re-entry).
        for (page in listOf("AuraAlbumScreen", "AuraExternalListScreen", "AuraCollectionScreens")) {
            val screen = main("ui/newui/$page.kt")
            assertTrue(page, screen.contains("    val footerPage = rememberFooterPage<"))
            assertTrue(page, screen.contains("footerPage = footerPage,"))
            assertFalse(page, screen.contains("footerPage = rememberFooterPage("))
        }
        // Review 1: YouTube Music's own related items of a list go through the same rules (phone and TV).
        for (page in listOf("AuraOnlinePlaylistScreen", "AuraLocalPlaylistScreen")) {
            val screen = main("ui/newui/$page.kt")
            assertTrue(page, screen.contains("val allRelatedItems by viewModel.relatedItems.collectAsState()"))
            assertTrue(page, screen.contains("val relatedItems = rememberRelatedForPage(allRelatedItems, footerPage)"))
            assertTrue(page, screen.contains("footerPage = footerPage,"))
            assertFalse(page, screen.contains("val relatedItems by viewModel.relatedItems.collectAsState()"))
        }
        val tv = main("ui/tv/TvCollectionScreens.kt")
        assertEquals(2, Regex(Regex.escape("val relatedItems = rememberRelatedForPage(allRelatedItems, rememberFooterPage(")).findAll(tv).count())
        assertFalse(tv.contains("val relatedItems by viewModel.relatedItems.collectAsState()"))
        // Review 1: the regular expressions are built once, not on every call.
        val rules = main("utils/RelatedRelevance.kt")
        assertEquals(3, Regex("""private val [A-Z_]+ = Regex\(""").findAll(rules).count())
        assertEquals(3, Regex("""Regex\(""").findAll(rules).count())
        // Review 2: the lead's short name counts alone; an artist with its own id is never split; Hangul recomposed.
        assertTrue(rules.contains("found.any { !weak(it) || it in anchors.lead } || found.size >= 2"))
        assertTrue(rules.contains("return Normalizer.normalize(kept, Normalizer.Form.NFC)"))
        val creator = main("viewmodels/ExternalListFooter.kt").substringAfter("private suspend fun loadCreatorLists() {").substringBefore("\n    }\n")
        assertTrue(creator.indexOf("RelatedRelevance.creatorIsListArtist(creator, loadedSongs.orEmpty())") in 0 until creator.indexOf("YouTube.artist(creator)"))
        val vm = main("viewmodels/AlbumViewModel.kt")
        assertTrue(vm.contains("releasesForYou.value = RelatedRelevance.ownArtistReleases(it.releasesForYou, it.album.artists)"))
        assertTrue(vm.contains("releasesForYou.value = RelatedRelevance.ownArtistReleases(cached.releasesForYou, cached.album.artists)"))
        assertFalse(vm.contains("releasesForYou.value = it.releasesForYou"))
        val album = main("ui/newui/AuraAlbumScreen.kt")
        assertFalse(album.contains("albumStaticDescription"))
        assertEquals(2, Regex(Regex.escape("val fetchedAbout = descriptionRuns?.takeIf { it.isNotEmpty() }?.joinToString(\"\") { it.text } ?: description"))
            .findAll(album).count())
        assertTrue(album.contains("if (!fetchedAbout.isNullOrBlank()) Column(Modifier.fillMaxWidth()) {"))
        assertTrue(album.contains("if (!wide && !fetchedAbout.isNullOrBlank()) AuraReleaseAboutTitle(stringResource(R.string.about_album))"))
        assertTrue(album.contains("if (!fetchedAbout.isNullOrBlank()) AuraDetailDescription("))
        assertFalse(main("ui/tv/TvCollectionScreens.kt").contains("albumStaticDescription"))
    }

    @Test
    fun `1205 review 1 - pin - Inicio's related shelves drop No me gusta and share one cached read per seed`() {
        val home = main("viewmodels/HomeViewModel.kt")
        assertFalse(home.contains("YouTube.related("))
        assertFalse(home.contains("YouTube.next("))
        assertEquals(4, Regex(Regex.escape("RelatedPageCache.related(")).findAll(home).count())
        val mixes = home.substringAfter("private suspend fun getDailyMixes() {").substringBefore("private suspend fun getQuickPicks() {")
        assertTrue(mixes.contains("val recommendations = page.songs.filterDisliked(dislikedNow).filterIsInstance<SongItem>()"))
        val picks = home.substringAfter("private suspend fun getQuickPicks() {").substringBefore("private suspend fun communityWanted()")
        assertTrue(picks.contains("val relatedSongs = database.quickPicks().first().filterVideoSongs(hideVideoSongs).withoutDisliked()"))
        assertTrue(picks.contains("val ytSimilar = ytSimilarSongs.withoutDisliked().rested(\"quickPicksSimilar\") { it.id }")) // row 1674: tired songs rest
        assertTrue(picks.contains("val combinedPool = (relatedSongs + forgotten + ytSimilar)"))
        assertTrue(picks.contains(".filterVideoSongs(hideVideoSongs)\n                        .withoutDisliked()\n                        .rested(\"quickPicksLastListen\") { it.id }\n                        .shuffled(Random(daySeed))")) // row 1674: tired songs rest
        // The player: one try per song and day, through the same cache.
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("if (!isOfflinePlayback && !database.hasRelatedSongs(mediaId) && RelatedLookupMemo.firstToday(mediaId)) {"))
        assertTrue(service.contains("val relatedPage = RelatedPageCache.related(mediaId)?.page ?: return"))
        // A cap on parallel related reads.
        val cache = main("utils/RelatedPageCache.kt")
        assertTrue(cache.contains("gate.withPermit { cached(seedId) ?: read()?.also { put(seedId, it) } }"))
        // Review 2: a wider cap (about 3 rounds for Inicio's ~13 reads, review 3), and one read per seed in flight.
        assertTrue(cache.contains("const val CONCURRENT = 6"))
        assertTrue(cache.contains("inFlight[seedId] ?: scope.async(start = CoroutineStart.LAZY) {"))
    }
}
