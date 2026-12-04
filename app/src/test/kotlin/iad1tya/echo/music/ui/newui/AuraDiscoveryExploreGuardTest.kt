package iad1tya.echo.music.ui.newui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Owner 2026-12-03 («Explorar con categorías reales»): Spotify's categories in Buscar ▸ Explorar, pinned as text (no SDK here). */
class AuraDiscoveryExploreGuardTest {

    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the categories are genre tiles with artwork, open their playlists and never play`() {
        val tabs = main("ui/newui/AuraSearchTabs.kt")
        val explore = tabs.substringAfter("fun AuraExploreTab(").substringBefore("internal fun AuraGenreTile(")
        assertTrue(explore.contains("auraDiscoveryCategoryItems("))
        assertTrue("loaded after the moods, never on the TV", explore.contains("if (!isTvOrCar && (sections != null || !isLoading)) discoveryViewModel.loadExplore()"))
        // Owner 2026-12-04 (no empty genre boxes): the tile draws its cover through GenreArt, whose second source is the
        // category's own artwork (GenreArtTest pins that order).
        val tile = tabs.substringAfter("internal fun AuraGenreTile(")
        assertTrue("the tile draws the category's artwork", tile.contains("GenreArt.pick(covers, imageUrl, label)") && tile.contains("AuraGenreArt(art = art"))
        val discovery = main("ui/newui/AuraDiscoveryExplore.kt")
        assertTrue(discovery.contains("imageUrl = category.imageUrl"))
        assertTrue(discovery.contains("ActionLog.tap(ActionId.SEARCHTAB_CATEGORY_PLAYLIST); onPlaylist(playlist)"))
        assertTrue("a playlist opens as a list", explore.contains("auraOpenSpotifyList(navController, playlist)"))
        assertFalse(discovery.contains("playQueue") || explore.contains("playQueue"))
    }
}
