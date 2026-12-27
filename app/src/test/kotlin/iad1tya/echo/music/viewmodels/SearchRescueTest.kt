package iad1tya.echo.music.viewmodels

import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.response.SearchResponse
import com.music.innertube.pages.SearchSummaryPage
import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Aura row 2307: a search YouTube Music does not answer shows what the suggestions name, not an error. */
class SearchRescueTest {
    private val titles = SearchRescue.Titles("Top", "Songs", "Albums", "Artists", "Playlists")
    private val artist = ArtistItem(id = "UC1", title = "A", thumbnail = "t", shuffleEndpoint = null, radioEndpoint = null)
    private val album = AlbumItem(browseId = "MP1", playlistId = "OL1", title = "Al", artists = emptyList(), year = null, thumbnail = "t")

    private fun song(id: String, video: Boolean = false) = SongItem(
        id = id,
        title = id,
        artists = listOf(Artist("A", "UC1")),
        thumbnail = "t",
        musicVideoType = if (video) "MUSIC_VIDEO_TYPE_OMV" else "MUSIC_VIDEO_TYPE_ATV",
    )

    @Test
    fun `a result without a cover does not lose the search`() {
        val row = """{"musicResponsiveListItemRenderer":{"flexColumns":[],"thumbnail":{"musicThumbnailRenderer":{"thumbnail":{}}}}}"""
        val answer = """{"contents":{"tabbedSearchResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[
            {"itemSectionRenderer":{"contents":[$row]}}]}}}}]}}}"""
        val read = Json { ignoreUnknownKeys = true; explicitNulls = false }.decodeFromString<SearchResponse>(answer)
        val renderer = read.contents!!.tabbedSearchResultsRenderer!!.tabs.first().tabRenderer.content!!.sectionListRenderer!!
            .contents!!.first().itemSectionRenderer!!.contents!!.first().musicResponsiveListItemRenderer!!
        assertNull(renderer.thumbnail!!.musicThumbnailRenderer!!.getThumbnailUrl())
    }

    @Test
    fun `the best match first, then a shelf of each kind, each result once`() {
        val shelves = SearchRescue.shelves(
            items = listOf(artist, song("s1")),
            fill = listOf(song("s2"), song("s1"), song("v1", video = true), album, artist),
            titles = titles,
        )
        assertEquals(listOf("Top", "Songs", "Albums", "Videos"), shelves.map { it.title })
        assertEquals(listOf(listOf("UC1"), listOf("s1", "s2"), listOf("MP1"), listOf("v1")), shelves.map { s -> s.items.map { it.id } })
        assertEquals(emptyList<Any>(), SearchRescue.shelves(emptyList(), listOf(album), titles))
    }

    @Test
    fun `a chip shows its own kind, and nothing of it is an error`() {
        val page = SearchSummaryPage(SearchRescue.shelves(listOf(song("s1")), listOf(song("v1", video = true), album), titles))
        fun ids(filter: YouTube.SearchFilter) = SearchRescue.only(page, filter)?.items?.map { it.id }
        assertEquals(listOf("s1"), ids(YouTube.SearchFilter.FILTER_SONG))
        assertEquals(listOf("v1"), ids(YouTube.SearchFilter.FILTER_VIDEO))
        assertEquals(listOf("MP1"), ids(YouTube.SearchFilter.FILTER_ALBUM))
        assertNull(ids(YouTube.SearchFilter.FILTER_ARTIST))
    }

    @Test
    fun `the results of the phone, the TV and the player fall back to it before failing`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        fun main(name: String) = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/$name.kt").readText()
        val results = main("OnlineSearchViewModel")
        val asked = results.indexOf("SearchRescue.summary(context, query)?.let { showSummary(it) }")
        assertTrue(asked in 0 until results.indexOf("if (summaryPage == null) hasFailed = true"))
        assertTrue(results.contains("SearchRescue.filtered(context, query, filter)"))
        // A chip that failed does not leave its error over results already there.
        assertTrue(results.substringAfter("filter.collect { filter ->").substringBefore("if (filter == null)").contains("hasFailed = false"))
        assertTrue(main("PlayerOnlineSearchViewModel").contains("SearchRescue.summary(context, q)"))
        assertTrue(main("SearchRescue").contains("found?.takeIf { it.summaries.isNotEmpty() } ?: page(context, query) ?: found"))
    }
}
