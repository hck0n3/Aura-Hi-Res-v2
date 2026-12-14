package iad1tya.echo.music.ui

import iad1tya.echo.music.ui.newui.AuraSharedHeroKind
import iad1tya.echo.music.ui.newui.AuraHeroOrigin
import iad1tya.echo.music.ui.newui.auraRichMotion
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1298 (owner 2026-12-14): opening an album, a list or an artist, the tapped cover grows into the page's header and goes
 * back on Atrás. Only with the rich motion on (not lean, not «Quitar animaciones» / battery saver, not TV / car); Buscar never
 * (row 1024); with the switch off, Ronda 5's Inicio → Álbum hero exactly as it was.
 */
class AuraHeroTransitionGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the rich motion is on only with nothing asking for less`() {
        assertTrue(auraRichMotion(lean = false, reducedMotion = false, tvOrCar = false))
        assertFalse(auraRichMotion(lean = true, reducedMotion = false, tvOrCar = false))
        assertFalse(auraRichMotion(lean = false, reducedMotion = true, tvOrCar = false))
        assertFalse(auraRichMotion(lean = false, reducedMotion = false, tvOrCar = true))
    }

    @Test
    fun `each kind has its own key and the album keeps Ronda 5's`() {
        assertEquals("aura-album-cover-MPREb1", AuraSharedHeroKind.Album.key("MPREb1"))
        assertEquals("aura-playlist-cover-PL1", AuraSharedHeroKind.Playlist.key("VLPL1"))
        assertEquals(AuraSharedHeroKind.Playlist.key("PL1"), AuraSharedHeroKind.Playlist.key("VLPL1"))
        assertEquals("aura-artist-cover-UC1", AuraSharedHeroKind.Artist.key("UC1"))
    }

    @Test
    fun `only the pressed cover of a key takes part`() {
        assertTrue("nothing pressed yet: every cover", AuraHeroOrigin.takesPart(null, "k", 1L))
        assertTrue("another key was pressed", AuraHeroOrigin.takesPart("other" to 2L, "k", 1L))
        assertTrue("this very cover", AuraHeroOrigin.takesPart("k" to 1L, "k", 1L))
        assertFalse("a second cover of the same key", AuraHeroOrigin.takesPart("k" to 2L, "k", 1L))
    }

    @Test
    fun `the switch is read once and gates every new origin and header`() {
        val activity = main("MainActivity.kt")
        assertTrue(activity.contains("iad1tya.echo.music.ui.newui.LocalAuraRichMotion provides auraRichMotion,"))
        assertTrue(activity.contains("tvOrCar = tvShell || richTvOrCar,"))
        val hero = main("ui/newui/AuraSharedTransition.kt")
        // Row 395 and Ronda 5's own path, untouched.
        assertTrue(hero.contains("if (iad1tya.echo.music.utils.rememberLeanMode()) return this"))
        val origin = hero.substringAfter("fun Modifier.auraSharedCoverElement(").substringBefore("\n}\n")
        assertTrue(origin.contains("if (!LocalAuraRichMotion.current) return this"))
        val header = hero.substringAfter("fun Modifier.auraSharedHeaderElement(").substringBefore("\n}\n")
        assertTrue(header.contains("if (!LocalAuraRichMotion.current) return if (kind == AuraSharedHeroKind.Album) auraSharedAlbumCoverElement(id) else this"))
        // The pressed cover is noted on the way down without consuming anything.
        assertTrue(hero.contains("awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)"))
        assertTrue(hero.contains("LocalSharedTransitionScope provides sharedTransitionScope.takeIf { enabled },"))
    }

    @Test
    fun `the new pages publish the transition only with the switch, and Buscar never`() {
        val nav = main("ui/screens/NavigationBuilder.kt")
        val gated = "ProvideNavSharedTransition(sharedTransitionScope, this, enabled = iad1tya.echo.music.ui.newui.LocalAuraRichMotion.current)"
        for (host in listOf("NovedadesScreenHost(navController)", "LibraryScreenHost(navController)", "ArtistScreenHost(navController, scrollBehavior)",
            "OnlinePlaylistScreenHost(navController, scrollBehavior)", "LocalPlaylistScreenHost(navController, scrollBehavior)")) {
            val at = nav.indexOf(host)
            assertTrue(host, nav.substring(maxOf(0, at - 160), at).contains(gated))
        }
        val search = nav.substringAfter("composable(Screens.Search.route) {").substringBefore("composable(Screens.Library.route)")
        assertFalse(search.contains("ProvideNavSharedTransition"))
        val results = nav.substringAfter("route = \"search/{query}\",").substringBefore("    composable(")
        assertFalse(results.contains("ProvideNavSharedTransition"))
        assertTrue(main("ui/newui/AuraSearchDetailPane.kt").contains("heroCover = false,"))
    }

    @Test
    fun `covers are origins and headers are destinations`() {
        val card = main("ui/newui/AuraHomeScreen.kt").substringAfter("internal fun AuraTypedYtCoverCard(")
        assertTrue(card.contains("imageModifier = if (heroCover && imageModifier === Modifier) Modifier.auraSharedYtItemCover(item) else imageModifier,"))
        val tabs = main("ui/newui/AuraLibraryTabs.kt")
        assertTrue(tabs.contains("coverModifier = Modifier.auraSharedCoverElement(AuraSharedHeroKind.Album, album.id),"))
        assertTrue(tabs.contains("coverModifier = Modifier.auraSharedCoverElement(AuraSharedHeroKind.Artist, artist.id),"))
        assertTrue(tabs.contains("coverModifier = Modifier.auraSharedCoverElement(AuraSharedHeroKind.Playlist, playlist.playlist.browseId ?: playlist.id),"))
        val album = main("ui/newui/AuraAlbumScreen.kt")
        assertEquals(2, album.split("Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Album, album.album.id)").size - 1)
        assertFalse("the album page is never an origin of itself", album.contains("auraSharedAlbumCoverElement("))
        assertTrue(main("ui/newui/AuraOnlinePlaylistScreen.kt").split("Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Playlist, playlist.id)").size - 1 == 2)
        assertTrue(main("ui/newui/AuraBitChordReleaseLocalList.kt").contains("sleeveModifier = Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Playlist, playlist.playlist.browseId ?: playlist.playlist.id),"))
        assertTrue(main("ui/newui/AuraLocalPlaylistScreen.kt").contains("coverModifier = Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Playlist, playlist.playlist.browseId ?: playlist.playlist.id),"))
        val artist = main("ui/newui/AuraArtistScreen.kt")
        assertTrue(artist.contains("photoModifier = Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Artist, viewModel.artistId),"))
        assertTrue(artist.contains("coverModifier = Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Artist, viewModel.artistId),"))
        // The artist's photo flies with its scrim and its dissolve: the modifier sits before them on the photo's box.
        val header = main("ui/newui/AuraBitChordArtist.kt").substringAfter("internal fun AuraBitChordArtistHeader(").substringBefore("\n}\n")
        assertTrue(header.indexOf(".then(photoModifier)") in 0 until header.indexOf(".auraHeroDissolve("))
    }
}
