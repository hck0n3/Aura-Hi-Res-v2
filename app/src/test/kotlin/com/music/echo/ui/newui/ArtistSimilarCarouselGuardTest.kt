package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.shape.CircleShape
import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.models.NavigationEndpoint
import com.music.innertube.models.Run
import com.music.innertube.models.audienceText
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 974 (owner 2026-12-06): «A los fans también podría gustarles» as a sideways carousel; «Ver todo» is the two-column grid.
 * Row 997: subtitle is monthly listeners. Owner 2026-12-10: square covers like the other shelves (not circles), including when
 * Apple Music's artist layout is on. Other screens keep their artist circles; TV unchanged.
 */
class ArtistSimilarCarouselGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun plain(text: String) = Run(text = text, navigationEndpoint = null)

    private fun link(text: String) = Run(
        text = text,
        navigationEndpoint = NavigationEndpoint(browseEndpoint = BrowseEndpoint(browseId = "UCx")),
    )

    private val bullet = plain(" • ")

    @Test
    fun `the card keeps YouTube's audience text for the listeners resolver, or nothing`() {
        assertEquals("1,2 M de suscriptores", listOf(plain("1,2 M de suscriptores")).audienceText())
        assertEquals("185 K oyentes mensuales", listOf(plain("Artista"), bullet, plain("185 K oyentes mensuales")).audienceText())
        // A bare type, a link (an artist's name) or no subtitle at all is no count: the card shows the name alone.
        assertNull(listOf(plain("Artista")).audienceText())
        assertNull(listOf(link("Coldplay 2")).audienceText())
        assertNull(emptyList<Run>().audienceText())
        val parser = File(root, "innertube/src/main/kotlin/com/music/innertube/pages/ArtistPage.kt").readText()
            .substringAfter("renderer.isArtist -> {").substringBefore("else -> null")
        assertTrue(parser.contains("audienceText = renderer.subtitle?.runs?.audienceText(),"))
    }

    @Test
    fun `the artist page draws similar artists as a carousel of big rounded photos, and its see-all as the grid`() {
        val card = main("ui/newui/AuraArtistItemsScreen.kt").substringAfter("internal fun AuraSimilarArtistCard(")
            .substringBefore("\n}\n")
        assertTrue(card.contains("AuraCoverCard("))
        assertTrue(card.contains("subtitle = iad1tya.echo.music.utils.rememberArtistMonthlyListeners(item),"))
        // Card still accepts round= for other callers; the artist-page shelf always passes false (squares).
        assertTrue(card.contains("round: Boolean = false,"))
        assertTrue(card.contains("shape = if (round) CircleShape else AuraShapes.Artwork,"))
        assertTrue(card.contains("centerText = round,"))
        assertTrue(card.contains("onClick = onClick,") && card.contains("onLongClick = onLongClick,"))
        val coverCard = main("ui/newui/AuraContent.kt").substringAfter("fun AuraCoverCard(").substringBefore("\n}\n")
        assertTrue(coverCard.contains("centerText: Boolean = false,"))
        assertTrue(coverCard.contains("style = if (centerText) titleStyle.copy(textAlign = TextAlign.Center) else titleStyle,"))
        assertTrue(coverCard.contains("contentAlignment = if (centerText) Alignment.TopCenter else Alignment.TopStart,"))

        val cell = main("ui/newui/AuraArtistItemsScreen.kt").substringAfter("internal fun AuraYtPosterGridItem(")
        val gridCard = cell.substringAfter("if (coverCellWidth != null && item is ArtistItem) {").substringBefore("return")
        assertTrue(gridCard.contains("AuraSimilarArtistCard(item = item, width = coverCellWidth, onClick = onClick, onLongClick = onLongClick"))
        // Its «Ver todo» grid keeps the rounded square (row 974).
        assertFalse(gridCard.contains("round ="))

        val page = main("ui/newui/AuraArtistScreen.kt")
        val shelf = page.substringAfter("if (sectionItems.all { it is ArtistItem }) {").substringBefore("} else if (videoHeavy) {")
        assertTrue(shelf.contains("AuraShelf("))
        assertTrue(shelf.contains("AuraSimilarArtistCard("))
        // Row 1021 (owner 2026-12-09): the new design draws them at the new Inicio's artist size; the previous design keeps its width.
        // Row 1069 (owner, beta9): on a phone, Apple Music's layout first, at Aura's 150 dp («nunca más pequeño que hoy»).
        assertTrue(
            shelf.contains(
                "width = artistApple?.let { auraArtistAppleCardWidth(AuraContentKind.Artist, it, applePaneWidth) }\n" +
                    "                                                    ?: newHomeScale?.let { auraNewHomeCardWidth(AuraContentKind.Artist, it, auraWideSizingPaneDp()) }\n" +
                    "                                                    ?: AuraAlbumShelfWidth * 1.2f,",
            ),
        )
        // Owner 2026-12-10: always square covers on this shelf (like albums / lists), never circles.
        assertTrue(shelf.contains("round = false,"))
        assertFalse(shelf.contains("round = artistApple != null,"))
        // The same tap (opens the artist) and long press (its menu) as before.
        assertTrue(shelf.contains("onYtItemClick(item)"))
        assertTrue(shelf.contains("openYtMenu(item)"))

        // Other screens keep their artist circles; TV draws its own artist page.
        assertEquals(CircleShape, auraTypeVisual(AuraContentKind.Artist).shape)
        assertFalse(main("ui/tv/TvArtistScreen.kt").contains("AuraSimilarArtistCard("))
    }
}
