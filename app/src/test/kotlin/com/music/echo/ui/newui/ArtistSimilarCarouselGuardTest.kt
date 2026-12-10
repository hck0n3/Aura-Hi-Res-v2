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
 * Row 974 (owner 2026-12-06): «En el apartado de Aura donde dice "A los fans también podría gustarles" la quiero de este
 * estilo, como carrusel desplazable, y cuando entramos en ellos se ve así». The screenshots: one sideways row of BIG rounded-square
 * artist photos (not circles), the name and the audience line under each, the next one peeking; its «Ver todo», the same cards in
 * the two-column grid of rows 971 / 973. Without a count, the name alone. Other screens keep their artist circles; TV unchanged
 * (its own pages). Row 997 (owner 2026-12-06, «…quiero saber sus oyentes mensuales»): the line under the name is the artist's
 * monthly listeners («N oyentes mensuales», never subscribers), no longer YouTube's card text as it came; that text is still read
 * (below) for the count.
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
        // Row 1069 (owner, beta9, replaces row 974's square on that page): the new design's phone page draws Apple Music's ROUND
        // photos with the name centred under them; every other caller keeps row 974's rounded square.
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
                    "                                                    ?: newHomeScale?.let { auraNewHomeCardWidth(AuraContentKind.Artist, it) }\n" +
                    "                                                    ?: AuraAlbumShelfWidth * 1.2f,",
            ),
        )
        // Row 1069: round, centred, only where Apple Music's layout is on (the new design on a phone).
        assertTrue(shelf.contains("round = artistApple != null,"))
        // The same tap (opens the artist) and long press (its menu) as before.
        assertTrue(shelf.contains("onYtItemClick(item)"))
        assertTrue(shelf.contains("openYtMenu(item)"))

        // Other screens keep their artist circles; TV draws its own artist page.
        assertEquals(CircleShape, auraTypeVisual(AuraContentKind.Artist).shape)
        assertFalse(main("ui/tv/TvArtistScreen.kt").contains("AuraSimilarArtistCard("))
    }
}
