package iad1tya.echo.music.ui.newui

import androidx.compose.ui.unit.dp
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.PlaylistItem
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 973 (owner 2026-12-06): «Cuando entre a ver todo solo álbumes, EP, sencillos, listas del artista salgan en este mismo
 * estilo». The screenshot: two columns, a big SQUARE cover with rounded corners, the title UNDER it and «Álbum • 2026». Both «Ver
 * todo» routes of an artist (YouTube's list and the section grid) draw albums, singles, EPs and lists that way, like the videos of
 * row 971; an artist keeps its poster. Tap, long press and the artwork are the ones of before. TV unchanged (its own pages).
 */
class ArtistReleaseGridGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun album(year: Int?) = AlbumItem(
        browseId = "MPREb_x",
        playlistId = "OLAK5uy_x",
        title = "Moon Music",
        artists = null,
        year = year,
        thumbnail = "https://lh3.googleusercontent.com/x",
    )

    private fun playlist(author: String?, songCountText: String? = null) = PlaylistItem(
        id = "PLx",
        title = "Coldplay Official Music Videos",
        author = author?.let { Artist(name = it, id = null) },
        songCountText = songCountText,
        thumbnail = null,
        playEndpoint = null,
        shuffleEndpoint = null,
        radioEndpoint = null,
    )

    @Test
    fun `a release says its type and year, a list its own line`() {
        assertEquals("Álbum • 2026", auraReleaseGridSubtitle(album(2026), "Álbum"))
        assertEquals("Sencillo", auraReleaseGridSubtitle(album(null), "Sencillo"))
        // A YouTube list keeps the line it carried (YouTube writes the type there: «Lista de reproducción»).
        assertEquals("Lista de reproducción", auraReleaseGridSubtitle(playlist("Lista de reproducción"), "Playlist"))
        assertEquals("Playlist", auraReleaseGridSubtitle(playlist(null), "Playlist"))
        assertEquals("Playlist", auraReleaseGridSubtitle(playlist(" "), "Playlist"))
        // A YouTube list's own text is never read as a year; a release Aura built from Apple's songs carries one.
        assertEquals("Lista de reproducción", auraReleaseGridSubtitle(playlist("Lista de reproducción", "2024"), "Playlist"))
        val built = ArtistLists.tile(ArtistLists.Key(ArtistLists.Kind.APPLE_RELEASE, "us", "1"), "Moon Music", "Coldplay", null, "2024")
        assertEquals("Coldplay • 2024", auraReleaseGridSubtitle(built, "Playlist"))
    }

    @Test
    fun `both see-all routes draw albums, singles, EPs and lists as square covers with the title under them`() {
        assertEquals(2, auraSeeAllColumns(360.dp))
        assertEquals(2, auraSeeAllColumns(411.dp))
        for (path in listOf("ui/newui/AuraArtistItemsScreen.kt", "ui/newui/AuraAlbumGridScreens.kt")) {
            val src = main(path)
            assertTrue(path, src.contains("val coverCellWidth = auraSeeAllCellWidth(maxWidth, columns)\n"))
            assertTrue(path, src.contains("coverCellWidth = coverCellWidth,"))
        }
        val cell = main("ui/newui/AuraArtistItemsScreen.kt").substringAfter("internal fun AuraYtPosterGridItem(")
        val release = cell.substringAfter("if (coverCellWidth != null && (item is AlbumItem || item is PlaylistItem)) {")
            .substringBefore("AuraPosterCard(")
        assertTrue(release.contains("AuraCoverCard("))
        assertTrue(release.contains("width = coverCellWidth,"))
        assertTrue(release.contains("ratio = visual.ratio,") && release.contains("shape = visual.shape,"))
        // The words of the app (Álbum / Sencillo / EP, translated), never the fixed Spanish of auraTypeLabel.
        assertTrue(release.contains("novedadesTypeLabel(visual.kind)"))
        // The same artwork as the poster drew (row 961 / S6 decide list covers elsewhere), the same tap and long press.
        assertTrue(release.contains("thumbnailUrl = item.thumbnail,"))
        // 2.0.70-beta4: el dueño pidió marco también en Aparece en (row ROWNE8): the shelf's lists as on the page and the TV,
        // never an album, EP or single (auraArtistShelfCover returns null for an AlbumItem).
        assertEquals(
            listOf("generated = coverShelf?.let { auraArtistShelfCover(item, it) },"),
            release.lines().map { it.trim() }.filter { it.startsWith("generated =") },
        )
        assertTrue(release.contains("onClick = onClick,") && release.contains("onLongClick = onLongClick,"))
        assertTrue(release.contains("explicit = item.explicit,"))
        // An artist keeps its poster.
        assertTrue(cell.contains("AuraPosterCard("))
        for (kind in listOf(AuraContentKind.Album, AuraContentKind.Single, AuraContentKind.Ep, AuraContentKind.Playlist)) {
            assertEquals(kind.name, 1f, auraTypeVisual(kind).ratio, 0f)
        }
        // TV: its own pages (row 942: TvArtistItemsScreen and TvArtistSectionGridScreen), never this cell.
        val tv = main("ui/tv/TvArtistItemsScreen.kt")
        assertTrue(tv.contains("fun TvArtistSectionGridScreen("))
        assertFalse(tv.contains("AuraYtPosterGridItem("))
    }
}
