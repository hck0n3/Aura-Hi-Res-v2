package iad1tya.echo.music.ui.newui

import androidx.compose.ui.unit.dp
import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.models.MusicResponsiveListItemRenderer
import com.music.innertube.models.NavigationEndpoint
import com.music.innertube.models.Run
import com.music.innertube.models.SectionListRenderer
import com.music.innertube.models.SongItem
import com.music.innertube.models.viewCountText
import com.music.innertube.pages.ArtistItemsPage
import com.music.innertube.pages.ArtistPage
import iad1tya.echo.music.ui.screens.artist.ArtistSectionBuffer
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 971 (owner 2026-12-06): «El estilo de cuando entro a un artista en el apartado de videos y quiero ver todos los vídeos
 * no me gusta como se muestra; me gustaría que se vea como la imagen». The screenshot: two columns, a big 16:9 thumbnail with
 * rounded corners, the title UNDER it and «artista • N visualizaciones». Both «Ver todo» routes of an artist (YouTube's list and
 * the section grid) draw a grid of videos that way; albums and singles keep their posters (row 957). The fixture is a REAL answer
 * of YouTube Music (WEB_REMIX, hl=es, gl=ES, fetched 2026-12-06), trimmed: Coldplay's «Vídeos» shelf (first two cards) and the
 * first row of the list its «Ver todo» opens.
 */
class ArtistVideoGridGuardTest {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private val fixture = json.parseToJsonElement(
        requireNotNull(javaClass.getResource("/youtube_music/artist_videos_es.json")) { "missing fixture" }.readText(),
    ).jsonObject

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the videos of the artist page carry YouTube's view count, as YouTube wrote it`() {
        val content = json.decodeFromJsonElement(SectionListRenderer.Content.serializer(), fixture["artistVideosShelf"]!!)
        val videos = ArtistPage.fromSectionListRendererContent(content)!!.items.filterIsInstance<SongItem>()
        // YouTube keeps the number and its unit together with a no-break space; the text is kept as it came.
        assertEquals(listOf("1382\u00A0M de visualizaciones", "1397\u00A0M de visualizaciones"), videos.map { it.viewCountText })
        assertTrue(videos.all { it.isVideoSong })
        // The artists are read as before: the count is no artist.
        assertEquals(listOf("Coldplay"), videos.first().artists.map { it.name })
        assertEquals("Coldplay • 1382\u00A0M de visualizaciones", auraVideoGridSubtitle(videos.first()))
        // A «Ver todo» answered with cards reads the same card the same way.
        val card = content.musicCarouselShelfRenderer!!.contents.first().musicTwoRowItemRenderer!!
        val fromGrid = ArtistItemsPage.fromMusicTwoRowItemRenderer(card) as SongItem
        assertEquals("1382\u00A0M de visualizaciones", fromGrid.viewCountText)
        assertEquals(listOf("Coldplay"), fromGrid.artists.map { it.name })
    }

    @Test
    fun `a row without a count shows the artist alone`() {
        // The «Vídeos» list YouTube opens for «Ver todo» sends no count on its rows (checked on the real answer).
        val row = json.decodeFromJsonElement(
            MusicResponsiveListItemRenderer.serializer(),
            fixture["videosSeeAllRow"]!!.jsonObject["musicResponsiveListItemRenderer"]!!,
        )
        val song = ArtistItemsPage.fromMusicResponsiveListItemRenderer(row)!!
        assertNull(song.viewCountText)
        assertEquals("Coldplay", auraVideoGridSubtitle(song))
        assertEquals("Coldplay", auraVideoGridSubtitle(song.copy(viewCountText = " ")))
    }

    @Test
    fun `the see-all list's videos the shelf showed take the shelf's count`() {
        // The owner's route: «Vídeos» ▸ «Ver todo» opens YouTube's list, whose rows carry no count. The same videos (same id) were on
        // the artist page's shelf with their count, which the page hands over on opening the list — no request of its own.
        val content = json.decodeFromJsonElement(SectionListRenderer.Content.serializer(), fixture["artistVideosShelf"]!!)
        val shelf = ArtistPage.fromSectionListRendererContent(content)!!.items.filterIsInstance<SongItem>()
        val counts = shelf.mapNotNull { song -> song.viewCountText?.let { song.id to it } }.toMap()
        val row = ArtistItemsPage.fromMusicResponsiveListItemRenderer(
            json.decodeFromJsonElement(
                MusicResponsiveListItemRenderer.serializer(),
                fixture["videosSeeAllRow"]!!.jsonObject["musicResponsiveListItemRenderer"]!!,
            ),
        )!!
        assertTrue(row.id in counts)
        val other = row.copy(id = "not-on-the-shelf")
        val shown = ArtistSectionBuffer.withViewCounts(listOf(row, other), counts).filterIsInstance<SongItem>()
        assertEquals("Coldplay • 1382 M de visualizaciones", auraVideoGridSubtitle(shown[0]))
        assertEquals("Coldplay", auraVideoGridSubtitle(shown[1]))
        // A count the row already has is kept; no counts, the list as it came.
        assertEquals("9 views", (ArtistSectionBuffer.withViewCounts(listOf(row.copy(viewCountText = "9 views")), counts).single() as SongItem).viewCountText)
        val plain = listOf(row)
        assertTrue(ArtistSectionBuffer.withViewCounts(plain, emptyMap()) === plain)
        // The page hands the counts over on every «Ver todo», and every publish of the list (first page, completion, next pages) uses them.
        val open = main("ui/newui/AuraArtistScreen.kt").substringAfter("internal fun auraArtistOpenSectionAll(")
        assertTrue(open.substringBefore("val more = section.moreEndpoint").contains("ArtistSectionBuffer.shelfViewCounts = sectionItems.filterIsInstance<SongItem>()"))
        val vm = main("viewmodels/ArtistItemsViewModel.kt")
        assertTrue(vm.contains("ArtistSectionBuffer.liveAlbumsArtistId == artistId) ArtistSectionBuffer.shelfViewCounts else emptyMap()"))
        assertTrue(vm.substringAfter("private fun withoutLive(").substringBefore("val title = ").contains("shelfViewCounts,"))
    }

    @Test
    fun `a year, a duration, an artist or an album is never read as a view count`() {
        val link = NavigationEndpoint(browseEndpoint = BrowseEndpoint("UCIaFw5VBEK8qaW6nRpx_qnw"))
        val artist = Run("Coldplay", link)
        val dot = Run(" • ", null)
        assertNull(listOf(artist).viewCountText())
        assertNull(listOf(artist, dot, Run("2024", null)).viewCountText())
        assertNull(listOf(artist, dot, Run("4:26", null)).viewCountText())
        assertNull(listOf(artist, dot, Run("Music Of The Spheres Vol. 1", NavigationEndpoint(browseEndpoint = BrowseEndpoint("MPREb_x")))).viewCountText())
        assertEquals("1.4B views", listOf(artist, dot, Run("1.4B views", null), dot, Run("4:26", null)).viewCountText())
        assertEquals("13億回視聴", listOf(artist, dot, Run("13億回視聴", null)).viewCountText())
    }

    @Test
    fun `both see-all routes draw a grid of videos with the card, two columns on a phone`() {
        assertEquals(2, auraSeeAllColumns(360.dp))
        assertEquals(2, auraSeeAllColumns(411.dp))
        for (path in listOf("ui/newui/AuraArtistItemsScreen.kt", "ui/newui/AuraAlbumGridScreens.kt")) {
            val src = main(path)
            assertTrue(path, src.contains("val videoHeavy = "))
            assertTrue(path, src.contains("val columns = auraWideGridColumns(auraWideSizingPaneDp(), if (videoHeavy) AuraWideItem.Video else AuraWideItem.Cover) ?: auraSeeAllColumns(maxWidth)\n"))
            assertTrue(path, src.contains("val videoCellWidth = auraSeeAllCellWidth(maxWidth, columns).takeIf { videoHeavy }"))
            assertTrue(path, src.contains("videoCellWidth = videoCellWidth,"))
            assertFalse(path, src.contains("auraSeeAllColumns(maxWidth, videoHeavy)"))
        }
        // The cell: the 16:9 thumbnail across the cell, the title and «artist • views» UNDER it; tap and long press as before.
        val cell = main("ui/newui/AuraArtistItemsScreen.kt").substringAfter("internal fun AuraYtPosterGridItem(")
        val video = cell.substringAfter("if (videoCellWidth != null && item is SongItem) {").substringBefore("AuraPosterCard(")
        assertTrue(video.contains("AuraCoverCard("))
        assertTrue(video.contains("subtitle = auraVideoGridSubtitle(item),"))
        assertTrue(video.contains("width = videoCellWidth,"))
        assertTrue(video.contains("ratio = visual.ratio,"))
        assertTrue(video.contains("onClick = onClick,") && video.contains("onLongClick = onLongClick,"))
        // Albums, singles and lists keep their poster.
        assertTrue(cell.contains("AuraPosterCard("))
        assertEquals(16f / 9f, auraTypeVisual(AuraContentKind.Video).ratio, 0f)
    }
}
