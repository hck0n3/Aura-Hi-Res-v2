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
        // The four places of Inicio are pills with their own glyph (row 2288), never a cover that may be missing.
        for (place in listOf("likedTitle, AuraIcons.HeartFilled", "topTitle, AuraIcons.Music", "downloadedTitle, AuraIcons.Downloaded", "shuffleTitle, AuraIcons.Shuffle")) {
            assertTrue(place, Regex("TvPlace\\(\"home_\\w+\", ${Regex.escape(place)}, TvPlaces\\.").containsMatchIn(home))
        }
        val library = main("ui/tv/TvLibraryScreen.kt")
        assertTrue(library.contains("icon = tvLibraryDoorIcon(door.key)"))
        // Every door of tvLibraryShortcuts has its own glyph (the last branch is «stats»).
        for (key in listOf("liked", "exported", "exported_videos", "top", "downloaded", "favorite_albums", "podcasts", "local", "history")) {
            assertTrue(key, library.contains("    \"$key\" -> AuraIcons."))
        }
        // Row 954: a recent search shows its main result's cover; one without a cover (older, offline) keeps the glyph.
        assertTrue(main("ui/tv/TvSearchScreens.kt").contains("if (entry.thumbnailUrl == null) {\n                            TvIconPlate(icon = AuraIcons.History,"))
    }

    @Test
    fun `a synced list that was never fetched opens online, as in the Aura library`() {
        val rule = "!item.playlist.isEditable && item.songCount == 0 && item.playlist.remoteSongCount != 0"
        assertTrue(main("ui/tv/TvTiles.kt").contains(rule))
        assertTrue(main("ui/newui/AuraLibraryTabs.kt").contains("navController.navigateOnce(\"online_playlist/\${playlist.playlist.browseId}\")"))
    }

    @Test
    fun `Inicio opens on Tu sonido de hoy, its five places and Destacados para ti`() {
        val home = main("ui/tv/TvHomeScreen.kt")
        val top = home.indexOf("item(key = TV_HOME_TOP)")
        assertTrue("the first page", top in 0 until home.indexOf("item(key = \"tv_home_chips\")"))
        assertTrue(top < home.indexOf("songShelf(\"tv_home_hero\", forYouTitle, hero, null)"))
        val page = main("ui/tv/TvHomeTop.kt")
        // «Pedir música»'s pill runs the request: it is in a plain Row, always composed while the remote is at the other end.
        val pills = page.substring(page.indexOf("            Row(\n                horizontalArrangement = Arrangement.spacedBy(12.dp),"), page.indexOf("R.string.home_bc_top_picks"))
        assertTrue(pills.contains("AuraMusicRequestCard(modifier = Modifier.weight(1f).tvRemembers(memory, \"home_request\"), tv = true)") && !pills.contains("Lazy"))
        assertTrue(pills.contains("places.forEach { TvPlacePill("))
        // The backdrop goes back to the day's artist from anywhere on the page, «Pedir música» too.
        assertTrue(page.contains("onFocusChanged { if (it.hasFocus) onFocused() }"))
        assertTrue(home.contains("onFocused = { heroSeed?.let { focus.value = it }; chosen = false },"))
        // Back returns to the place, not to the last card.
        assertTrue(pills.contains("Modifier.weight(1f).tvRemembers(memory, it.key), it.busy)"))
        assertEquals(listOf("a", "b", "c", null), tvDoorCovers(listOf(listOf("a"), listOf("a", "b"), listOf("", null, "b", "c"), emptyList())))
        assertEquals("one cover only: repeated rather than bare", listOf("a", "a"), tvDoorCovers(listOf(listOf("a"), listOf("a"))))
        // Every place of the Aura Inicio's quick access is still there, with its own route and tap.
        for (route in listOf("auto_playlist/liked", "auto_playlist/downloaded", "top_playlist/\$topSize")) {
            assertTrue(route, home.contains("navController.navigate(\"$route\")"))
        }
        assertTrue(home.contains("ActionLog.tap(ActionId.TV_HOME_SURPRISE); onSurprise()"))
        // The pinned lists: in «Destacados para ti» while they are few, on a shelf of their own from then on, never nowhere.
        assertTrue(home.contains("if (pins.size < TV_PINS_OWN_SHELF) {\n            pins.forEach { pin ->"))
        assertTrue(home.contains("if (pins.size >= TV_PINS_OWN_SHELF) {\n                    item(key = \"tv_home_pins\""))
    }

    @Test
    fun `Tu año en Aura is whole on the first page of Inicio`() {
        val page = main("ui/tv/TvHomeTop.kt")
        val hero = page.substringAfter("        hero = {").substringBefore("        shelf = {")
        assertTrue(hero.contains("AuraWrappedHomeCard("))
        assertTrue("in its corner, over nothing", hero.contains("Box(Modifier.align(Alignment.TopEnd)"))
        assertTrue(hero.contains("modifier = Modifier.width(TvWrappedHomeWidth),"))
    }
}
