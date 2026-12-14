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
        assertEquals(listOf("PLthisis", "PLmora", "PLauthor", "own", "similar", "UCmora"), shown)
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
        assertTrue(footer.contains("val seedSongId = remember(pageSongs) { RelatedRelevance.seedOf(pageSongs) }"))
        assertTrue(footer.contains("AuraFooterSuggestions.shown(online.filterNot { it.id in excludeIds }, anchors)"))
        assertTrue(footer.contains("RelatedRelevance.footerItems(related, anchors, MAX_ITEMS)"))
        // One request per seed and session, as before (row 1082): the answer is kept whole, the page filters it.
        assertTrue(footer.contains("synchronized(bySeed) { bySeed[seedVideoId] = items }"))
        for (page in listOf("AuraAlbumScreen", "AuraOnlinePlaylistScreen", "AuraExternalListScreen", "AuraCollectionScreens", "AuraLocalPlaylistScreen")) {
            val screen = main("ui/newui/$page.kt")
            assertTrue(page, screen.contains("pageSongs = remember("))
            assertFalse(page, screen.contains("seedSongId = "))
        }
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
}
