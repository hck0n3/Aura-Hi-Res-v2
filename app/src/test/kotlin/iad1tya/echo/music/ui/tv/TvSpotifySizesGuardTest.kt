package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03: «la exploración y su contenido debe ser de los mismos tamaños que ofrece Spotify en Android TV». The sizes
 * are measured on his photos of Spotify on a 960×540 dp screen and live in one place (TvDesign.kt); every TV screen and the
 * shell's chrome are laid out on that design screen ([TvScaled]), so they keep Spotify's proportions whatever the TV reports.
 */
class TvSpotifySizesGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the design screen fills any TV`() {
        assertEquals(1f, tvDesignScale(960, 540), 0.001f)
        assertEquals(1.5f, tvDesignScale(1440, 810), 0.001f)
        assertEquals(1.3333f, tvDesignScale(1280, 720), 0.001f)
        // Not 16:9: the smaller side decides, nothing runs off the screen.
        assertEquals(1f, tvDesignScale(1280, 540), 0.001f)
        // A phone forced to the TV form stays legible; a broken configuration changes nothing.
        assertEquals(0.75f, tvDesignScale(400, 800), 0.001f)
        assertEquals(1f, tvDesignScale(0, 0), 0.001f)
    }

    @Test
    fun `every TV screen and the chrome sit on the design screen, once`() {
        val nav = main("ui/screens/NavigationBuilder.kt")
        for (screen in listOf(
            "TvHomeScreen", "TvNovedadesScreen", "TvSearchScreen", "TvLibraryScreen", "TvSearchResultScreen", "TvAlbumScreen",
            "TvArtistScreen", "TvOnlinePlaylistScreen", "TvArtistItemsScreen", "TvArtistSectionGridScreen",
            // The automatic lists (row 941), on the same design screen.
            "TvAutoPlaylistScreen", "TvCachePlaylistScreen", "TvTopPlaylistScreen",
            // The library's playlists and «Álbumes favoritos» (row 956).
            "TvLocalPlaylistScreen", "TvFavoriteAlbumsScreen",
            // «Tu año en Aura» (row ROWL3A).
            "TvWrappedScreen",
        )) {
            assertTrue(screen, nav.contains("TvScaled { $screen(navController) }"))
        }
        // An artist's «Tu biblioteca» takes its route's arguments (row 956).
        assertTrue(nav.contains("TvScaled {\n                TvArtistSongsScreen("))
        val shell = main("ui/tv/TvShell.kt")
        assertTrue(shell.contains("    TvScaled {\n        TvShellChromeContent("))
        // The screens' container is not scaled: it leaves the bar's scaled height.
        assertTrue(shell.contains(".padding(top = TvTopBarHeight * tvScreenScale())"))
        val design = main("ui/tv/TvDesign.kt")
        assertTrue("never twice", design.contains("if (LocalTvScaled.current) {"))
        assertTrue(design.contains("Density(density.density * scale, density.fontScale)"))
    }

    @Test
    fun `Spotify's sizes, in one place`() {
        val design = main("ui/tv/TvDesign.kt")
        for (line in listOf(
            "val Edge: Dp = 44.dp", "val CardGap: Dp = 20.dp", "internal val TvCardWidth: Dp = 106.dp",
            "internal val TvCircleSize: Dp = 38.dp", "internal val TvPlaySize: Dp = 52.dp", "internal val TvControlHeight: Dp = 36.dp",
            "internal val TvPageCoverSize: Dp = 146.dp", "internal val TvTrackThumbSize: Dp = 62.dp",
            "internal val TvTrackRowHeight: Dp = 82.dp", "internal val TvPlayerCoverSize: Dp = 118.dp",
            "internal val TvInfoCoverSize: Dp = 315.dp", "internal val TvInfoCardWidth: Dp = 306.dp",
        )) {
            assertTrue(line, design.contains(line))
        }
        val components = main("ui/tv/TvComponents.kt")
        assertTrue(components.contains("size: Dp = TvCircleSize,"))
        assertTrue(components.contains("size: Dp = TvPlaySize,"))
        assertTrue(components.contains(".heightIn(min = TvControlHeight)"))
    }

    @Test
    fun `the artist page is Spotify's - photo upper left, chips that jump to their shelf`() {
        val artist = main("ui/tv/TvArtistScreen.kt")
        assertTrue(artist.contains("fromStart = true,"))
        assertTrue(artist.contains(".fillMaxWidth(TV_ARTIST_LEFT_FRACTION)"))
        assertTrue(artist.contains("scope.launch { shelvesState.animateScrollToItem(i) }"))
        assertTrue(artist.contains("scope.launch { shelvesState.animateScrollToItem(0) }"))
        assertTrue("no chip hides the other shelves any more", !artist.contains("if (chip != 0 && chip != position + 1)"))
        // The bio stays reachable (under the name now), the page's own rule.
        assertTrue(artist.contains("onClick = { ActionLog.tap(ActionId.TV_ART_ABOUT); aboutExpanded = !aboutExpanded },"))
        val design = main("ui/tv/TvDesign.kt")
        assertTrue(design.contains("internal const val TV_ARTIST_BANNER_WIDTH_FRACTION = 0.55f"))
    }

    @Test
    fun `album, EP and list pages have Spotify's proportions`() {
        val col = main("ui/tv/TvCollectionScreens.kt")
        assertTrue(col.contains(".fillMaxWidth(TV_PAGE_LEFT_FRACTION)"))
        assertTrue(col.contains("size = minOf(maxWidth, maxHeight, TvPageCoverSize),"))
        assertTrue(col.contains(".heightIn(min = TvTrackRowHeight)"))
        assertTrue(col.contains("size = TvTrackThumbSize,"))
        assertTrue(col.contains("style = TvType.TrackTitle,"))
        assertTrue(col.contains(".tvListScrollbar(listState)"))
        // 0.36 of the 960 dp design, less its margins, holds the play and the four round actions on one row.
        assertTrue(0.36 * 960 - 64 >= 52 + 4 * (38 + 14))
    }
}
