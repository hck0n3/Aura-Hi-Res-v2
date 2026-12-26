package iad1tya.echo.music.viewmodels

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ArtistPage
import com.music.innertube.pages.ArtistSection
import com.music.innertube.pages.SearchSummary
import com.music.innertube.pages.SearchSummaryPage
import iad1tya.echo.music.reco.SearchMemory
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2287 (owner 2026-12-26: «la misma predicción que tiene Aura de PC la quiero en todos… estoy hablando de sus
 * respuestas»). The searches are real ones of that day.
 */
class SearchPredictionTest {
    private fun song(id: String, artistId: String?, video: Boolean = false) = SongItem(
        id = id, title = id, artists = listOf(Artist(artistId.orEmpty(), artistId)), thumbnail = "",
        musicVideoType = if (video) "MUSIC_VIDEO_TYPE_OMV" else null,
    )
    private fun artist(id: String) = ArtistItem(id = id, title = id, thumbnail = null, shuffleEndpoint = null, radioEndpoint = null)
    private fun album(id: String, artistId: String? = null) =
        AlbumItem(browseId = id, playlistId = "p$id", title = id, artists = artistId?.let { listOf(Artist(it, it)) }, thumbnail = "")
    private fun playlist(id: String) = PlaylistItem(id, id, null, null, null, null, null, null)
    private fun ids(items: List<YTItem>) = items.map { it.id }

    private val barakPage = SearchPrediction.page(
        "Barak",
        ArtistPage(
            artist = artist("Barak"),
            sections = listOf(
                ArtistSection("Canciones", listOf(song("b1", "Barak"), song("b2", "Barak"), song("bv", "Barak", video = true), song("b3", "Barak")), null),
                ArtistSection("Álbumes", listOf(album("A1"), album("A2"), album("A3"), album("A4")), null),
                ArtistSection("Vídeos", listOf(song("v1", "Barak", video = true)), null),
                ArtistSection("Similares", listOf(artist("Redimi2"), artist("Miel"), artist("Averly")), null),
            ),
            description = null,
            subscriberCountText = null,
        ),
    ) { it }

    @Test
    fun `half a word brings the artist everyone means, not one called like the letters`() {
        val state = LiveSearchState(
            text = "bara", key = "bara",
            suggestions = LiveSuggestions("bara", listOf("barak"), listOf(artist("Barak"), song("baraja", "Chalino"), song("bien", "Barak"))),
            summary = SearchSummaryPage(listOf(SearchSummary("Top", listOf(artist("BARA"), song("x", "BARA"))))),
            summaryKey = "bara",
        )
        val alone = LiveSearchRules.view(state, hideVideos = false)
        assertEquals("Barak", alone.sections.top?.id)
        assertFalse(alone.provisional)
        assertEquals("only the artist's own songs under the card", listOf("bien"), ids(alone.sections.topSongs))
        assertEquals("the full search follows", listOf("baraja", "x"), ids(alone.sections.songs))
        assertEquals(listOf("BARA"), ids(alone.sections.artists))

        assertEquals("Barak", LiveSearchRules.pageArtist(state))
        val filled = LiveSearchRules.view(state.copy(page = barakPage), hideVideos = false)
        assertEquals(listOf("bien", "b1", "b2"), ids(filled.sections.topSongs))
        assertEquals("baraja", filled.sections.songs.first().id)
        assertEquals(listOf("A1", "A2", "A3"), ids(filled.sections.albums))
        assertTrue(ids(filled.sections.all()).let { it == it.distinct() })
    }

    @Test
    fun `the order is the PC's, suggested first and nothing suggested left out`() {
        val items = listOf(artist("Barak"), album("S"), song("s1", "Barak"), playlist("PL"))
        assertEquals(listOf("Barak", "s1", "b1", "b2", "b3", "S", "A1", "A2", "PL"), ids(SearchPrediction.stage(items, barakPage)))
        val many = listOf(artist("Hillsong Worship"), artist("UNITED"), artist("En Español"), artist("Young & Free"), playlist("Presenting"))
        assertEquals(ids(many), ids(SearchPrediction.stage(many, null)))
        assertEquals("another artist's page adds nothing", ids(many), ids(SearchPrediction.stage(many, barakPage)))
        assertEquals("similar artists when there are no lists", listOf("Redimi2", "Miel"), ids(SearchPrediction.stage(listOf(artist("Barak")), barakPage)).takeLast(2))
        assertTrue(SearchPrediction.stage(emptyList(), barakPage).isEmpty())
    }

    @Test
    fun `the page is the best match's, else of who it is by, else of an artist suggested`() {
        assertEquals("a", SearchPrediction.artistOf(listOf(artist("a"), artist("b"))))
        assertEquals("a", SearchPrediction.artistOf(listOf(song("s", "a"), artist("b"))))
        assertEquals("a", SearchPrediction.artistOf(listOf(album("s", "a"), artist("b"))))
        assertEquals("b", SearchPrediction.artistOf(listOf(playlist("p"), artist("b"))))
        assertNull(SearchPrediction.artistOf(listOf(song("s", null))))
        assertNull(SearchPrediction.artistOf(emptyList()))
    }

    @Test
    fun `a song by an artist he goes back to leads, and the page is that artist's`() {
        fun gracias(id: String, by: String) = song(id, by).copy(title = "Gracias")
        val habit = SearchMemory.Entry(artist = true, key = "marcos witt", text = "Marcos Witt", id = "Marcos Witt", thumbnail = null, score = 3.0, lastMs = 0L)
        val state = LiveSearchState(
            text = "graci", key = "graci", learned = SearchMemory.Learned(listOf(habit), 0L),
            suggestions = LiveSuggestions("graci", emptyList(), listOf(gracias("a", "Otro"), gracias("b", "Marcos Witt"))),
        )
        assertEquals("b", LiveSearchRules.view(state, hideVideos = false).sections.top?.id)
        assertEquals("Marcos Witt", LiveSearchRules.pageArtist(state))
    }

    @Test
    fun `the phone and the TV ask with the account and fill in from the artist's page`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        for (vm in listOf("LiveSearchViewModel", "OnlineSearchSuggestionViewModel")) {
            val source = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/$vm.kt").readText()
            assertTrue(vm, source.contains("asAccount = true"))
            // «No recomendar»: only the artist written whole stays, never a song with that title.
            assertTrue(vm, source.contains("!(it is ArtistItem && LiveSearchRules.key(it.title) == "))
            assertTrue(vm, source.contains("SearchPrediction.page(artistId, "))
        }
    }
}
