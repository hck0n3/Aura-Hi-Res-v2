package iad1tya.echo.music.reco

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import com.music.innertube.pages.SearchSummary
import com.music.innertube.pages.SearchSummaryPage
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.viewmodels.LiveSearchRules
import iad1tya.echo.music.viewmodels.LiveSearchState
import iad1tya.echo.music.viewmodels.LiveSuggestions
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2040 (owner 2026-12-22: «Que la búsqueda aprenda de mis búsquedas recientes en base al historial ya sea que lo borré yo
 * o no… yo suelo recurrir bastantes veces a los mismos artistas entonces para que la predicción de la búsqueda también mejore»).
 */
class SearchMemoryTest {
    private val now = 1_800_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun song(id: String, title: String, artist: String, artistId: String? = null) =
        SongItem(id = id, title = title, artists = listOf(Artist(artist, artistId)), thumbnail = "")

    private fun artist(id: String, name: String, photo: String? = null) =
        ArtistItem(id = id, title = name, thumbnail = photo, shuffleEndpoint = null, radioEndpoint = null)

    private fun opened(name: String, id: String?, times: Int, at: Long = now, photo: String? = null): SearchMemory.Entry {
        var e: SearchMemory.Entry? = null
        repeat(times) { e = SearchMemory.used(e, artist = true, name, id, photo, at) }
        return e!!
    }

    private fun searched(text: String, times: Int, at: Long = now): SearchMemory.Entry {
        var e: SearchMemory.Entry? = null
        repeat(times) { e = SearchMemory.used(e, artist = false, text, null, null, at) }
        return e!!
    }

    private fun openedItem(item: YTItem, times: Int = 1, at: Long = now): SearchMemory.Entry {
        var e: SearchMemory.Entry? = null
        repeat(times) { e = SearchMemory.usedItem(e, item, at) }
        return e!!
    }

    private fun learned(vararg e: SearchMemory.Entry) = SearchMemory.Learned(e.toList(), now)

    @Test
    fun `the artists he opens and the searches he repeats are predicted from the first letter, the most used first`() {
        val l = learned(opened("Barak", "UCk", 1), opened("Bad Bunny", "UCb", 4), searched("banda ms mix", 2), opened("Queen", "UCq", 9))
        assertEquals(listOf("Bad Bunny", "banda ms mix", "Barak"), SearchMemory.predictions("b", l).map { it.text })
        assertEquals(listOf("Bad Bunny"), SearchMemory.predictions("BÁD ", l).map { it.text })
        assertEquals("another word of the name, from three letters", listOf("Bad Bunny"), SearchMemory.predictions("bun", l).map { it.text })
        assertTrue(SearchMemory.predictions("bu", l).isEmpty())
        assertTrue("never what is already typed", SearchMemory.predictions("bad bunny", l).isEmpty())
        assertTrue(SearchMemory.predictions("", l).isEmpty())
    }

    @Test
    fun `one search is enough to suggest it, unless it is a typo of something else he uses`() {
        assertEquals(listOf("musica para orar"), SearchMemory.predictions("mus", learned(searched("musica para orar", 1))).map { it.text })
        assertEquals("the artist he then opened", listOf("Bad Bunny"),
            SearchMemory.predictions("bad", learned(searched("bad buny", 1), opened("Bad Bunny", "UCb", 1))).map { it.text })
        assertEquals("the search he repeats", listOf("bad bunny"),
            SearchMemory.predictions("bad", learned(searched("bad buny", 1), searched("bad bunny", 2))).map { it.text })
        assertEquals("searched twice it is no slip", 2,
            SearchMemory.predictions("bad", learned(searched("bad buny", 2), opened("Bad Bunny", "UCb", 1))).size)
        assertEquals("two searches that look alike, once each, are two searches", listOf("salsa 90s", "salsa 80s"),
            SearchMemory.predictions("sal", learned(searched("salsa 80s", 1, at = now - 5 * day), searched("salsa 90s", 1))).map { it.text })
        val old = now - 300 * day
        assertEquals("what has faded hides nothing", listOf("salsa 90s"),
            SearchMemory.predictions("sal", learned(searched("salsa 90s", 1), opened("Salsa 80s", "UCs", 1, at = old), openedItem(song("s", "Salsa 80s", "X"), at = old))).map { it.text })
        assertTrue("once, long ago, it is gone", SearchMemory.predictions("mus", learned(searched("musica para orar", 1, at = now - 100 * day))).isEmpty())
    }

    @Test
    fun `a song opened once from the search is on top the next time he starts typing it`() {
        val ven = song("ven00000001", "Ven Ante Su Trono", "Barak", "UCk")
        val l = learned(openedItem(ven))
        val youtube = listOf<List<YTItem>>(listOf(song("x", "Vengo", "Y", "UCy")))
        assertEquals(listOf("ven00000001", "x"), SearchMemory.promote("ven", youtube, l)!!.flatten().map { it.id })
        assertEquals("before any answer", "ven00000001", SearchMemory.promote("ve", null, l)!!.flatten().first().id)
        assertEquals("with its artist", "ven00000001", SearchMemory.promote("barak ven", youtube, l)!!.flatten().first().id)
        assertEquals("the artist's name alone is not the song", youtube, SearchMemory.promote("barak", youtube, l))
        assertEquals("a word inside the title needs a habit", youtube, SearchMemory.promote("trono", youtube, l))
        assertEquals("ven00000001", SearchMemory.promote("trono", youtube, learned(openedItem(ven, 2)))!!.flatten().first().id)
        val exact = listOf<List<YTItem>>(listOf(song("x", "Ven", "Y", "UCy")))
        assertEquals("an exact answer keeps the top", exact, SearchMemory.promote("ven", exact, l))
        assertEquals("the suggestion says whose it is", listOf("Ven Ante Su Trono Barak"), SearchMemory.predictions("v", l).map { it.text })
        val titled = openedItem(song("ven00000002", "Barak - Ven (Video Oficial)", "Barak", "UCk"))
        assertEquals("nor twice", listOf("Barak - Ven (Video Oficial)"), SearchMemory.predictions("bar", learned(titled)).map { it.text })
        val queen = listOf<List<YTItem>>(listOf(artist("UCq", "Queen")))
        assertEquals("a song called like an artist does not replace the artist", queen,
            SearchMemory.promote("queen", queen, learned(openedItem(song("q", "Queen", "Z", "UCz"), 5))))
        assertTrue("faded", SearchMemory.promote("ven", null, learned(openedItem(ven, at = now - 100 * day))) == null)
    }

    @Test
    fun `what he opened goes first in each list, also when the search names its artist`() {
        val items = listOf(song("1", "Shekinah", "Barak", "UCk"), song("2", "Santo", "Barak", "UCk"), song("3", "Libre Soy", "Barak", "UCk"))
        val l = learned(openedItem(items[2], 2), openedItem(items[1]), openedItem(song("9", "Otra", "Z")))
        assertEquals(listOf("3", "2", "1"), SearchMemory.lift("barak", items, l).map { it.id })
        assertEquals("only what contains every typed word", items, SearchMemory.lift("shekinah", items, l))
        val exact = listOf(song("a", "Hola", "X"), song("b", "Hola Mundo", "Y"))
        assertEquals("an exact title already ahead stays", exact, SearchMemory.lift("hola", exact, learned(openedItem(exact[1]))))
        val page = SearchSummaryPage(listOf(SearchSummary("Top", items), SearchSummary("Songs", items)))
        assertEquals(listOf(listOf("1", "2", "3"), listOf("3", "2", "1")), SearchMemory.lift("barak", page, l).summaries.map { s -> s.items.map { it.id } })
    }

    @Test
    fun `an opened result comes back the same, without tokens, and the disliked ones never`() {
        val full = song("ven00000001", "Ven", "Barak", "UCk").copy(libraryAddToken = "token", duration = 200)
        val e = openedItem(full, 2)
        assertFalse(SearchMemory.encode(e).contains("token"))
        assertEquals(e, SearchMemory.decode("i:ven00000001", SearchMemory.encode(e)))
        val album = openedItem(AlbumItem(browseId = "MPREb", playlistId = "OLAK", title = "Venid", artists = listOf(Artist("Q", "UCq")), thumbnail = "t"))
        assertEquals(album, SearchMemory.decode("i:MPREb", SearchMemory.encode(album)))
        val list = openedItem(PlaylistItem("PL1", "Ventanas", null, null, "t", WatchEndpoint(playlistId = "PL1", params = "x"), null, null))
        assertEquals(list, SearchMemory.decode("i:PL1", SearchMemory.encode(list)))
        assertNull(SearchMemory.decode("i:x", "nope"))
        assertNull("an artist has its own entry", SearchMemory.usedItem(null, artist("UC", "Ven"), now))
        val l = learned(e, album, list)
        fun left(d: DislikeStore.Disliked) = l.without(d, emptySet()).entries.map { it.text }
        assertEquals(listOf("Venid", "Ventanas"), left(DislikeStore.Disliked(songs = setOf("ven00000001"))))
        assertEquals(listOf("Venid", "Ventanas"), left(DislikeStore.Disliked(artists = setOf("UCk"))))
        assertEquals(listOf("Ven", "Ventanas"), left(DislikeStore.Disliked(albums = setOf("MPREb"))))
        assertEquals(listOf("Ven", "Venid"), left(DislikeStore.Disliked(playlists = setOf("PL1"))))
        assertEquals("the list still plays from its card", "PL1", (list.opened as PlaylistItem).playEndpoint?.playlistId)
        val podcast = openedItem(PlaylistItem("MPSP1", "Ventana al mundo", null, null, "t", null, null, null))
        assertNull("a podcast show has no play button", (podcast.opened as PlaylistItem).playEndpoint)
        assertEquals(podcast, SearchMemory.decode("i:MPSP1", SearchMemory.encode(podcast)))
        val video = openedItem(full.copy(musicVideoType = "MUSIC_VIDEO_TYPE_OMV"))
        assertTrue("«Ocultar vídeos»", learned(video).withoutVideos().entries.isEmpty())
        assertEquals(l, l.withoutVideos())
    }

    @Test
    fun `a suggestion keeps its chip although a result further down has the same name`() {
        val l = learned(opened("Bad Bunny", "UCb", 3), opened("Bad Omens", "UCo", 1))
        val answer = SearchSummaryPage(listOf(SearchSummary("Top", listOf(artist("UCb", "Bad Bunny"), artist("UCz", "Badflower"), artist("UCo", "Bad Omens")))))
        val state = LiveSearchState(
            text = "bad", key = "bad", learned = l, summary = answer, summaryKey = "bad",
            suggestions = LiveSuggestions("bad", listOf("badflower"), emptyList()),
        )
        assertEquals("his first; row 2287: YouTube's too", listOf("Bad Omens", "badflower"), LiveSearchRules.view(state, hideVideos = false).chips)
        val album = AlbumItem(browseId = "MP", playlistId = "p", title = "Un Verano Sin Ti", artists = listOf(Artist("Bad Bunny", "UCb")), thumbnail = "")
        val top = LiveSearchRules.view(LiveSearchState(text = "un ver", key = "un ver", learned = learned(openedItem(album))), hideVideos = false)
        assertEquals("MP", top.sections.top?.id)
        assertTrue("the one on top is not repeated", top.chips.isEmpty())
    }

    @Test
    fun `an artist searched and opened is one suggestion, with the artist's photo`() {
        val l = learned(searched("bad bunny", 3), opened("Bad Bunny", "UCb", 1, photo = "http://p"))
        assertEquals(listOf("Bad Bunny"), SearchMemory.predictions("bad", l).map { it.text })
        assertEquals("http://p", SearchMemory.art("bad", l)["Bad Bunny"]?.thumbnail)
    }

    @Test
    fun `what he stops looking for fades`() {
        val e = opened("Bad Bunny", "UCb", 2, at = now - SearchMemory.HALF_LIFE_MS)
        assertEquals(1.0, e.scoreAt(now), 1e-9)
        assertTrue("no longer a habit", learned(e).habitArtists.isEmpty())
        assertEquals("still suggested", 1, SearchMemory.predictions("bad", learned(e)).size)
        assertTrue(SearchMemory.predictions("bad", learned(opened("Bad Bunny", "UCb", 1, at = now - 200 * day))).isEmpty())
    }

    @Test
    fun `his predictions come before YouTube's, then the ones naming his artists, none twice`() {
        val l = learned(opened("Bad Bunny", "UCb", 3))
        assertEquals(
            listOf("Bad Bunny", "bad bunny dakiti", "bad guy", "bad romance"),
            SearchMemory.suggestions("bad", listOf("bad guy", "bad bunny", "bad bunny dakiti", "bad romance"), l),
        )
        val remote = listOf("bad guy", "bad bunny")
        assertEquals("nothing learned, nothing moves", remote, SearchMemory.suggestions("bad", remote, SearchMemory.Learned.EMPTY))
    }

    @Test
    fun `his artist is the top result while typing the name, even when YouTube did not answer it`() {
        val l = learned(opened("Bad Bunny", "UCb", 2))
        val card = artist("UCb", "Bad Bunny", "card")
        val withCard = SearchMemory.promote("bad", listOf(listOf(song("s", "Bad Guy", "Billie")), listOf(card)), l)!!
        assertEquals("YouTube's own card", card, withCard.flatten().first())
        assertEquals(1, withCard.flatten().count { it.id == "UCb" })
        assertEquals("UCb", SearchMemory.promote("bad", listOf(listOf(song("s", "Bad Guy", "Billie"))), l)!!.flatten().first().id)
        assertEquals("before any answer", "UCb", SearchMemory.promote("bad", null, l)!!.flatten().first().id)
        assertNull("one letter has no results", SearchMemory.promote("b", null, l))
        // Row 2221: opened once lately is enough at the start of the name, not inside it, nor months later.
        assertEquals("UCb", SearchMemory.promote("bad", null, learned(opened("Bad Bunny", "UCb", 1)))!!.flatten().first().id)
        assertNull(SearchMemory.promote("bunny", null, learned(opened("Bad Bunny", "UCb", 1))))
        assertNull(SearchMemory.promote("bad", null, learned(opened("Bad Bunny", "UCb", 1, at = now - 100 * day))))
    }

    @Test
    fun `an exact answer keeps the top`() {
        val l = learned(opened("Bad Bunny", "UCb", 5))
        val exact = listOf<List<YTItem>>(listOf(song("s", "Bad", "Michael Jackson")))
        assertEquals(exact, SearchMemory.promote("bad", exact, l))
        val exactArtist = listOf(listOf(song("s", "x", "y"), artist("UCz", "Bad")))
        assertEquals(exactArtist, SearchMemory.promote("bad", exactArtist, l))
    }

    @Test
    fun `the results by his artists go first, only the ones that match what was typed`() {
        val l = learned(opened("Karol G", "UCg", 2))
        val items = listOf(
            song("1", "Provenza Remix", "Other", "UC1"), song("2", "Something", "Karol G", "UCg"), song("3", "Provenza", "Karol G", "UCg"),
        )
        assertEquals(listOf("3", "1", "2"), SearchMemory.lift("provenza", items, l).map { it.id })
        assertEquals("a namesake is another artist", listOf("a", "b"),
            SearchMemory.lift("hola", listOf(song("a", "Hola", "Z", "UCz"), song("b", "Hola", "Karol G", "UCother")), l).map { it.id })
    }

    @Test
    fun `a search that names an artist is left as YouTube answers it`() {
        val l = learned(opened("Karol G", "UCg", 5))
        val items = listOf(song("1", "Hello", "Adele", "UCa"), song("2", "Hello Adele", "Karol G", "UCg"))
        assertEquals(items, SearchMemory.lift("hello adele", items, l))
    }

    @Test
    fun `the full results keep YouTube's top shelf and lose nothing`() {
        val l = learned(opened("Karol G", "UCg", 2))
        val page = SearchSummaryPage(
            listOf(
                SearchSummary("Top", listOf(song("t", "Hola", "X", "UCx"), song("t2", "Hola", "Karol G", "UCg"))),
                SearchSummary("Songs", listOf(song("1", "Hola", "Y", "UCy"), song("2", "Hola", "Karol G", "UCg"))),
                SearchSummary("Albums", listOf(AlbumItem(browseId = "MP", playlistId = "p", title = "Hola", artists = null, thumbnail = ""))),
            ),
        )
        val out = SearchMemory.lift("hola", page, l)
        assertEquals(listOf("t", "t2"), out.summaries[0].items.map { it.id })
        assertEquals(listOf("2", "1"), out.summaries[1].items.map { it.id })
        assertEquals(page.summaries.map { it.items.toSet() }, out.summaries.map { it.items.toSet() })
        assertEquals(page, SearchMemory.lift("hola", page, SearchMemory.Learned.EMPTY))
    }

    @Test
    fun `an artist in No recomendar is neither suggested nor put first`() {
        val l = learned(opened("Bad Bunny", "UCb", 5), searched("bad bunny mix", 5), opened("Bad Omens", "UCo", 2))
        val clean = l.without(DislikeStore.Disliked(artists = setOf("UCb")), setOf("bad bunny"))
        assertEquals(listOf("Bad Omens"), SearchMemory.predictions("bad", clean).map { it.text })
        val unknownToLibrary = l.without(DislikeStore.Disliked(artists = setOf("UCb")), emptySet())
        assertEquals(listOf("Bad Omens"), SearchMemory.predictions("bad", unknownToLibrary).map { it.text })
    }

    @Test
    fun `the live view shows it all together`() {
        val l = learned(opened("Bad Bunny", "UCb", 2), opened("Barak", "UCk", 1))
        val state = LiveSearchState(text = "ba", key = "ba", loading = true, learned = l)
        val before = LiveSearchRules.view(state, hideVideos = false)
        assertEquals("UCb", before.sections.top?.id)
        assertEquals("the one on top is not repeated as a chip", listOf("Barak"), before.chips)
        val after = LiveSearchRules.view(
            state.copy(
                suggestions = LiveSuggestions("ba", listOf("bachata"), emptyList()),
                summary = SearchSummaryPage(listOf(SearchSummary("Top", listOf(song("s", "Bailando", "E", "UCe"), song("b", "Baile", "Bad Bunny", "UCb"))))),
                summaryKey = "ba",
                loading = false,
            ),
            hideVideos = false,
        )
        assertEquals("UCb", after.sections.top?.id)
        assertEquals("only the artist's own songs under the card", listOf("b"), after.sections.topSongs.map { it.id })
        assertEquals(listOf("s"), after.sections.songs.map { it.id })
        assertEquals(listOf("Barak", "bachata"), after.chips)
    }

    @Test
    fun `what is stored comes back the same and garbage is dropped`() {
        val e = opened("Beyoncé", "UCy", 3, photo = "http://p")
        assertEquals(e, SearchMemory.decode("a:beyonce", SearchMemory.encode(e)))
        val q = searched("rock 80s", 2)
        assertEquals(q, SearchMemory.decode("q:rock 80s", SearchMemory.encode(q)))
        assertNull(SearchMemory.decode("a:x", "nope"))
        assertNull(SearchMemory.decode("seeded", "true"))
        assertEquals("a song by him keeps it", "http://p", SearchMemory.used(e, true, "Beyoncé", null, null, now).thumbnail)
    }

    @Test
    fun `a namesake is another artist, and one without a channel is the one he opens most`() {
        val his = opened("Nico", "UC1", 6)
        val other = opened("Nico", "UC2", 1)
        val entries = listOf(other, his)
        assertEquals(his, SearchMemory.artistEntry(entries, "nico", "UC1", now))
        assertNull("a third one starts from nothing", SearchMemory.artistEntry(entries, "nico", "UC3", now))
        assertEquals(his, SearchMemory.artistEntry(entries, "nico", null, now))
        val noChannel = opened("Nico", null, 2)
        assertEquals("its channel, once known", noChannel, SearchMemory.artistEntry(listOf(noChannel), "nico", "UC1", now))
        assertEquals("UC1", SearchMemory.art("nic", learned(other, opened("Nico", "UC1", 6, photo = "http://p")))["Nico"]?.id)
        assertEquals(his, SearchMemory.decode("a:nico\u001FUC1", SearchMemory.encode(his)))
    }

    @Test
    fun `it is bounded, the least used out first`() {
        val many = (1..SearchMemory.MAX_PER_KIND + 1).map { opened("a$it", "UC$it", if (it == 7) 1 else 2, at = now - 1000 + it) }
        assertEquals(listOf("a7"), SearchMemory.evicted(many, now).map { it.text })
        assertTrue(SearchMemory.evicted(many.drop(1), now).isEmpty())
    }

    @Test
    fun `a new entry survives when the memory is full, and the next new ones do not push it out`() {
        var all = (1..SearchMemory.MAX_PER_KIND).map { searched("old $it", 2, at = now - 100_000 + it) }
        repeat(20) { i ->
            val at = now + i
            all = all + searched("new $i", 1, at = at)
            all = all - SearchMemory.evicted(all, at).toSet()
        }
        assertEquals(SearchMemory.MAX_PER_KIND, all.size)
        assertEquals(20, all.count { it.text.startsWith("new") })
        val seeds = SearchMemory.seeds((1..1000).map { "query $it" }, now)
        assertTrue("the history leaves room", seeds.size < SearchMemory.MAX_PER_KIND)
    }

    @Test
    fun `a result titled exactly as typed stays ahead of his others`() {
        val l = learned(opened("Karol G", "UCg", 2))
        val exact = song("1", "Provenza", "Other", "UC1")
        val his = song("2", "Provenza Live", "Karol G", "UCg")
        assertEquals(listOf("1", "2"), SearchMemory.lift("provenza", listOf(exact, his), l).map { it.id })
        val hisExact = song("3", "Provenza", "Karol G", "UCg")
        assertEquals(listOf("3", "1", "2"), SearchMemory.lift("provenza", listOf(exact, his, hisExact), l).map { it.id })
        // An exact title YouTube put after his is not pulled to the front.
        val x = song("x", "Provenza Remix", "X", "UCx")
        val y = song("y", "Provenza Cover", "Y", "UCy")
        assertEquals(listOf("2", "x", "y", "1"), SearchMemory.lift("provenza", listOf(his, x, y, exact), l).map { it.id })
        assertEquals("one YouTube put before his stays ahead of it", listOf("1", "2", "x", "y"), SearchMemory.lift("provenza", listOf(x, exact, his, y), l).map { it.id })
    }

    @Test
    fun `the history it starts from survives being cleared, links are left out`() {
        val seeds = SearchMemory.seeds(listOf("Bad Bunny", "bad  bunny", "https://music.youtube.com/watch?v=dQw4w9WgXcQ", "queen"), now)
        assertEquals(listOf("Bad Bunny", "queen"), seeds.map { it.text })
        assertEquals("the newest first", listOf("queen"), SearchMemory.predictions("qu", learned(*seeds.toTypedArray())).map { it.text })
        assertTrue(seeds[0].lastMs > seeds[1].lastMs)
    }

    // ── Wiring ───────────────────────────────────────────────────────────────────────────────────────────────────────────

    private val mainDir = File(
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile },
        "app/src/main/kotlin/com/music/echo",
    )

    private fun main(path: String) = File(mainDir, path).also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `clearing the visible history never clears what was learned, only its own option does`() {
        val callers = mainDir.walkTopDown().filter { it.extension == "kt" && it.readText().contains("SearchMemory.clear(") }.map { it.name }.toList()
        assertEquals(listOf("PrivacySettings.kt"), callers)
        val privacy = main("ui/screens/settings/PrivacySettings.kt")
        val history = privacy.substringAfter("ActionId.SETPRIV_CLEAR_SEARCH_CONFIRM").substringBefore("Text(text")
        assertTrue(history.contains("clearSearchHistory()"))
        assertFalse(history.contains("SearchMemory"))
        assertTrue(privacy.substringAfter("ActionId.SETPRIV_FORGET_SEARCH_CONFIRM").substringBefore("Text(text").contains("SearchMemory.clear(context)"))
        // Cleared, it does not read the visible history again.
        assertTrue(main("reco/SearchMemory.kt").contains("writer.launch { runCatching { synchronized(lock) { prefs(app).edit().clear().putBoolean(SEEDED, true).apply() } } }"))
        assertTrue(main("viewmodels/MyTasteViewModel.kt").contains("SearchMemory.forgetArtist(context, row.name)"))
    }

    @Test
    fun `every place a search is saved also teaches, and paused nothing is learned`() {
        for (f in mainDir.walkTopDown().filter { it.extension == "kt" }) {
            val text = f.readText()
            if (text.contains("insert(SearchHistory(")) assertTrue(f.name, text.contains("SearchMemory.searched("))
        }
        val memory = main("reco/SearchMemory.kt")
        assertTrue(memory.substringAfter("private fun record(").substringBefore("writer.launch").contains("if (paused(app)) return"))
        assertTrue(memory.contains("getNonBlocking(PauseSearchHistoryKey, false)"))
        // Pausing or resuming the song that plays is not going back to its artist.
        assertEquals(2, Regex("if \\(item\\.id == playingId\\) return").findAll(memory).count())
        // Row 2221: the result itself is learned, from YouTube and from the library, before its artist.
        assertEquals(2, Regex("openedItem\\(context, i").findAll(memory.substringAfter("fun opened(").substringBefore("fun openedArtist(")).count())
        for (vm in listOf("LiveSearchViewModel", "OnlineSearchSuggestionViewModel")) {
            assertTrue("$vm leaves out hidden videos", main("viewmodels/$vm.kt").contains("names, hideVideos = "))
        }
        assertFalse("never logged", memory.contains("Timber") || memory.contains("AppLogger"))
    }

    @Test
    fun `every search surface teaches what is opened and reads what was learned`() {
        for (ui in listOf("AuraLiveSearch", "AuraSearchSuggestions", "AuraSearchResultScreen", "AuraPlayerQuickSearch", "AuraOfflineSearch")) {
            assertTrue(ui, main("ui/newui/$ui.kt").contains("SearchMemory.opened("))
        }
        assertTrue(main("ui/tv/TvSearchScreens.kt").contains("SearchMemory.opened("))
        for (vm in listOf("LiveSearchViewModel", "OnlineSearchSuggestionViewModel", "OnlineSearchViewModel", "PlayerOnlineSearchViewModel")) {
            val text = main("viewmodels/$vm.kt")
            assertTrue("$vm reads", text.contains("SearchMemory.learned(context"))
            assertTrue("$vm orders", text.contains("SearchMemory.lift("))
        }
        assertTrue(main("ui/screens/settings/PrivacySettings.kt").contains("LaunchedEffect(Unit) { iad1tya.echo.music.reco.SearchMemory.seedOnce(context, database) }"))
        for (vm in listOf("LiveSearchViewModel", "OnlineSearchSuggestionViewModel")) {
            assertTrue(vm, main("viewmodels/$vm.kt").contains("SearchMemory.seedOnce(context, database)"))
        }
    }
}
