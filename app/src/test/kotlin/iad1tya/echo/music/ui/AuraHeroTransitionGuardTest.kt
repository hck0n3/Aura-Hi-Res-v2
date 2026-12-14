package iad1tya.echo.music.ui

import iad1tya.echo.music.ui.newui.AuraSharedHeroKind
import iad1tya.echo.music.ui.newui.AuraHeroOrigin
import iad1tya.echo.music.ui.newui.AuraRichMotionValues
import iad1tya.echo.music.ui.newui.auraHeroClick
import iad1tya.echo.music.ui.newui.auraRichMotion
import androidx.compose.ui.Modifier
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
    fun `only the clicked cover takes part, and only while its page lives`() {
        val k1 = AuraHeroOrigin.Flight("k", 1L)
        val k2 = AuraHeroOrigin.Flight("k", 2L)
        val other = AuraHeroOrigin.Flight("other", 1L)
        // Review: nothing pressed and no page opened by a press — no cover at all (Inicio ⇄ Biblioteca, «Ir al álbum»).
        assertFalse("nothing pressed: no cover", AuraHeroOrigin.originTakesPart(null, emptyList(), k1))
        assertFalse("another key was pressed", AuraHeroOrigin.originTakesPart(other, emptyList(), k1))
        assertTrue("this very cover", AuraHeroOrigin.originTakesPart(k1, emptyList(), k1))
        assertFalse("a second cover of the same key", AuraHeroOrigin.originTakesPart(k1, emptyList(), k2))
        assertTrue("the way back to the cover that opened the page", AuraHeroOrigin.originTakesPart(null, listOf(k1), k1))
        assertFalse("the way back is that cover's only", AuraHeroOrigin.originTakesPart(null, listOf(k1), k2))
        // The live state: a page opened by a cover keeps it in its flight until it goes.
        AuraHeroOrigin.opened(k1)
        try {
            assertTrue(AuraHeroOrigin.originEnabled(k1))
            assertFalse(AuraHeroOrigin.originEnabled(k2))
        } finally {
            AuraHeroOrigin.closed(k1)
        }
        assertFalse("its page gone, the cover is quiet again", AuraHeroOrigin.originEnabled(k1))
        AuraHeroOrigin.opened(null)
        assertFalse("a page opened without a press flies nothing", AuraHeroOrigin.originEnabled(k1))
    }

    @Test
    fun `a header flies only on the page a press of its key opened`() {
        assertFalse("no press opened the page", AuraHeroOrigin.headerTakesPart(null, "k"))
        assertTrue(AuraHeroOrigin.headerTakesPart(AuraHeroOrigin.Flight("k", 7L), "k"))
        assertFalse("a press of another key", AuraHeroOrigin.headerTakesPart(AuraHeroOrigin.Flight("other", 7L), "k"))
        assertTrue("the next frame", AuraHeroOrigin.pressIsFresh(atMs = 1_000L, nowMs = 1_016L))
        assertTrue(AuraHeroOrigin.pressIsFresh(atMs = 1_000L, nowMs = 1_000L + AuraRichMotionValues.HERO_PRESS_VALID_MS))
        assertFalse("a click that opened nothing", AuraHeroOrigin.pressIsFresh(atMs = 1_000L, nowMs = 1_001L + AuraRichMotionValues.HERO_PRESS_VALID_MS))
        assertFalse(AuraHeroOrigin.pressIsFresh(atMs = 2_000L, nowMs = 1_000L))
    }

    @Test
    fun `a card without a hero cover keeps its own click`() {
        val click: () -> Unit = {}
        assertSame("Buscar or the switch off: the very same click", click, auraHeroClick(Modifier, click))
        assertNull(auraHeroClick(Modifier, null))
    }

    @Test
    fun `the press is recorded in the card's click, never on the way down`() {
        val hero = main("ui/newui/AuraSharedTransition.kt")
        assertFalse("a scroll starting on a cover must not record it", hero.contains("pointerInput"))
        assertFalse(hero.contains("awaitFirstDown"))
        val origin = hero.substringAfter("private fun Modifier.auraSharedOrigin(").substringBefore("\n}\n")
        assertTrue(origin.contains("this@auraSharedOrigin.then(AuraHeroOriginMark(origin)).sharedBounds("))
        assertTrue(origin.contains("rememberSharedContentState(key, origin),"))
        assertTrue(hero.contains("get() = AuraHeroOrigin.originEnabled(flight)"))
        val header = hero.substringAfter("fun Modifier.auraSharedHeaderElement(").substringBefore("\n}\n")
        assertTrue(header.contains("if (!AuraHeroOrigin.headerTakesPart(LocalAuraHeroOpenedBy.current, kind.key(id))) return this"))
        val provider = hero.substringAfter("fun ProvideNavSharedTransition(").substringBefore("\n}\n")
        assertTrue(provider.contains("val openedBy = rememberSaveable { mutableStateOf(if (rich) AuraHeroOrigin.fresh(SystemClock.uptimeMillis()) else null) }.value"))
        assertTrue(provider.contains("AuraHeroOrigin.opened(openedBy)"))
        assertTrue(provider.contains("onDispose { AuraHeroOrigin.closed(openedBy) }"))
        assertTrue(provider.contains("LocalAuraHeroOpenedBy provides openedBy,"))
        // Every card that carries an origin cover: the click (finger on the cover or the title, TalkBack, keyboard) records it.
        val content = main("ui/newui/AuraContent.kt")
        val card = content.substringAfter("fun AuraCoverCard(").substringBefore("\n}\n")
        assertTrue(card.contains("val openClick = auraHeroClick(imageModifier, onClick)"))
        assertTrue(card.contains("onClick = { openClick?.invoke() },"))
        val row = content.substringAfter("fun AuraSongRow(").substringBefore("\n}\n")
        assertTrue(row.contains("val openClick = auraHeroClick(artworkModifier, onClick)"))
        assertTrue(row.contains("onClick = openClick,"))
    }

    @Test
    fun `the artist's live header is the destination on a phone and in two columns`() {
        val artist = main("ui/newui/AuraArtistScreen.kt")
        // BitChord's artist header is off (`val bitChord = false`): the phone and the two-column page draw AuraArtistHero.
        val call = artist.substringAfter("                        AuraArtistHero(\n").substringBefore("\n                        )\n")
        assertTrue(call.contains("photoModifier = Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Artist, viewModel.artistId),"))
        val hero = artist.substringAfter("private fun AuraArtistHero(").substringBefore("\n}\n")
        val at = hero.indexOf(".then(photoModifier)")
        assertTrue("on the photo's whole box", at > hero.indexOf(".aspectRatio(ratio)"))
        assertTrue("before its parallax", at < hero.indexOf(".graphicsLayer {"))
        assertTrue("before its dissolve", at < hero.indexOf(".auraHeroDissolve()"))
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
