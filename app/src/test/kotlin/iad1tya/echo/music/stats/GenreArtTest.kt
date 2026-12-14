package iad1tya.echo.music.stats

import iad1tya.echo.music.stats.GenreArt.Art
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-04 («los géneros no tienen portadas y me aparecieron solo cuadros vacíos… todos los géneros de Aura tengan
 * portadas»): every genre draws a cover, best source first, and no genre tile is ever an empty box.
 */
class GenreArtTest {
    @Test
    fun `the user's own covers come first - four make a mosaic, fewer the first one`() {
        val own = listOf("https://a/1", "https://a/2", "https://a/3", "https://a/4", "https://a/5")
        assertEquals(Art.Mosaic(own.take(4)), GenreArt.pick(own, remote = "https://remote", title = "Pop"))
        assertEquals(Art.Single("https://a/1"), GenreArt.pick(own.take(3), remote = "https://remote", title = "Pop"))
        assertEquals(
            "blank and repeated covers are not counted",
            Art.Single("https://a/1"),
            GenreArt.pick(listOf("https://a/1", " ", "https://a/1", "", "https://a/1"), remote = null, title = "Pop"),
        )
    }

    @Test
    fun `without covers of their own the genre's artwork, then the designed cover`() {
        assertEquals(Art.Single("https://remote"), GenreArt.pick(emptyList(), remote = "https://remote", title = "Pop"))
        assertEquals(Art.Designed("P"), GenreArt.pick(emptyList(), remote = " ", title = "Pop"))
        assertEquals(Art.Designed("H"), GenreArt.pick(emptyList(), remote = null, title = "hip-hop/rap"))
        assertEquals(Art.Designed("9"), GenreArt.pick(emptyList(), remote = null, title = "  90s"))
        assertEquals(Art.Designed("É"), GenreArt.pick(emptyList(), remote = null, title = "électro"))
        assertEquals("no letter: a note instead", Art.Designed(null), GenreArt.pick(emptyList(), remote = null, title = "♪ ✨"))
        assertNull(GenreArt.initial(""))
    }

    /** Review 2026-12-04: on a 360 dp phone two Explorar columns left ~68 dp beside a 48 dp cover and cut words in half. */
    @Test
    fun `a narrow tile shrinks the cover, then puts it behind the name, never cutting a word`() {
        assertEquals(48, GenreArt.tileCoverDp(innerDp = 160f, longestWordDp = 80f))
        assertEquals("narrow: the smaller cover", 40, GenreArt.tileCoverDp(innerDp = 142f, longestWordDp = 80f))
        assertEquals("a long word needs its whole width", 40, GenreArt.tileCoverDp(innerDp = 160f, longestWordDp = 105f))
        assertNull("two columns on a 360 dp phone (~126 dp inside)", GenreArt.tileCoverDp(innerDp = 126f, longestWordDp = 80f))
        assertNull("Inicio's small grid", GenreArt.tileCoverDp(innerDp = 85f, longestWordDp = 60f))
        assertNull(GenreArt.tileCoverDp(innerDp = 200f, longestWordDp = 160f))
    }

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `every genre tile draws a cover - Inicio, Explorar and the genres screen`() {
        val tabs = main("ui/newui/AuraSearchTabs.kt")
        val tile = tabs.substringAfter("internal fun AuraGenreTile(").substringBefore("// ── 2. Sugerencias")
        assertTrue("the tile always draws the cover", tile.contains("AuraGenreArt(art = art, size = coverDp.dp, seed = label, color = color, decodeTo = 128, showInitial = showInitial, listArt = tileArt)"))
        assertTrue("or behind the name on a narrow tile", tile.contains("size = GenreArt.TILE_COVER_DP.dp,"))
        assertTrue("the size comes from the tile's width and its longest word", tile.contains("GenreArt.tileCoverDp(maxWidth.value, longestWordDp)"))
        assertTrue(tile.contains("GenreArt.pick(covers, imageUrl, label)"))
        assertFalse("no text-only tile any more", tile.contains("if (imageUrl == null)"))
        // YouTube Music's genre buttons carry no artwork, only their colour: the designed cover takes it.
        assertTrue(tabs.contains("color = Color(entry.stripeColor),"))
        assertTrue(main("ui/newui/AuraHomeScreen.kt").contains("color = Color(it.stripeColor),"))
        assertTrue(main("ui/screens/MoodAndGenresScreen.kt").contains("color = Color(it.stripeColor),"))
        assertTrue("Spotify's categories keep their own artwork", main("ui/newui/AuraDiscoveryExplore.kt").contains("imageUrl = category.imageUrl,"))
    }

    /**
     * Owner 2026-12-04 («Esto no me gusta que los géneros tengan esas portadas», chose «Como Apple Music», «sin letras»): it supersedes
     * the initial on the designed cover for Explorar, Inicio, the genres screen and the TV — the plain colour while the real artwork
     * loads or when there is none. «Tu año en Aura» keeps its initial.
     */
    @Test
    fun `genre tiles never draw a letter - only Tu año en Aura keeps it`() {
        val art = main("ui/newui/AuraGenreArt.kt")
        assertTrue(art.contains("showInitial: Boolean = true,"))
        assertTrue("no initial, no note: the plain colour", art.contains("if (!showInitial) {"))
        val tile = main("ui/newui/AuraSearchTabs.kt").substringAfter("internal fun AuraGenreTile(").substringBefore("// ── 2. Sugerencias")
        assertTrue("a genre tile shows no letter by default", tile.contains("showInitial: Boolean = false,"))
        assertEquals("both covers of the tile follow it", 2, Regex("""showInitial = showInitial""").findAll(tile).count())
        for (path in listOf("ui/newui/AuraSearchTabs.kt", "ui/newui/AuraHomeScreen.kt", "ui/screens/MoodAndGenresScreen.kt", "ui/tv/TvBrowseScreens.kt")) {
            assertFalse("$path never asks for the letter", main(path).contains("showInitial = true"))
        }
        assertFalse("the TV tile draws no designed cover", main("ui/tv/TvBrowseScreens.kt").contains("AuraGenreArt("))
        assertTrue("Tu año en Aura keeps its initial", main("ui/newui/AuraWrappedScreen.kt").contains("showInitial = true,"))
    }

    @Test
    fun `Tu año en Aura draws each genre with the user's own covers, never an empty box`() {
        val stories = main("ui/newui/AuraWrappedStories.kt")
        val row = stories.substringAfter("private fun AuraWrappedStoryRow(").substringBefore("internal fun AuraWrappedStoryLabel(")
        assertTrue(row.contains("AuraGenreArt(art = GenreArt.pick(genreCovers, null, entry.name), size = 44.dp, seed = entry.key, decodeTo = 128)"))
        assertFalse("the empty coloured box is gone", row.contains(".background(AuraPalette.coverPlaceholder(entry.key))"))
        assertTrue(stories.contains("genreCovers = if (genres) summary.genreCovers[entry.key].orEmpty() else emptyList(),"))
        assertTrue("the shared genre card carries a cover", stories.contains("summary.genreCovers[it.key]?.firstOrNull()"))
        val hub = main("ui/newui/AuraWrappedScreen.kt")
        assertTrue(hub.contains("covers = summary.genreCovers[genre.key].orEmpty(),"))
        assertTrue(hub.contains("art = GenreArt.pick(summary.genreCovers[it.key].orEmpty(), null, it.name),"))
    }
}
