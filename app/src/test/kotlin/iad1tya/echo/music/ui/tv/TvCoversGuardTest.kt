package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03, photos of «Tu biblioteca» and Inicio on his TV: every tile was a pastel gradient («las portadas tienen que
 * aparecer»). Root cause: `Playlist.thumbnailUrl` is always null (the cover lives in `Playlist.thumbnails`), and the doors
 * (Me gusta, Descargado, Mi top…) passed no artwork at all, so `AuraCover` drew its placeholder. The TV now takes the list's
 * cover the way the Aura library does and draws the phone's glyph for a place without artwork.
 */
class TvCoversGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `a local list shows its own cover, else its first song's`() {
        assertEquals("own", tvPlaylistCover("own", listOf("a", "b")))
        assertEquals("a", tvPlaylistCover(null, listOf("a", "b")))
        assertNull(tvPlaylistCover(null, emptyList()))
        val tiles = main("ui/tv/TvTiles.kt")
        assertTrue(tiles.contains("artworkUrl = tvPlaylistCover(playlist.thumbnailUrl, songCovers),"))
        // The entity's own getter is null on purpose: reading it is what left every list on the placeholder.
        assertTrue(main("db/entities/Playlist.kt").contains("override val thumbnailUrl: String?\n        get() = null"))
    }

    @Test
    fun `a place without artwork draws its glyph, never the pastel placeholder`() {
        val components = main("ui/tv/TvComponents.kt")
        assertTrue(components.contains("if (tile.artworkUrl == null && tile.icon != null) {"))
        assertTrue(components.contains("TvIconPlate(icon = tile.icon, size = width, shape = shape)"))
        val home = main("ui/tv/TvHomeScreen.kt")
        for (quick in listOf("tv_quick_liked", "tv_quick_downloaded", "tv_quick_top", "tv_quick_surprise", "tv_see_all")) {
            val line = home.lines().first { it.contains("\"$quick\"") && it.contains("TvTile(") }
            assertTrue(quick, line.contains("icon = AuraIcons."))
        }
        val library = main("ui/tv/TvLibraryScreen.kt")
        assertTrue(library.contains("icon = tvLibraryDoorIcon(door.key)"))
        // Every door of tvLibraryShortcuts has its own glyph (the last branch is «stats»).
        for (key in listOf("liked", "exported", "exported_videos", "top", "downloaded", "favorite_albums", "podcasts", "local", "history")) {
            assertTrue(key, library.contains("    \"$key\" -> AuraIcons."))
        }
        // Row 954: a recent search shows its main result's cover; one without a cover (older, offline) keeps the glyph.
        assertTrue(main("ui/tv/TvSearchScreens.kt").contains("artworkUrl = entry.thumbnailUrl, icon = AuraIcons.History)"))
    }

    @Test
    fun `a synced list that was never fetched opens online, as in the Aura library`() {
        val rule = "!item.playlist.isEditable && item.songCount == 0 && item.playlist.remoteSongCount != 0"
        assertTrue(main("ui/tv/TvTiles.kt").contains(rule))
        assertTrue(main("ui/newui/AuraLibraryTabs.kt").contains("navController.navigateOnce(\"online_playlist/\${playlist.playlist.browseId}\")"))
    }

    @Test
    fun `Inicio opens on its poster cards, right under the chips`() {
        val home = main("ui/tv/TvHomeScreen.kt")
        val quick = home.indexOf("item(key = \"tv_home_quick\")")
        val forYou = home.indexOf("songShelf(\"tv_home_hero\", forYouTitle, hero, null)")
        assertTrue("quick tiles before «Para ti»", quick in 0 until forYou)
        // Row 2263 (owner 2026-12-24, design A): one row of poster cards. It is not a lazy row, because «Pedir música»'s card runs
        // the request and must stay composed while the remote is at the other end.
        val row = home.substring(quick, forYou)
        assertTrue(row.contains(".horizontalScroll(rememberScrollState())") && !row.contains("LazyRow("))
        assertTrue(row.contains("quick.forEach { entry ->\n                            TvQuickTile("))
        // The hero and the backdrop follow every one of them, «Pedir música» too.
        assertTrue(row.contains("onFocused = { focus.value = entry.heroTile; chosen = true },"))
        assertTrue(row.contains("if (it.isFocused) { focus.value = requestTile; chosen = true }"))
        // Each place in its own colours, with one of the listener's covers.
        for (look in listOf("Liked", "Downloaded", "Top", "Shuffle")) assertTrue(look, row.contains("TvPosters.$look.copy(coverUrl = "))
        // The scroll is the restorer's focus group: another one between them loses the card the remote left (fresh review).
        assertTrue(row.contains(".focusRestorer()") && !row.contains(".focusGroup()"))
        assertEquals(listOf("a", "b", "c", null), tvQuickCovers(listOf(listOf("a"), listOf("a", "b"), listOf("", null, "b", "c"), emptyList())))
        assertEquals("one cover only: repeated rather than bare", listOf("a", "a"), tvQuickCovers(listOf(listOf("a"), listOf("a"))))
        // Every place of the Aura Inicio's quick access is still there, with its own route and tap.
        for (route in listOf("auto_playlist/liked", "auto_playlist/downloaded", "top_playlist/\$topSize")) {
            assertTrue(route, home.contains("navController.navigate(\"$route\")"))
        }
        assertTrue(home.contains("ActionLog.tap(ActionId.TV_HOME_SURPRISE); onSurprise()"))
        assertTrue(home.contains("pins.forEach { pin ->"))
    }

    @Test
    fun `Tu año en Aura is the first row of Inicio, centred like Spotify's Wrapped`() {
        val home = main("ui/tv/TvHomeScreen.kt")
        val wrapped = home.indexOf("item(key = \"tv_home_wrapped\")")
        assertTrue(wrapped in 0 until home.indexOf("item(key = \"tv_home_chips\")"))
        assertTrue(wrapped < home.indexOf("item(key = \"tv_home_quick\")"))
        assertTrue(home.contains(".widthIn(max = TvWrappedMaxWidth)"))
        assertTrue(home.substringAfter("item(key = \"tv_home_wrapped\")").substringBefore("item(key =").contains("AuraWrappedHomeCard("))
    }
}
