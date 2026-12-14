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

    @Test
    fun `a header meets only the very cover that opened its page`() {
        // Row 1298 second review: one album open from Biblioteca and from Novedades (a tab swaps the two pages): two origins, two keys.
        assertEquals("k@7", AuraHeroOrigin.sharedKey("k", 7L))
        assertFalse(AuraHeroOrigin.sharedKey("k", 1L) == AuraHeroOrigin.sharedKey("k", 2L))
        assertFalse(AuraHeroOrigin.sharedKey("k", 1L) == AuraHeroOrigin.sharedKey("other", 1L))
        val hero = main("ui/newui/AuraSharedTransition.kt")
        val origin = hero.substringAfter("private fun Modifier.auraSharedOrigin(").substringBefore("\n}\n")
        assertTrue(origin.contains("val key = AuraHeroOrigin.sharedKey(coverKey, place)"))
        val header = hero.substringAfter("fun Modifier.auraSharedHeaderElement(").substringBefore("\n}\n")
        assertTrue(header.contains("return auraHeroDestination(sharedTransitionScope, animatedVisibilityScope, openedBy)"))
        val destination = hero.substringAfter("private fun Modifier.auraHeroDestination(").substringBefore("\n}\n")
        assertTrue(destination.contains("rememberSharedContentState(key = AuraHeroOrigin.sharedKey(openedBy.key, openedBy.place)),"))
        val provisional = hero.substringAfter("fun Modifier.auraSharedOpeningElement(").substringBefore("\n}\n")
        assertTrue(provisional.contains("return auraHeroDestination(sharedTransitionScope, animatedVisibilityScope, opening)"))
    }

    @Test
    fun `the press carries the tapped picture, outside the origin's identity`() {
        val pictured = AuraHeroOrigin.Flight("k", 1L).also { it.picture = AuraHeroOrigin.Picture("https://x/y", 512, listArt = false) }
        assertEquals("the picture is not part of which cover it is", AuraHeroOrigin.Flight("k", 1L), pictured)
        assertTrue(AuraHeroOrigin.opensKind(AuraHeroOrigin.Flight(AuraSharedHeroKind.Artist.key("UC1"), 1L), AuraSharedHeroKind.Artist))
        assertFalse(AuraHeroOrigin.opensKind(AuraHeroOrigin.Flight(AuraSharedHeroKind.Album.key("MPREb1"), 1L), AuraSharedHeroKind.Artist))
        assertTrue(AuraHeroOrigin.opensKind(AuraHeroOrigin.Flight(AuraSharedHeroKind.Playlist.key("VLPL1"), 1L), AuraSharedHeroKind.Playlist))
        val hero = main("ui/newui/AuraSharedTransition.kt")
        assertTrue(hero.contains("fun press() = AuraHeroOrigin.press(flight.copy().also { it.picture = picture })"))
        val opening = hero.substringAfter("internal fun auraHeroOpening(").substringBefore("\n}\n")
        assertTrue("the switch off: today's loading state", opening.contains("if (!LocalAuraRichMotion.current || LocalSharedTransitionScope.current == null || LocalNavAnimatedVisibilityScope.current == null) {"))
        val content = main("ui/newui/AuraContent.kt")
        val card = content.substringAfter("fun AuraCoverCard(").substringBefore("\n}\n")
        assertTrue(card.contains("auraHeroPicture(imageModifier, thumbnailUrl, decodeTo, listArt, generated != null)\n    val openClick = auraHeroClick(imageModifier, onClick)"))
        val row = content.substringAfter("fun AuraSongRow(").substringBefore("\n}\n")
        assertTrue(row.contains("auraHeroPicture(artworkModifier, thumbnailUrl, 256, listArt, generated != null)\n    val openClick = auraHeroClick(artworkModifier, onClick)"))
    }

    @Test
    fun `an artist or a list page a press opened shows the tapped picture while it loads`() {
        val artist = main("ui/newui/AuraArtistScreen.kt")
        val skeleton = artist.substringAfter("item(key = \"aura_artist_skeleton\", contentType = \"aura_artist_skeleton\") {").substringBefore("ShimmerHost {")
        assertTrue(skeleton.contains("val opening = auraHeroOpening(AuraSharedHeroKind.Artist)?.takeIf { !wideTop && rememberAuraDetailHeaderWidth() == null }"))
        assertTrue(skeleton.contains("AuraArtistOpeningPhoto(opening, ratio = if (artistEditorial) AURA_ARTIST_EDITORIAL_PHOTO_RATIO else 1f)"))
        assertTrue("no press: the skeleton of today", skeleton.contains("} else {\n                            Spacer(Modifier.height(auraStatusBarPadding() + 56.dp))\n                        }"))
        val photo = artist.substringAfter("private fun AuraArtistOpeningPhoto(").substringBefore("\n}\n")
        assertTrue(photo.contains(".aspectRatio(ratio)\n                .auraSharedOpeningElement(opening)\n                .auraHeroDissolve(),"))
        assertTrue(photo.contains("decodeTo = picture.decodeTo,"))
        assertTrue(photo.contains("listArt = picture.listArt,"))
        val list = main("ui/newui/AuraOnlinePlaylistScreen.kt")
        val loading = list.substringAfter("item(key = \"aura_op_loading\", contentType = \"aura_op_loading\") {").substringBefore("item(key = \"aura_op_error\"")
        assertTrue(loading.contains("val opening = auraHeroOpening(AuraSharedHeroKind.Playlist)\n                            ?.takeIf { bitChordRelease && rememberAuraDetailHeaderWidth() == null }"))
        assertTrue(loading.contains(".padding(top = if (underHeader) 24.dp else 120.dp, bottom = 32.dp),"))
        assertTrue("no press: the spinner of today", loading.contains("} else {\n                            spinner(false)\n                        }"))
        val header = list.substringAfter("private fun AuraOnlinePlaylistOpeningHeader(").substringBefore("\n}\n")
        assertTrue(header.contains("sleeveModifier = Modifier.auraSharedOpeningElement(opening),"))
        assertTrue(header.contains("decodeTo = picture.decodeTo,"))
        assertTrue(header.contains("listArt = picture.listArt,"))
    }

    @Test
    fun `a similar artist's photo is an origin`() {
        val card = main("ui/newui/AuraArtistItemsScreen.kt").substringAfter("internal fun AuraSimilarArtistCard(").substringBefore("\n}\n")
        assertTrue(card.contains("imageModifier = Modifier.auraSharedCoverElement(AuraSharedHeroKind.Artist, item.id),"))
    }

    @Test
    fun `the real header takes over from the provisional one without an empty frame`() {
        // Row 1298 third review: the press's picture (the provisional header's very request, from the caches only) stays over the
        // real cover until that one's own picture is on screen; nothing of it without a press.
        val hero = main("ui/newui/AuraSharedTransition.kt")
        val handover = hero.substringAfter("internal fun AuraHeroOpeningPicture(").substringBefore("\n}\n")
        assertTrue(handover.contains("decodeTo = picture.decodeTo,") && handover.contains("listArt = picture.listArt,"))
        assertTrue("never the network (rows 989/993)", handover.contains("cacheOnly = true,"))
        val content = main("ui/newui/AuraContent.kt")
        val image = content.substringAfter("fun AuraStableCoverImage(").substringBefore("/** Upgrade ytimg URLs")
        assertTrue(image.contains("cacheOnly: Boolean = false,"))
        assertEquals(2, image.split(".apply { if (cacheOnly) networkCachePolicy(coil3.request.CachePolicy.DISABLED) }").size - 1)
        val cover = content.substringAfter("fun AuraCover(").substringBefore("\n}\n")
        assertTrue(cover.contains("onShown: (() -> Unit)? = null,"))
        assertTrue(cover.contains("listArt = listArt,\n                onShown = onShown,"))
        val sleeve = main("ui/newui/AuraBitChordRelease.kt").substringAfter("internal fun AuraReleaseSleeveCover(").substringBefore("\n}\n")
        assertTrue(sleeve.contains("onShown = onShown,"))
        val artist = main("ui/newui/AuraArtistScreen.kt")
        val call = artist.substringAfter("                        AuraArtistHero(\n").substringBefore("\n                        )\n")
        assertTrue(call.contains("openingPicture = auraHeroOpening(AuraSharedHeroKind.Artist)?.picture,"))
        val photo = artist.substringAfter("private fun AuraArtistHero(").substringBefore("\n}\n")
        assertTrue(photo.contains("onShown = if (openingPicture != null) ({ photoShown = true }) else null,"))
        assertTrue(photo.contains("overlay = if (openingPicture != null && !photoShown) ({ AuraHeroOpeningPicture(openingPicture, Modifier.fillMaxSize()) }) else null,"))
        val list = main("ui/newui/AuraOnlinePlaylistScreen.kt")
        val item = list.substringAfter("item(key = \"aura_op_header\", contentType = \"aura_op_header\") {").substringBefore("item(key = ")
        assertTrue(item.contains("val openingPicture = auraHeroOpening(AuraSharedHeroKind.Playlist)?.picture"))
        assertTrue("no fade in from nothing after a press; the fade of today otherwise",
            item.contains("modifier = if (openingPicture != null) Modifier.animateItem(fadeInSpec = null) else Modifier.animateItem(),"))
        val header = list.substringAfter("private fun AuraOnlinePlaylistHeader(").substringBefore("\n}\n")
        assertTrue(header.contains("onShown = if (openingPicture != null) ({ sleeveShown = true }) else null,"))
        assertTrue(header.contains("overlay = if (openingPicture != null && !sleeveShown) ({ AuraHeroOpeningPicture(openingPicture, Modifier.fillMaxSize()) }) else null,"))
    }

    @Test
    fun `each annotation and each KDoc sits on its own function`() {
        val list = main("ui/newui/AuraOnlinePlaylistScreen.kt")
        assertTrue(list.contains("@OptIn(ExperimentalHazeApi::class)\n@Composable\nprivate fun AuraOnlinePlaylistHeader("))
        assertFalse(list.contains("@OptIn(ExperimentalHazeApi::class)\n/**"))
        val artist = main("ui/newui/AuraArtistScreen.kt")
        assertTrue(artist.contains("fades without recomposing, which is what keeps scrolling an artist off the thermal budget.\n */\n@OptIn(ExperimentalHazeApi::class)\n@Composable\nprivate fun AuraArtistHero("))
        assertTrue(artist.contains("which the photo takes over when it arrives.\n */\n@Composable\nprivate fun AuraArtistOpeningPhoto("))
    }
}
