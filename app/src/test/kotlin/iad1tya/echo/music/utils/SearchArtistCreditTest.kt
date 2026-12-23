package iad1tya.echo.music.utils

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.MusicCardShelfRenderer
import com.music.innertube.models.MusicResponsiveListItemRenderer
import com.music.innertube.models.SongItem
import com.music.innertube.models.isDurationText
import com.music.innertube.pages.SearchPage
import com.music.innertube.pages.SearchSuggestionPage
import com.music.innertube.pages.SearchSummaryPage
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 2005 (owner 2026-12-22, «Everybody Needs A Little Help» by David Meece with «3:45» where the artist goes): the artist of a
 * search result is never its length, with or without the type at the start of the line. The typed lines are what YouTube Music
 * answered on 2026-12-22 (hl=es); the ones without a type are the layout that puts the length in the artist's old place.
 */
class SearchArtistCreditTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    private val meece = "David Meece" to "UC0zIvLQdugx0LxZxdHgNOlw"
    private val album = "Everybody Needs A Little Help" to "MPREb_gnC7o3Ayc9M"
    private fun plain(text: String) = text to null

    private fun runs(parts: List<List<Pair<String, String?>>>): String {
        val all = parts.flatMapIndexed { index, part -> if (index == 0) part else listOf(plain(" • ")) + part }
        return all.joinToString(",", "[", "]") { (text, id) ->
            val link = id?.let { ""","navigationEndpoint":{"browseEndpoint":{"browseId":"$it"}}""" }.orEmpty()
            """{"text":"$text"$link}"""
        }
    }

    private fun card(vararg parts: List<Pair<String, String?>>): SongItem {
        val renderer: MusicCardShelfRenderer = json.decodeFromString(
            """{"title":{"runs":[{"text":"Song"}]},"subtitle":{"runs":${runs(parts.toList())}},
            "thumbnail":{},"buttons":[],"onTap":{"watchEndpoint":{"videoId":"hzU0tfSu_sg"}}}""",
        )
        return SearchSummaryPage.fromMusicCardShelfRenderer(renderer) as SongItem
    }

    private fun row(vararg columns: List<List<Pair<String, String?>>>): MusicResponsiveListItemRenderer {
        val flex = (listOf(listOf(listOf(plain("Song")))) + columns.toList()).joinToString(",") {
            """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":${runs(it)}}}}"""
        }
        return json.decodeFromString(
            """{"flexColumns":[$flex],"playlistItemData":{"videoId":"hzU0tfSu_sg"},
            "thumbnail":{"musicThumbnailRenderer":{"thumbnail":{"thumbnails":[{"url":"https://lh3.googleusercontent.com/x=w60-h60"}]}}}}""",
        )
    }

    private fun summary(vararg columns: List<List<Pair<String, String?>>>) =
        SearchSummaryPage.fromMusicResponsiveListItemRenderer(row(*columns)) as SongItem

    private fun SongItem.names() = artists.map { it.name }

    @Test
    fun `the top result names its artist with and without the type`() {
        val typed = card(listOf(plain("Canción")), listOf(meece), listOf(plain("3:45")))
        assertEquals(listOf("David Meece"), typed.names())
        assertEquals(225, typed.duration)
        val untyped = card(listOf(meece), listOf(plain("3:45")))
        assertEquals(listOf("David Meece"), untyped.names())
        assertEquals(meece.second, untyped.artists.single().id)
        assertEquals(225, untyped.duration)
        val withAlbum = card(listOf(meece), listOf(album), listOf(plain("3:45")))
        assertEquals(listOf("David Meece"), withAlbum.names())
        assertEquals(album.second, withAlbum.album?.id)
    }

    // Row 2191: every card of this test brought its artist, and the owner's phone got none: Marcos Witt's queue followed nobody.
    @Test
    fun `a top result sent with its type and its length alone has no artist, never its type`() {
        listOf("Canción", "Song", "Música", "Vídeo", "Video", "曲").forEach { type ->
            assertEquals(type, emptyList<String>(), card(listOf(plain(type)), listOf(plain("4:42"))).names())
        }
        assertEquals(listOf("Marcos Witt"), card(listOf(plain("Canción")), listOf(plain("Marcos Witt")), listOf(plain("4:42"))).names())
    }

    @Test
    fun `the page asks for the songs without an artist and fills only those`() {
        val nameless = card(listOf(plain("Canción")), listOf(plain("4:42")))
        val named = card(listOf(plain("Canción")), listOf(meece), listOf(plain("3:45"))).copy(id = "other")
        val page = SearchSummaryPage(listOf(com.music.innertube.pages.SearchSummary("Top", listOf(nameless, named))))
        assertEquals(listOf(nameless.id), page.songsWithoutArtist())
        val witt = com.music.innertube.models.Artist("Marcos Witt", "UC3mtHD1HICCpqgEfPVN5qoA")
        val filled = page.withArtistsFrom(listOf(nameless.copy(artists = listOf(witt)), named.copy(artists = listOf(witt))))
        assertEquals(listOf(listOf("Marcos Witt"), listOf("David Meece")), filled.summaries.single().items.map { (it as SongItem).names() })
    }

    @Test
    fun `artists without a link are read too, never the length nor the album`() {
        assertEquals(listOf("Bach Cello Suite", "Bach"), card(
            listOf(plain("Canción")), listOf(plain("Bach Cello Suite"), plain(" y "), plain("Bach")), listOf(plain("1:01:03")),
        ).names())
        assertEquals(listOf("The Disco Fevers"), card(listOf(plain("The Disco Fevers")), listOf(plain("4:57"))).names())
        assertEquals(listOf("The Disco Fevers"), summary(listOf(listOf(plain("The Disco Fevers")), listOf(album), listOf(plain("4:57")))).names())
    }

    @Test
    fun `a view count is never the artist, a name that starts with a number is`() {
        val views = listOf(plain("1,3\u00a0M de visualizaciones"))
        assertEquals(listOf("Mora & Jhayco"), summary(listOf(listOf(plain("Mora & Jhayco")), views, listOf(plain("4:31")))).names())
        assertEquals(listOf("50 Cent"), card(listOf(plain("Canción")), listOf(plain("50 Cent")), listOf(plain("3:45"))).names())
        assertEquals(listOf("3 Doors Down"), card(listOf(plain("Canción")), listOf(plain("3 Doors Down")), listOf(plain("3:45"))).names())
    }

    @Test
    fun `the rows of a search keep their artists`() {
        val plays = listOf(listOf(plain("27 K reproducciones")))
        assertEquals(listOf("David Meece"), summary(listOf(listOf(plain("Canción")), listOf(meece)), plays).names())
        assertEquals(listOf("The Disco Fevers"), summary(listOf(listOf(plain("Canción")), listOf(plain("The Disco Fevers"))), plays).names())
        assertEquals(listOf("The Disco Fevers"), summary(listOf(listOf(plain("The Disco Fevers"))), plays).names())
        val two = listOf(meece, plain(" y "), "Sandi Patty" to "UCsandi")
        assertEquals(listOf("David Meece", "Sandi Patty"), summary(listOf(two, listOf(plain("1,3 M de visualizaciones")), listOf(plain("4:31")))).names())
    }

    @Test
    fun `the songs filter and the suggestions follow the same rule`() {
        val filtered = SearchPage.toYTItem(row(listOf(listOf(meece), listOf(album), listOf(plain("3:45"))))) as SongItem
        assertEquals(listOf("David Meece"), filtered.names())
        assertEquals(album.second, filtered.album?.id)
        val typed = SearchPage.toYTItem(row(listOf(listOf(plain("Canción")), listOf(meece), listOf(plain("3:45"))))) as SongItem
        assertEquals(listOf("David Meece"), typed.names())
        val suggested = SearchSuggestionPage.fromMusicResponsiveListItemRenderer(row(listOf(listOf(meece), listOf(plain("3:45"))))) as SongItem
        assertEquals(listOf("David Meece"), suggested.names())
    }

    @Test
    fun `an album card names its artist, not its year`() {
        fun names(vararg parts: List<Pair<String, String?>>) = albumCard(*parts).artists?.map { it.name }
        assertEquals(listOf("David Meece"), names(listOf(meece), listOf(plain("1978"))))
        assertEquals(listOf("The Disco Fevers"), names(listOf(plain("The Disco Fevers")), listOf(plain("1978"))))
        assertEquals(listOf("The Disco Fevers"), names(listOf(plain("Álbum")), listOf(plain("The Disco Fevers")), listOf(plain("1978"))))
    }

    private fun albumCard(vararg parts: List<Pair<String, String?>>): AlbumItem {
        val renderer: MusicCardShelfRenderer = json.decodeFromString(
            """{"title":{"runs":[{"text":"Album"}]},"subtitle":{"runs":${runs(parts.toList())}},"thumbnail":{},
            "buttons":[{"buttonRenderer":{"text":{"runs":[]},"command":{"watchPlaylistEndpoint":{"playlistId":"OLAK5uy_x"}}}}],
            "onTap":{"browseEndpoint":{"browseId":"MPREb_x","browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_ALBUM"}}}}}""",
        )
        return SearchSummaryPage.fromMusicCardShelfRenderer(renderer) as AlbumItem
    }

    @Test
    fun `only a length is a length`() {
        listOf("3:45", "03:45", "1:01:03", " 3:45 ").forEach { assertTrue(it, isDurationText(it)) }
        listOf("1978", "U2", "50 Cent", "4 Non Blondes", "3:4", "Fase 3:45", "").forEach { assertFalse(it, isDurationText(it)) }
    }
}
