package iad1tya.echo.music.utils

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import iad1tya.echo.music.utils.RelatedRelevance.PageSong
import iad1tya.echo.music.viewmodels.ExternalListFooter
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1717 (owner 2026-12-20): «Pero veo que no son de acuerdo al contenido. Verifica eso al final de cada lista». He chose:
 * a style filter on everything a list's foot shows, the Spotify/Apple foot by the list's own content, the album's «Aparece en»
 * filtered, and, when nothing else is left, suggestions from the page's most credited artists («Canciones parecidas»).
 */
class ListFootContentGuardTest {
    private val bunny = Artist("Bad Bunny", "UCbunny")
    private val feid = Artist("Feid", "UCfeid")
    private val mora = Artist("Mora", "UCmora")

    private fun list(id: String, title: String, author: Artist? = null) =
        PlaylistItem(id = id, title = title, author = author, songCountText = null, thumbnail = null, playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null)
    private fun album(id: String, vararg by: Artist) = AlbumItem(browseId = id, playlistId = "OLAK$id", title = "Album $id", artists = by.toList(), thumbnail = "t")
    private fun song(id: String, vararg by: Artist) = SongItem(id = id, title = "s", artists = by.toList(), thumbnail = "t")

    @Test
    fun `1717 - the foot asks about the first song of each of the page's three most credited artists`() {
        val songs = listOf(
            PageSong("aaaaaaaaaa1", listOf(feid)),
            PageSong("bbbbbbbbbb2", listOf(bunny)),
            PageSong("cccccccccc3", listOf(bunny, mora)),
            PageSong("dddddddddd4", listOf(bunny)),
            PageSong("eeeeeeeeee5", listOf(mora)),
            PageSong("ffffffffff6", listOf(Artist("Other", "UCother"))),
        )
        // Bunny (3), Mora (2), Feid (1, first credited among the ones with 1): the first is the one seedOf asks about.
        assertEquals(listOf("bbbbbbbbbb2", "cccccccccc3", "aaaaaaaaaa1"), RelatedRelevance.seedsOf(songs))
        assertEquals(RelatedRelevance.seedOf(songs), RelatedRelevance.seedsOf(songs).first())
        // Two top artists on one song: the second takes its own next song, never the same one twice.
        val shared = listOf(PageSong("aaaaaaaaaa1", listOf(bunny, feid)), PageSong("bbbbbbbbbb2", listOf(bunny, feid)))
        assertEquals(listOf("aaaaaaaaaa1", "bbbbbbbbbb2"), RelatedRelevance.seedsOf(shared))
        // A device file is never asked about; no artist at all: the first song; nothing: no seed.
        assertEquals(listOf("aaaaaaaaaa1"), RelatedRelevance.seedsOf(listOf(PageSong("/sdcard/x.flac", listOf(bunny)), PageSong("aaaaaaaaaa1", listOf(feid)))))
        assertEquals(listOf("eeeeeeeeee5"), RelatedRelevance.seedsOf(listOf(PageSong("eeeeeeeeee5", emptyList()), PageSong("ffffffffff6", emptyList()))))
        assertTrue(RelatedRelevance.seedsOf(emptyList()).isEmpty())
        assertEquals(RelatedRelevance.SEEDS, 3)
        assertEquals(RelatedRelevance.seedsOf(songs), RelatedRelevance.footerPage(songs).seeds)
    }

    @Test
    fun `1717 - the seeds' answers are merged in turn, each item once`() {
        val a = listOf(list("PL1", "One"), album("x", bunny), list("PL3", "Three"))
        val b = listOf(list("PL1", "One"), list("PL2", "Two"))
        assertEquals(listOf("PL1", "x", "PL2", "PL3"), RelatedRelevance.mergeAnswers(listOf(a, b)).map { it.id })
        assertTrue(RelatedRelevance.mergeAnswers(emptyList()).isEmpty())
    }

    @Test
    fun `1717 - the page's style filter is applied to what the foot shows, after the artist rules`() {
        val page = RelatedRelevance.footerPage(listOf(PageSong("aaaaaaaaaa1", listOf(bunny)))) { item -> item.id != "MPdropped" && item.id != "PLnamed" }
        val answer = listOf(album("MPdropped", bunny), album("MPkept", bunny), list("PLnamed", "This Is Bad Bunny"), list("PLhits", "Éxitos de hoy"))
        // Review: a list that names the page's artist stays even when the style filter would drop it («This Is …» reads as English).
        assertEquals(listOf("MPkept", "PLnamed"), RelatedShownMemo.filter(answer, page, emptySet(), 16).map { it.id })
        // Without a filter, as before.
        assertEquals(listOf("MPdropped", "MPkept", "PLnamed"), RelatedRelevance.footerItems(answer, page.anchors, 16).map { it.id })
    }

    @Test
    fun `1717 - a list names a page's artist by its author or its title, never a generic one`() {
        val anchors = RelatedRelevance.anchorsOf(listOf(PageSong("aaaaaaaaaa1", listOf(feid)), PageSong("bbbbbbbbbb2", listOf(bunny))))
        assertTrue(RelatedRelevance.namesPageArtist(list("PL1", "Lo mejor", author = bunny), anchors))
        assertTrue(RelatedRelevance.namesPageArtist(list("PL2", "This Is Bad Bunny"), anchors))
        assertFalse(RelatedRelevance.namesPageArtist(list("PL3", "Éxitos de hoy"), anchors))
        assertFalse(RelatedRelevance.namesPageArtist(list("PL4", "Reggaeton Hits", author = Artist("YouTube Music", null)), anchors))
    }

    @Test
    fun `1717 - a Spotify or Apple list is about the artist it was opened from only when enough of its songs credit him`() {
        val other = Artist("Other", "UCother")
        val about = listOf(song("1", bunny), song("2", other), song("3", other))
        assertTrue(ExternalListFooter.listIsAboutArtist("UCbunny", about))
        // His library alias is the same channel.
        assertTrue(ExternalListFooter.listIsAboutArtist("MPLAUCbunny", about))
        val notAbout = listOf(song("1", bunny), song("2", other), song("3", other), song("4", other))
        assertFalse(ExternalListFooter.listIsAboutArtist("UCbunny", notAbout))
        assertFalse(ExternalListFooter.listIsAboutArtist("UCbunny", emptyList()))
        // A song credited by name only proves nothing.
        assertFalse(ExternalListFooter.listIsAboutArtist("UCbunny", listOf(song("1", Artist("Bad Bunny", null)))))
        assertEquals(0.3, ExternalListFooter.ABOUT_ARTIST_SHARE, 0.0)
        // Review: a library route (LA…) stands for the channels its page noted; with none known the list is not judged.
        assertTrue(ExternalListFooter.listIsAboutArtist("LAbunny", about, setOf("UCbunny")))
        assertFalse(ExternalListFooter.listIsAboutArtist("LAbunny", notAbout, setOf("UCbunny")))
        assertTrue(ExternalListFooter.listIsAboutArtist("LAbunny", notAbout))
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
    fun `1717 - pin - every foot goes through the page's style filter, and nothing more is read than before but the three seeds`() {
        val fit = main("reco/FootStyleFit.kt")
        // The existing filter: only positive evidence drops an item; too few songs or a page that says nothing judges nothing.
        assertTrue(fit.contains("if (profile == null) return true\n        val entry = entryOf(item) ?: return true"))
        assertTrue(fit.contains("if (songs.size < SuggestionFit.MIN_SONGS) return null"))
        assertTrue(fit.contains("SuggestionFit.profileOf(songs, GenreCache.snapshot(context), knowledge = SuggestionFit.storedKnowledge(context))"))
        assertFalse(fit.contains("YouTube.") || fit.contains("Timber") || fit.contains("AppLogger"))
        // The page's profile is read once per page, off the main thread (stored knowledge on IO).
        val footer = main("ui/newui/AuraSuggestedFooter.kt")
        assertTrue(footer.contains("val profile = withContext(Dispatchers.IO) { FootStyleFit.profileOf(context, pageSongs.map { FootStyleFit.entryOf(it) }) }"))
        assertTrue(footer.contains("RelatedRelevance.footerPage(pageSongs) { item -> FootStyleFit.fits(profile, item) }"))
        assertTrue(main("utils/RelatedPageCache.kt").contains("RelatedRelevance.footerItems(related.filterNot { it.id in excludeIds }, page.anchors, max, page.keep)"))
        // «Canciones parecidas»: three seeds, read through the shared session cache, under the same offline / data-saver gate.
        assertTrue(footer.contains("val fetch = withOnline && seeds.isNotEmpty() && !offline && !dataSaver"))
        assertTrue(footer.contains("withContext(Dispatchers.IO) { AuraFooterSuggestions.relatedOf(seeds) }"))
        // Review: each seed asked once per visit (a failure is not asked again in the same pass).
        assertTrue(footer.contains("val answer = RelatedPageCache.related(seed) ?: return@async"))
        assertTrue(footer.contains("val answers = seeds.map { cached(it).orEmpty() }"))
        assertTrue(footer.contains("if (seeds.all { cached(it) != null }) synchronized(bySeeds) { bySeeds[seeds] = merged }"))
        // «Seguir escuchando» (the user's own lists) is not judged.
        assertTrue(footer.contains(".sortedByDescending { it.playlist.lastUpdateTime }\n            .take(12)"))
    }

    @Test
    fun `1717 - pin - the Spotify and Apple foot follows the list's content and the album's Appears-on is filtered`() {
        val external = main("viewmodels/ExternalListFooter.kt")
        val load = external.substringAfter("private suspend fun loadLists(gen: Int) {").substringBefore("\n    }\n")
        assertTrue(load.indexOf("if (!listIsAboutArtist(id, songs, ArtistChannels.of(id))) {") in 0 until load.indexOf("ownListsOf(artist.lists, key)"))
        // Review: the artist's own lists stay whatever their titles say; a list's title never decides its language.
        assertTrue(load.contains("val own = ownListsOf(artist.lists, key)\n"))
        assertTrue(main("reco/FootStyleFit.kt").contains("SuggestionFit.fits(if (item is PlaylistItem) withoutLanguage(profile) else profile, entry)"))
        assertTrue(main("utils/RelatedRelevance.kt").contains("&& (item is PlaylistItem && namesPageArtist(item, anchors) || keep(item))"))
        // Review: worked out again for the whole list after the row 1716 snapshot.
        assertTrue(external.contains("listsJob?.cancel()\n            val gen = ++listsGen\n            listsJob = scope.launch(Dispatchers.IO) { loadLists(gen) }"))
        // Review 2: a YouTube Music list's author lists are read once (each new page would cancel the author's request), and a
        // cancelled pass that has not stopped yet writes nothing.
        assertTrue(external.contains("} else if (listsJob == null) {\n            listsJob = scope.launch(Dispatchers.IO) { loadLists(0) }"))
        assertTrue(external.contains("if (live && gen == listsGen) _state.update { it.copy(otherLists = into.toList()) }"))
        assertTrue(load.contains("if (gen != listsGen) return\n        val first ="))
        assertTrue(external.contains("if (!FootStyleFit.fits(profile, tile)) return"))
        // «Se incluye en» (other people's lists the artist appears in) is no longer the artist's own.
        val artist = main("viewmodels/ArtistViewModel.kt")
        assertTrue(artist.contains("combine(_thisIsTile, _artistExtras, _spotifyInfo) { thisIs, extras, info ->"))
        assertFalse(artist.contains("lists = listOfNotNull(thisIs) + includedIn"))
        val album = main("viewmodels/AlbumViewModel.kt")
        assertTrue(album.contains(".filter { playlist -> FootStyleFit.appearsOnKeeps(playlist, anchors, profile) }"))
        val fit = main("reco/FootStyleFit.kt")
        // Review: naming the album's artist is enough; the title's language never decides.
        assertTrue(fit.contains("if (RelatedRelevance.namesPageArtist(list, anchors)) return true"))
        assertTrue(fit.contains("return SuggestionFit.verdictOf(withoutLanguage(profile), entry) == StyleContinuity.Verdict.MATCH"))
    }
}
