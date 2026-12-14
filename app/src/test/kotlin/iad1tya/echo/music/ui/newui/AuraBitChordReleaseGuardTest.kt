package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 1030 (beta 6, owner 2026-12-09): the album, EP, single and list pages of the new design are BitChord's
 * album / playlist detail page (DetailScreen.kt, non-artist path) — the big sleeve, title, credit, «meta», the action
 * row, BitChord's track rows, «Acerca de» — under the shared floating bar and top blur of row 1026. Source guards (no
 * Android SDK in the unit job): the release look only exists behind the switch (switch off, TV and car keep today's
 * page), every Aura function the pages had is still mounted, and the local list keeps the smart-mix rule of row 897.
 */
class AuraBitChordReleaseGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun count(text: String, literal: String) = Regex(Regex.escape(literal)).findAll(text).count()

    private val pages = listOf(
        "ui/newui/AuraAlbumScreen.kt",
        "ui/newui/AuraOnlinePlaylistScreen.kt",
        "ui/newui/AuraCollectionScreens.kt",
        "ui/newui/AuraLocalPlaylistScreen.kt",
        "ui/newui/AuraExternalListScreen.kt",
    )

    @Test
    fun `the release look sits behind the new design's gate, so switch off, TV and car keep today's page`() {
        val chrome = main("ui/newui/AuraBitChordChrome.kt")
        assertTrue(chrome.contains("internal fun auraBitChordChrome(): Boolean = LocalAuraInterFace.current && !LocalAuraKeepTodayFace.current"))
        val release = main("ui/newui/AuraBitChordRelease.kt")
        assertTrue("off by default", release.contains("internal val LocalAuraBitChordRelease = staticCompositionLocalOf { false }"))
        // Row 1044 (owner 2026-12-09, «estos estilos me gustan más… mismo diseño, botones de cristal»): album, YouTube Music
        // list, own list and Spotify / Apple list keep their own layout in the new design; review of row 1044: the collections
        // (Me gusta, Descargadas, Más escuchadas, Caché, automatic lists) too, so his lists and «Me gusta» look alike.
        // Row 1049 (owner 2026-12-09, beta8: albums, EPs and singles «tal cual como se muestran en BitChord»): the album page
        // (album, EP, single) is BitChord's release page again in the new design — exactly one redirect, behind the gate; the
        // lists and collections keep row 1044's own layout.
        // Row 1080 (owner 2026-12-12, «Todas las listas» with the album's sleeve): every list and collection is the release
        // page again in the new design — exactly one redirect each, behind the gate.
        for (page in pages) {
            val src = main(page)
            val expected = 1
            assertEquals(page, expected, count(src, "if (auraBitChordChrome() && !LocalAuraBitChordRelease.current) {"))
            assertEquals(page, expected, count(src, "CompositionLocalProvider(LocalAuraBitChordRelease provides true)"))
        }
        val album = main("ui/newui/AuraAlbumScreen.kt").substringAfter("fun AuraAlbumScreen(").substringBefore("val bitChordRelease = LocalAuraBitChordRelease.current")
        assertTrue(album.contains("if (auraBitChordChrome() && !LocalAuraBitChordRelease.current) {\n        androidx.compose.runtime.CompositionLocalProvider(LocalAuraBitChordRelease provides true) {\n            AuraAlbumScreen(navController, scrollBehavior, viewModel)\n        }\n        return\n    }"))
    }

    @Test
    fun `every page mounts the shared floating bar over its own top blur`() {
        for (page in pages) {
            val src = main(page)
            // Row 1064 (owner 2026-12-10, beta9: the top blur «no debería quitarse» on scroll): the lists also hand it the page's
            // haze on the phone with the new design (AuraListTopBlurAndTitleGuardTest); the album keeps exactly its own line.
            val haze = if (page.endsWith("AuraAlbumScreen.kt")) {
                "val fadeHaze = if (bitChordRelease) rememberAuraTopFadeHazeState(phoneDetail = auraDetailTopFadeOn()) else null"
            } else {
                "val fadeHaze = if (bitChordRelease || topFadeOn) rememberAuraTopFadeHazeState(phoneDetail = topFadeOn || bitChordRelease && auraDetailTopFadeOn()) else null"
            }
            assertTrue(page, src.contains(haze))
            assertTrue(page, src.contains(".auraTopFadeSource(fadeHaze)"))
            // The album hands it through the moving-sleeve rule (test below); every other page directly.
            val handed = if (page.endsWith("AuraAlbumScreen.kt")) "else fadeHaze," else "topFadeHaze = fadeHaze,"
            assertTrue(page, src.contains(handed))
        }
        val album = main("ui/newui/AuraAlbumScreen.kt")
        val bar = album.substringAfter("internal fun AuraDetailTopBar(").substringBefore("\n}\n")
        assertTrue(bar.indexOf("if (LocalAuraBitChordRelease.current) {") < bar.indexOf("AuraReleaseTopChrome("))
        val chrome = main("ui/newui/AuraBitChordRelease.kt").substringAfter("internal fun AuraReleaseTopChrome(").substringBefore("\n}\n")
        assertTrue(chrome.contains("AuraTopFadeBlur("))
        assertTrue(chrome.contains("AuraFrostedTopBar("))
        // Row 1037: the bar no longer brings the title in on scroll. Owner 2026-12-11: scroll is read only for cover blur
        // alpha (in AuraDetailTopBar), never inside the chrome leaf itself.
        assertFalse(chrome.contains("rememberAuraTopChromeScroll("))
        assertTrue(chrome.contains("topFadeAlpha: () -> Float,"))
        assertTrue(bar.contains("val coverFade = rememberAuraTopChromeScroll(listState)"))
        assertTrue(bar.contains("topFadeAlpha = coverFade.topFadeAlpha,"))
        assertTrue("back still logs", chrome.contains("ActionLog.tap(ActionId.ALBUM_BACK)"))
        // Review of 0fa5fd5f: with no header yet (Spotify / Apple list loading, or its error) the bar shows the name.
        assertTrue(bar.contains("showTitle = forceOpaque,"))
        assertTrue(chrome.contains("scrolled = { inSelectMode || currentShowTitle },"))
        assertTrue(main("ui/newui/AuraExternalListScreen.kt").contains("forceOpaque = page == null,"))
    }

    @Test
    fun `a moving sleeve under the top strip is never blurred frame by frame (row 876, rule 7)`() {
        val album = main("ui/newui/AuraAlbumScreen.kt")
        assertTrue(album.contains("val releaseMovingSleeve = bitChordRelease && albumCanvasEnabled &&"))
        assertTrue("two columns: the header's own list", album.contains("val sleeveList = if (headerWidth != null) headerListState else listState"))
        assertTrue(album.contains("derivedStateOf { sleeveList.firstVisibleItemIndex == 0 }"))
        // Second review: also no blur over the loading skeleton's shimmer (rule 7).
        assertTrue(album.contains("topFadeHaze = if (releaseMovingSleeve && sleeveUnderStrip || bitChordRelease && album == null) null else fadeHaze,"))
        assertFalse("no other path hands the strip its haze", album.contains("topFadeHaze = fadeHaze,"))
        // A null state draws BitChord's gradient, never a blur.
        val blur = main("ui/newui/AuraFrostedTopBar.kt").substringAfter("fun AuraTopFadeBlur(").substringBefore("\n}\n")
        assertTrue(blur.contains("if (auraTopFadeGlassOn(phoneDetail) && hazeState != null) {"))
    }

    @Test
    fun `BitChord's measurements`() {
        val release = main("ui/newui/AuraBitChordRelease.kt")
        for (line in listOf(
            "private const val SLEEVE_FRACTION = 0.76f",
            "private const val SLEEVE_MAX_HEIGHT = 0.5f",
            "private val SleeveShape = RoundedCornerShape(12.dp)",
            "internal val AuraReleaseButtonSize = 50.dp",
            "private val ReleaseActionGap = 14.dp",
            "private val ReleaseActionsMaxWidth = 420.dp",
            "internal val AuraReleaseRowGutter = 16.dp",
            "private val RowArt = 52.dp",
            "internal val AuraReleaseAboutGutter = 22.dp",
        )) assertTrue(line, release.contains(line))
        // The release row leads with the explicit badge too (registry 978).
        val row = release.substringAfter("internal fun AuraBitChordTrackRow(").substringBefore("\n}\n")
        assertTrue(row.contains("badge = if (explicit) ({ AuraExplicitBadge() }) else null,"))
        // Review of 0fa5fd5f: the current row is tinted (BitChord's accent) and TalkBack hears «Reproduciendo».
        assertTrue(row.contains("isActive -> AuraPalette.Teal"))
        assertTrue(row.contains("val nowPlaying = stringResource(R.string.now_playing)"))
        // Second review: «Reproduciendo» only while it plays, not while paused.
        assertTrue(row.contains(".then(if (isActive && isPlaying) Modifier.semantics { stateDescription = nowPlaying } else Modifier)"))
    }

    @Test
    fun `nothing the pages had is lost - download, search, menu and save are still there`() {
        val album = main("ui/newui/AuraAlbumScreen.kt")
        assertTrue("download moves to the bar and its sheet to the screen", album.contains("showReleaseDownloadSheet = true"))
        assertTrue(album.contains("ActionLog.tap(ActionId.ALBUM_DOWNLOAD)"))
        val header = album.substringAfter("private fun AuraAlbumReleaseHeader(").substringBefore("\n}\n")
        assertTrue("library toggle", header.contains("R.string.add_to_library"))
        assertTrue("Aleatorio mejorado", header.contains("EnhancedShuffleChip("))
        // Review of 0fa5fd5f: several artists = one link each, on a line that wraps (an ellipsis hid the later links).
        assertTrue(header.contains("withLink(LinkAnnotation.Clickable(artist.id)"))
        assertTrue(header.contains("creditWraps = album.artists.size > 1,"))
        val releaseHeader = main("ui/newui/AuraBitChordRelease.kt").substringAfter("internal fun AuraBitChordReleaseHeader(").substringBefore("\n}\n")
        assertTrue(releaseHeader.contains("maxLines = if (creditWraps) Int.MAX_VALUE else 1,"))

        for (page in listOf("ui/newui/AuraOnlinePlaylistScreen.kt", "ui/newui/AuraCollectionScreens.kt",
            "ui/newui/AuraLocalPlaylistScreen.kt", "ui/newui/AuraExternalListScreen.kt")) {
            val src = main(page)
            assertTrue("$page: búsqueda dentro de la lista", src.contains("AuraBitChordSearchField("))
            assertTrue("$page: la cabecera sigue mientras se busca", src.contains("!isSearching || bitChordRelease"))
        }
        val online = main("ui/newui/AuraOnlinePlaylistScreen.kt")
        assertTrue(online.contains("releaseSheetSongs = "))
        val external = main("ui/newui/AuraExternalListScreen.kt")
        assertTrue(external.contains("ActionLog.tap(ActionId.ARTITEMS_LIST_DOWNLOAD)"))
        assertTrue("a list that cannot be saved dims the button, it does not drop it", external.contains("enabled = saved != null"))
    }

    @Test
    fun `search from the bar focuses the field once it is attached, never from the screen`() {
        // Review of 0fa5fd5f: the field is a list item, so a screen-level requestFocus ran before it was composed (or
        // while it was off-screen): no keyboard, or «FocusRequester is not initialized».
        val field = main("ui/newui/AuraBitChordRelease.kt").substringAfter("internal fun AuraBitChordSearchField(").substringBefore("\n}\n")
        assertTrue(field.contains("LaunchedEffect(focusPending) {"))
        assertTrue(field.contains("runCatching { focusRequester.requestFocus() }"))
        assertTrue("once: a scroll back does not raise the keyboard again", field.contains("onFocusHandled()"))
        for (page in listOf("ui/newui/AuraOnlinePlaylistScreen.kt", "ui/newui/AuraCollectionScreens.kt",
            "ui/newui/AuraLocalPlaylistScreen.kt", "ui/newui/AuraExternalListScreen.kt")) {
            val src = main(page)
            assertTrue(page, src.contains("if (isSearching && !bitChordRelease) focusRequester.requestFocus()"))
            assertTrue(page, src.contains("searchFocusPending = isSearching && bitChordRelease"))
            assertTrue(page, src.contains("focusPending = searchFocusPending,"))
            assertTrue(page, src.contains("onFocusHandled = { searchFocusPending = false },"))
            assertFalse(page, src.contains("LaunchedEffect(isSearching) { if (isSearching) focusRequester.requestFocus() }"))
        }
    }

    @Test
    fun `BitChord's small controls keep a 48 dp touch area and stay on screen`() {
        val release = main("ui/newui/AuraBitChordRelease.kt")
        assertTrue(release.contains("private val ReleaseTouchTarget = 48.dp"))
        val field = release.substringAfter("internal fun AuraBitChordSearchField(").substringBefore("\n}\n")
        assertTrue("close / clear", field.contains(".auraReleaseTouchSquare(30.dp)"))
        assertFalse(field.contains(".size(30.dp)"))
        val header = release.substringAfter("internal fun AuraBitChordReleaseHeader(").substringBefore("\n}\n")
        assertTrue("the artist line", header.contains(".auraReleaseTouchHeight()"))
        for (page in listOf("ui/newui/AuraAlbumScreen.kt", "ui/newui/AuraCollectionScreens.kt")) {
            assertTrue("$page: «Mostrar más»", main(page).contains(".then(if (release) Modifier.auraReleaseTouchHeight() else Modifier)"))
        }
        val row = release.substringAfter("internal fun AuraBitChordTrackRow(").substringBefore("\n}\n")
        assertTrue("⋮ hangs the gutter, not past the screen", row.contains("modifier = Modifier.offset(x = AuraReleaseRowGutter),"))
        assertFalse(row.contains("offset(x = 20.dp)"))
    }

    @Test
    fun `the local list keeps the smart-mix rule - taps ignored while it builds, never disabled`() {
        val src = main("ui/newui/AuraBitChordReleaseLocalList.kt")
        assertEquals(3, count(src, "if (!smartMixBuilding)"))
        assertFalse(src.contains("enabled = !smartMixBuilding"))
        assertTrue(src.contains("busy = smartMixBuilding,"))
        assertTrue(src.contains("onDownload()"))
        val page = main("ui/newui/AuraLocalPlaylistScreen.kt")
        val header = page.substringAfter("private fun AuraLocalPlaylistHeader(")
        assertTrue(header.contains("if (LocalAuraBitChordRelease.current) {\n        AuraLocalPlaylistReleaseHeader("))
        assertTrue("the ⋯ menu rides in the bar", page.contains("ActionLog.tap(ActionId.LPL_MENU)"))
    }

    @Test
    fun `the artist page is not a release page`() {
        assertFalse(main("ui/newui/AuraArtistScreen.kt").contains("LocalAuraBitChordRelease"))
    }
}
