package com.music.innertube.pages

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.SectionListRenderer
import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Aura row 1262 (owner 2026-12-14, app in Spanish): the album page's «Other versions» shelf was found only by `contains("versions")`,
 * so with `hl=es` («Otras versiones») the bundle of clips never had its full edition there. Fixtures: the secondary column of an album
 * page as `musicCarouselShelfRenderer`s (the 2024 layout the parser reads), decoded with InnerTube's own JSON settings. The shelves'
 * texts and ids are made up for the test ([NO VERIFICADO]: YouTube Music's real answer could not be read from here).
 */
class AlbumOtherVersionsTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    private fun card(id: String, title: String, subtitle: String) = """
        {"musicTwoRowItemRenderer": {
          "title": {"runs": [{"text": "$title"}]},
          "subtitle": {"runs": [{"text": "Álbum"}, {"text": " • "}, $subtitle]},
          "thumbnailRenderer": {"musicThumbnailRenderer": {"thumbnail": {"thumbnails": [{"url": "https://lh3/$id", "width": 226, "height": 226}]}}},
          "navigationEndpoint": {"browseEndpoint": {"browseId": "$id",
            "browseEndpointContextSupportedConfigs": {"browseEndpointContextMusicConfig": {"pageType": "MUSIC_PAGE_TYPE_ALBUM"}}}},
          "thumbnailOverlay": {"musicItemThumbnailOverlayRenderer": {"content": {"musicPlayButtonRenderer": {
            "playNavigationEndpoint": {"watchPlaylistEndpoint": {"playlistId": "OLAK5uy_$id"}}}}}}
        }}
    """.trimIndent()

    private val lauren = """{"text": "Lauren Daigle", "navigationEndpoint": {"browseEndpoint": {"browseId": "UCLauren"}}}, {"text": " • "}, {"text": "2023"}"""

    private fun shelf(header: String, cards: List<String>) = """
        {"musicCarouselShelfRenderer": {
          "header": {"musicCarouselShelfBasicHeaderRenderer": {"title": {"runs": [{"text": "$header"}]}}},
          "contents": [${cards.joinToString(",")}],
          "itemSize": "COLLECTION_STYLE_ITEM_SIZE_SMALL"
        }}
    """.trimIndent()

    private fun contents(vararg shelves: String): List<SectionListRenderer.Content> =
        json.decodeFromString("[${shelves.joinToString(",")}]")

    private val bundle = AlbumItem(
        browseId = "MPREb_bundle", playlistId = "OLAK5uy_bundle", title = "Lauren Daigle", artists = listOf(Artist("Lauren Daigle", "UCLauren")),
        year = 2023, thumbnail = "",
    )

    private val more = shelf(
        "Más de Lauren Daigle",
        listOf(card("MPREb_luc", "Look Up Child", lauren), card("MPREb_behold", "Behold", lauren), card("MPREb_how", "How Can It Be", lauren)),
    )

    @Test
    fun `the Spanish «Otras versiones» shelf is found`() {
        val page = contents(more, shelf("Otras versiones", listOf(card("MPREb_album", "Lauren Daigle", lauren))))
        val versions = AlbumPage.otherVersions(page, bundle)
        assertEquals(listOf("MPREb_album"), versions.map { it.browseId })
        assertEquals("OLAK5uy_MPREb_album", versions.single().playlistId)
        assertEquals(2023, versions.single().year)
    }

    @Test
    fun `the shelf is found in the other languages too, by its words or by its albums`() {
        for (header in listOf("Other versions", "Outras versões", "Altre versioni", "Andere Versionen", "Otra versión")) {
            val page = contents(more, shelf(header, listOf(card("MPREb_x", "Something Else", lauren))))
            assertEquals(header, listOf("MPREb_x"), AlbumPage.otherVersions(page, bundle).map { it.browseId })
        }
        // A header in a language whose words are not known: its albums are titled as this one.
        val japanese = contents(
            more,
            shelf("その他のバージョン", listOf(card("MPREb_album", "Lauren Daigle", lauren), card("MPREb_deluxe", "Lauren Daigle (Deluxe)", lauren))),
        )
        assertEquals(listOf("MPREb_album", "MPREb_deluxe"), AlbumPage.otherVersions(japanese, bundle).map { it.browseId })
    }

    @Test
    fun `another shelf is never taken for it`() {
        // «Más de …» with one album of the same title among others is not the versions shelf; nor is a page without one.
        val mixed = shelf(
            "Más de Lauren Daigle",
            listOf(card("MPREb_album", "Lauren Daigle", lauren), card("MPREb_luc", "Look Up Child", lauren), card("MPREb_behold", "Behold", lauren)),
        )
        assertTrue(AlbumPage.otherVersions(contents(mixed), bundle).isEmpty())
        assertTrue(AlbumPage.otherVersions(contents(more, shelf("Lanzamientos para ti", listOf(card("MPREb_new", "Thank God I Do", lauren)))), bundle).isEmpty())
        assertTrue(AlbumPage.otherVersions(null, bundle).isEmpty())
        // The album itself alone is no versions shelf.
        assertFalse(AlbumPage.isVersionsShelf(listOf(bundle), bundle))
        assertEquals("laurendaigle", AlbumPage.baseTitle("Lauren Daigle (Deluxe) [2023]"))
        assertEquals("laurendaigle", AlbumPage.baseTitle("Lauren Daigle - Remastered"))
    }

    @Test
    fun `review - the header is read first, the albums only as a fallback with two of the same title`() {
        // «Más de …» with two cards, one «<artist> (Deluxe)»: neither the header nor two same-title albums.
        val moreTwo = shelf("Más de Lauren Daigle", listOf(card("MPREb_deluxe", "Lauren Daigle (Deluxe)", lauren), card("MPREb_luc", "Look Up Child", lauren)))
        assertTrue(AlbumPage.otherVersions(contents(moreTwo), bundle).isEmpty())
        // Even with two same-title albums, a «Más de» / «Releases for you» shelf is not taken by its albums.
        val moreSame = shelf("Más de Lauren Daigle", listOf(card("MPREb_a", "Lauren Daigle", lauren), card("MPREb_b", "Lauren Daigle (Deluxe)", lauren)))
        assertTrue(AlbumPage.otherVersions(contents(moreSame), bundle).isEmpty())
        val releases = shelf("Releases for you", listOf(card("MPREb_a", "Lauren Daigle", lauren), card("MPREb_b", "Lauren Daigle (Deluxe)", lauren)))
        assertTrue(AlbumPage.otherVersions(contents(releases), bundle).isEmpty())
        // A versions header later on the page wins over an earlier shelf that only looks like one.
        val unknown = shelf("その他", listOf(card("MPREb_a", "Lauren Daigle", lauren), card("MPREb_b", "Lauren Daigle (Deluxe)", lauren)))
        val page = contents(unknown, shelf("Otras versiones", listOf(card("MPREb_album", "Lauren Daigle", lauren))))
        assertEquals(listOf("MPREb_album"), AlbumPage.otherVersions(page, bundle).map { it.browseId })
        // One same-title album alone is no versions shelf without its header.
        assertFalse(AlbumPage.isVersionsShelf(listOf(bundle.copy(browseId = "MPREb_other")), bundle))
    }

    @Test
    fun `the album page parser uses it`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        val youTube = File(root, "innertube/src/main/kotlin/com/music/innertube/YouTube.kt").readText()
        assertTrue(youTube.contains("otherVersions = AlbumPage.otherVersions("))
        assertFalse(youTube.contains("it.text.contains(\"versions\", ignoreCase = true)"))
    }
}
