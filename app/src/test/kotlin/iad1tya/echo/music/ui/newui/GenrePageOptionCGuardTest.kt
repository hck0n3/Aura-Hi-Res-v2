package iad1tya.echo.music.ui.newui

import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1400 (owner 2026-12-16, «Opción C — Mezcla»): on the dial phone the page of a genre opens on a full-width cover that
 * dissolves into the page with «GÉNERO», the big title and the page's artists' faces; then «Todo» and chips that filter the page
 * to one section; then a featured card of its first playlist whose ▶ plays it; then the same shelves as before.
 */
class GenrePageOptionCGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun playlist(id: String) = PlaylistItem(id, "L$id", null, null, "pic$id", null, null, null)
    private fun artist(id: String) = ArtistItem(id = id, title = "A$id", thumbnail = "face$id", shuffleEndpoint = null, radioEndpoint = null)
    private fun song(id: String, artistId: String?) = SongItem(id = id, title = "S$id", artists = listOf(Artist("N", artistId)), thumbnail = "cover$id")

    @Test
    fun `the faces are the page's artists first, then its songs' lead artists, each once, at most three`() {
        val faces = auraGenreFaces(listOf(listOf(song("s1", "a1"), playlist("p")), listOf(artist("a1"), song("s2", null), song("s3", "a2"), song("s4", "a3"))))
        assertEquals(listOf("a1", "a2", "a3"), faces.map { it.id })
        assertEquals("an artist card's own picture", "facea1", faces[0].url)
        assertEquals("else the song's cover", "covers3", faces[1].url)
        assertTrue(auraGenreFaces(listOf(listOf(playlist("p")))).isEmpty())
    }

    @Test
    fun `the featured card is the page's first playlist`() {
        assertEquals("p2", auraGenreFeatured(listOf(listOf(song("s", "a")), listOf(artist("a"), playlist("p2"), playlist("p3"))))?.id)
        assertNull(auraGenreFeatured(listOf(listOf(song("s", "a")))))
        // Review of row 1400 (row 1401): not the list whose picture is already the header's, unless it is the only one.
        assertEquals("p3", auraGenreFeatured(listOf(listOf(playlist("p2"), playlist("p3"))), headerImage = "picp2")?.id)
        assertEquals("p2", auraGenreFeatured(listOf(listOf(playlist("p2"))), headerImage = "picp2")?.id)
    }

    @Test
    fun `the dial phone draws the new header, the chips and the featured card`() {
        val page = main("ui/screens/YouTubeBrowseScreen.kt")
        assertFalse("row 1114's 96 dp plate is gone", page.contains("size = 96.dp"))
        val dialBranch = page.substringAfter("if (dial && (heroUrl != null || !result.title.isNullOrBlank())) {").substringBefore("} else if (heroUrl == null) {")
        assertTrue(dialBranch.contains("AuraGenrePageHeader("))
        assertTrue(dialBranch.contains("faces = genreFaces,"))
        // The other forms keep their headers (wide top, hero).
        assertTrue(page.contains("AuraWideTop(") && page.contains("AuraAlbumHero("))
        // Chips: «Todo» plus the page's sections, only on the dial phone; a chip shows only its section.
        assertTrue(page.contains("val chips = if (dial) {"))
        assertTrue(page.contains("text = stringResource(R.string.filter_all),"))
        assertTrue(page.contains("if (shownChip == null || shownChip == \"yt_\$index\") item(key = \"ytbrowse_section_\$index\""))
        assertTrue(page.contains("if (shownChip == null || shownChip == source) item(key = \"ytbrowse_editorial_\$source\""))
        // Featured: plays with Inicio's helper, opens and long-presses like any card of the page.
        val featured = page.substringAfter("item(key = \"ytbrowse_featured\"").substringBefore("sections.forEachIndexed")
        assertTrue(featured.contains("auraPlaySeasonalList(playerConnection, featured)"))
        assertTrue(featured.contains("ActionLog.tap(ActionId.YTBROWSE_FEATURED_PLAY)"))
        assertTrue(featured.contains("onOpen = { openItem(featured) },") && featured.contains("onMenu = { openItemMenu(featured) },"))
        // Ordered: header, chips, featured, sections.
        val order = listOf("item(key = \"ytbrowse_hero\"", "item(key = \"ytbrowse_chips\"", "item(key = \"ytbrowse_featured\"", "sections.forEachIndexed")
        assertEquals(order, order.sortedBy { page.indexOf(it) })
    }

    @Test
    fun `the header dissolves into the page with no blur and nothing per frame`() {
        val header = main("ui/newui/AuraGenreHeader.kt")
        assertTrue("row 355's dissolve", header.contains(".auraHeroDissolve()"))
        assertTrue(header.contains("text = stringResource(R.string.genre_page_label),"))
        assertTrue(header.contains("if (faces.isNotEmpty()) AuraHomeHeroFaces(faces)"))
        assertTrue(header.contains("text = stringResource(R.string.genre_page_featured),"))
        for (heavy in listOf("hazeSource", "hazeEffect", ".blur(", "rememberInfiniteTransition", "withFrameNanos", "LaunchedEffect")) {
            assertFalse("$heavy in the genre header", header.contains(heavy))
        }
    }
}
