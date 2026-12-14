package iad1tya.echo.music.utils

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import iad1tya.echo.music.utils.RelatedRelevance.PageSong
import java.io.File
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
        val anchors = RelatedRelevance.anchorsOf(listOf(PageSong("aaaaaaaaaa1", listOf(queen, Artist("Abba", null), Artist("Love", null)))))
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
        // Cyrillic is a script with spaces: whole words, and a short one-word name is weak like a Latin one.
        val kino = RelatedRelevance.anchorsOf(listOf(PageSong("aaaaaaaaaa1", listOf(Artist("Кино", null)))))
        assertTrue(kino.mentionedIn("Группа Кино"))
        assertTrue(RelatedRelevance.footerItems(listOf(list("PLk", "Кино — лучшее")), kino, 16).isEmpty())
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
        assertTrue(footer.contains("page = withContext(Dispatchers.Default) { RelatedRelevance.footerPage(current.map(asFooterSong)) }"))
        assertTrue(footer.contains("else withContext(Dispatchers.Default) { RelatedRelevance.footerItems(related, page.anchors, max) }"))
        assertTrue(footer.contains("val seedSongId = footerPage?.seed"))
        assertTrue(footer.contains("remember(online, excludeIds) { online.filterNot { item -> item.id in excludeIds } },"))
        // One request per seed and session, as before (row 1082): the answer is kept whole, the page filters it.
        assertTrue(footer.contains("synchronized(bySeed) { bySeed[seedVideoId] = items }"))
        assertTrue(footer.contains("val answer = RelatedPageCache.related(seedVideoId) ?: return@withLock emptyList()"))
        for (page in listOf("AuraAlbumScreen", "AuraExternalListScreen", "AuraCollectionScreens")) {
            assertTrue(page, main("ui/newui/$page.kt").contains("footerPage = rememberFooterPage("))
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
        assertEquals(4, Regex("""private val [A-Z_]+ = Regex\(""").findAll(rules).count())
        assertEquals(4, Regex("""Regex\(""").findAll(rules).count())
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
        assertTrue(picks.contains("val ytSimilar = ytSimilarSongs.withoutDisliked()"))
        assertTrue(picks.contains("val combinedPool = (relatedSongs + forgotten + ytSimilar)"))
        assertTrue(picks.contains(".filterVideoSongs(hideVideoSongs)\n                        .withoutDisliked()\n                        .shuffled(Random(daySeed))"))
        // The player: one try per song and day, through the same cache.
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("if (!isOfflinePlayback && !database.hasRelatedSongs(mediaId) && RelatedLookupMemo.firstToday(mediaId)) {"))
        assertTrue(service.contains("val relatedPage = RelatedPageCache.related(mediaId)?.page ?: return"))
        // At most two related reads at a time.
        assertTrue(main("utils/RelatedPageCache.kt").contains("return gate.withPermit {"))
    }
}
