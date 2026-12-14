package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1044 (owner 2026-12-09, with screenshots of the artist, album and Spotify list pages): «estos estilos me gustan
 * más… adapta esos diseños al nuevo estilo con el cristal líquido» — asked: «mismo diseño, botones de cristal» — and «así como
 * muestra los marcos de Spotify en pantalla completa de sus playlists, así mismo las quiero para las de YouTube Music»
 * («portada grande arriba», his own lists too). New design only (Ajustes ▸ Apariencia); switch off, TV and car unchanged.
 * Pinned as source text (no Android SDK in the unit job).
 */
class AuraOwnLayoutGlassGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun count(text: String, literal: String) = Regex(Regex.escape(literal)).findAll(text).count()

    /** The block that the first `{` at or after [opener]'s end opens, up to its matching `}` (no braces in strings there). */
    private fun block(text: String, opener: String): String {
        val at = text.indexOf(opener).also { assertTrue("missing: $opener", it >= 0) }
        val open = text.indexOf('{', at + opener.length - 1)
        var depth = 0
        for (i in open until text.length) {
            when (text[i]) {
                '{' -> depth++
                '}' -> if (--depth == 0) return text.substring(open + 1, i)
            }
        }
        error("unbalanced: $opener")
    }

    @Test
    fun `the new design keeps the artist page's own layout, and every list wears the album's release page`() {
        assertTrue(main("ui/newui/AuraArtistScreen.kt").contains("    val bitChord = false\n"))
        // Row 1080 (owner 2026-12-12, «las portadas de las playlist… con el mismo estilo de las portadas de los álbumes»,
        // «Todas las listas»), reversing row 1044 for the lists: each list page enters the album's release page once, behind
        // the new design's gate. Their own layout below stays for the previous design.
        for (page in listOf(
            "ui/newui/AuraOnlinePlaylistScreen.kt",
            "ui/newui/AuraLocalPlaylistScreen.kt",
            "ui/newui/AuraExternalListScreen.kt",
            "ui/newui/AuraCollectionScreens.kt",
        )) {
            assertEquals(page, 1, count(main(page), "LocalAuraBitChordRelease provides true"))
            assertEquals(page, 1, count(main(page), "if (auraBitChordChrome() && !LocalAuraBitChordRelease.current) {"))
        }
        // Row 1049 (owner 2026-12-09, beta8): albums, EPs and singles are BitChord's release page again in the new design, once,
        // behind the new design's gate (pinned in AuraBitChordReleaseGuardTest).
        val albumPage = main("ui/newui/AuraAlbumScreen.kt")
        assertEquals(1, count(albumPage, "LocalAuraBitChordRelease provides true"))
        assertEquals(1, count(albumPage, "if (auraBitChordChrome() && !LocalAuraBitChordRelease.current) {"))
        // The collections' own header: the big cover at the top (phone), the name, the count and duration, the buttons.
        val collectionHeader = main("ui/newui/AuraCollectionScreens.kt").substringAfter("internal fun AuraCollectionHeader(")
            .substringBefore("internal fun AuraCollectionCover(")
        assertTrue(collectionHeader.contains("AuraAlbumHero(") && collectionHeader.contains("listState = listState,"))
        for (id in listOf("COLL_PLAY", "COLL_SEARCH", "COLL_MORE")) {
            assertTrue(id, collectionHeader.contains("ActionLog.tap(ActionId.$id)"))
        }
        assertTrue("shuffle with its memory", collectionHeader.contains("auraStartSongCollectionShuffle(playerConnection, queueTitle, songs, contextId, playedForStart, resetMemory)"))
        // Sort, extra cards, refresh and selection live in the scaffold, outside the header: mounted in both designs.
        val scaffold = main("ui/newui/AuraCollectionScreens.kt").substringAfter("internal fun AuraSongCollectionScaffold(")
            .substringBefore("internal fun auraStartSongCollectionShuffle(")
        assertTrue(scaffold.contains("sortItem") && scaffold.contains("extraItems") && scaffold.contains("pullToRefresh("))

        // The local artist page's «Reproducir» (ART_PLAY) is in the page's own row in the new design.
        val artist = main("ui/newui/AuraArtistScreen.kt")
        assertTrue(artist.contains("val ownRowPlay = localPlay?.takeIf { auraBitChordChrome() }"))
        assertTrue("one primary: Aleatorio is accent only without it", artist.contains("accent = ownRowPlay == null,"))
        // The new design's gate is still the phone's new design only (false on TV, in the car and with the switch off).
        assertTrue(main("ui/newui/AuraBitChordChrome.kt").contains(
            "internal fun auraBitChordChrome(): Boolean = LocalAuraInterFace.current && !LocalAuraKeepTodayFace.current",
        ))
    }

    @Test
    fun `buttons and chips wear BitChord's glass in the new design, the previous surfaces otherwise`() {
        val chrome = main("ui/newui/AuraBitChordChrome.kt")
        val accent = chrome.substringAfter("internal fun Modifier.auraAccentGlassButton(shape: Shape): Modifier =").substringBefore("\n\n")
        assertTrue(accent.contains("background(AuraPalette.PlayButtonGradient, shape)"))
        assertTrue(accent.contains(".auraGlassRim(shape)") && accent.contains(".border(1.dp, RimEdgeColor, shape)"))
        assertFalse("nothing sampled (rule 7)", chrome.contains("hazeChild") || chrome.contains("drawBackdrop"))

        // Reproducir / Radio (and the lists' Reproducir): accent glass in the new design, the gradient as before otherwise.
        val album = main("ui/newui/AuraAlbumScreen.kt")
        val collections = main("ui/newui/AuraCollectionScreens.kt")
        assertEquals(1, count(album, "if (accent && auraBitChordChrome()) {\n                    // Row 1044: the main button as accent glass in the new design.\n                    Modifier.auraAccentGlassButton(AuraShapes.Pill)"))
        assertEquals(2, count(collections, "if (accent && auraBitChordChrome()) {"))
        assertEquals(1, count(collections, "Modifier.auraAccentGlassButton(AuraShapes.Pill)"))
        assertEquals(1, count(collections, "Modifier.auraAccentGlassButton(shape)"))
        assertEquals(1, count(album, "} else if (accent) {\n                    Modifier.background(AuraPalette.PlayButtonGradient)"))
        assertEquals(2, count(collections, "} else if (accent) {\n                    Modifier.background(AuraPalette.PlayButtonGradient)"))
        // The other buttons (Suscrito, Aleatorio, ♥, download, search, ⋯, shuffle) keep row 1024's glass.
        assertEquals(2, count(album, "auraRimButton("))
        assertEquals(2, count(collections, "auraRimButton("))

        // The artist's counts: the top controls' glass (BitChord's StatChip), the previous pill otherwise.
        val stat = main("ui/newui/AuraArtistScreen.kt").substringAfter("private fun AuraArtistStatChip(").substringBefore("\n}\n")
        assertTrue(stat.contains("if (auraBitChordChrome()) {\n                    Modifier.auraTopControlGlass(AuraShapes.Pill)"))
        assertTrue(stat.contains(".background(AuraPalette.SurfaceFill)") && stat.contains(".border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Pill)"))

        // «Aleatorio mejorado»: glass only where a new-design header asks for it; every other caller keeps the Material pill.
        val chip = main("ui/component/EnhancedShuffleIndicator.kt").substringAfter("fun EnhancedShuffleChip(").substringBefore("\n}\n")
        assertTrue(chip.contains("glass: Boolean = false,"))
        assertTrue(chip.contains("Modifier.auraTopControlGlass(CircleShape)"))
        assertTrue(chip.contains(".background(MaterialTheme.colorScheme.secondaryContainer)"))
        assertTrue(chip.contains("val ink = if (glass) iad1tya.echo.music.ui.newui.AuraPalette.OnGround else MaterialTheme.colorScheme.onSecondaryContainer"))
        for (page in listOf(
            "ui/newui/AuraAlbumScreen.kt",
            "ui/newui/AuraOnlinePlaylistScreen.kt",
            "ui/newui/AuraLocalPlaylistScreen.kt",
            "ui/newui/AuraCollectionScreens.kt",
        )) {
            assertEquals(page, 1, count(main(page), "glass = auraBitChordChrome(),"))
        }
        for (tv in File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty()) {
            assertFalse(tv.name, tv.readText().contains("auraAccentGlassButton("))
        }
    }

    @Test
    fun `no title comes into the pages' top bar on scroll in the new design (row 1037)`() {
        val bar = main("ui/newui/AuraAlbumScreen.kt").substringAfter("internal fun AuraDetailTopBar(").substringBefore("\n}\n")
        assertTrue(bar.contains("val bitChord = auraBitChordChrome()"))
        assertTrue(bar.contains("alpha = if (showChrome && (!bitChord || inSelectMode || forceOpaque)) 1f else 0f"))
    }

    @Test
    fun `YouTube Music and own lists open on the Spotify list page's hero in the new design`() {
        // The Spotify / Apple list page: AuraAlbumHero, the width of the page, then the title.
        val external = main("ui/newui/AuraExternalListScreen.kt").substringAfter("private fun AuraExternalListHeader(")
        assertTrue(external.contains("AuraAlbumHero(") && external.contains("listState = listState,"))

        val online = main("ui/newui/AuraOnlinePlaylistScreen.kt")
        assertTrue(online.contains("val newDesignHero = auraBitChordChrome() && listState != null"))
        val hero = online.substringAfter("if (newDesignHero && listState != null) {").substringBefore("} else if (generated != null) {")
        assertTrue(hero.contains("AuraAlbumHero(") && hero.contains("thumbnailUrl = playlist.thumbnail,"))
        // Row 1049 (owner 2026-12-09, beta8: «se ve horrible… siempre se vea en pantalla completa pero sin el marco»): the big
        // cover header never draws the frame on a list's page in the new design — the list's plain cover.
        assertFalse("never the frame (row 1049)", hero.contains("generated"))
        assertFalse(hero.contains("frameTopBarOpaque") || hero.contains("frameStatusBarInset"))
        assertTrue(hero.contains("listState = listState,"))
        assertTrue(online.contains("listState = if (headerWidth != null) headerListState else lazyListState,"))
        assertTrue(online.contains("if (!newDesignHero) Spacer(Modifier.height(18.dp))"))
        assertTrue(online.contains("if (newDesignHero) append(makeTimeString(totalDuration * 1000L))"))
        assertTrue(online.contains("contentPadding = if (isSearching || bitChordRelease || auraBitChordChrome() && currentPlaylist != null) {"))
        // The previous design keeps the framed card (row 1002) and its own hero.
        assertTrue(online.contains("} else if (generated != null) {\n                // The list's padding already holds the status bar"))
        assertTrue(online.contains("AuraFramedHeaderCard(statusBarInset = false) { side ->"))

        val local = main("ui/newui/AuraLocalPlaylistScreen.kt")
        // Row 1049: the new design never takes the framed card nor the frame; the previous design keeps the card (row 1002).
        assertTrue(local.contains("val newDesignHero = auraBitChordChrome()"))
        assertTrue(local.contains("if (generated != null && !newDesignHero) {\n                    AuraFramedHeaderCard("))
        val localHero = local.substringAfter("if (generated != null && !newDesignHero) {").substringAfter("} else AuraAlbumHero(")
            .substringBefore("\n                info(false)")
        assertFalse("never the frame (row 1049)", localHero.contains("generated"))
        assertFalse(localHero.contains("frameTopBarOpaque") || localHero.contains("frameStatusBarInset"))
        // BitChord / Apple Music: single sleeve (own or first song), never a 2×2 mosaic on the phone hero.
        assertTrue(localHero.contains("thumbnailUrl = coverEditor.displayThumbnail"))
        assertTrue(localHero.contains("?: playlist.thumbnails.firstOrNull(),"))
        assertTrue(localHero.contains("mosaic = null,"))
        assertTrue("✎ kept over the hero", localHero.contains("onClick = coverEditor.onEditCoverClick,") && localHero.contains("overlay = if (editable) {"))

        // Every action of the two lists is still mounted in their headers.
        val onlineHeader = online.substringAfter("private fun AuraOnlinePlaylistHeader(")
        for (id in listOf("OPL_SHUFFLE", "OPL_PLAY", "OPL_SAVE", "OPL_DOWNLOAD", "OPL_SHARE", "OPL_SEARCH", "OPL_MENU")) {
            assertTrue(id, onlineHeader.contains("ActionLog.tap(ActionId.$id)"))
        }
        val localHeader = local.substringAfter("private fun AuraLocalPlaylistHeader(")
        for (id in listOf("LPL_SHUFFLE", "LPL_PLAY", "LPL_SEARCH", "LPL_DOWNLOAD", "LPL_SMART_MIX", "LPL_MENU", "LPL_ENHANCE")) {
            assertTrue(id, localHeader.contains("ActionLog.tap(ActionId.$id)"))
        }
    }

    @Test
    fun `the frame and the edit button are never under the hero's dissolve (review of row 1044)`() {
        val album = main("ui/newui/AuraAlbumScreen.kt")
        val hero = album.substringAfter("internal fun AuraAlbumHero(").substringBefore("\n/**")
        // A framed list leaves before the dissolving box is built: the frame is drawn whole, by AuraWholeFrameHero.
        assertTrue(hero.indexOf("if (generated != null) {\n            AuraWholeFrameHero(") in 0 until hero.indexOf(".auraHeroDissolve(),"))
        assertTrue(hero.contains("return@BoxWithConstraints"))
        // Nothing the caller lays over the hero (the ✎) is inside the masked box: it is a sibling layer on top.
        val masked = block(hero, ".auraHeroDissolve(),\n        ) {")
        assertFalse("overlay inside the dissolve", masked.contains("overlay"))
        assertFalse("no frame inside the dissolve", masked.contains("generated = generated"))
        val over = hero.substringAfter("if (overlay != null && overlayLive) {")
        assertTrue(over.contains("content = overlay,") && over.contains(".then(parallax)"))
        assertFalse(over.substringBefore("content = overlay,").contains("auraHeroDissolve"))
        // Re-review: no tap or TalkBack node once faded out, decided by a derived boolean (no per-frame recomposition).
        assertTrue(hero.contains("derivedStateOf { auraHeroScrolled(listState, Float.MAX_VALUE) < heroPx * AURA_HERO_OVERLAY_LIVE }"))

        val whole = album.substringAfter("private fun AuraWholeFrameHero(").substringBefore("\n}\n")
        assertTrue(whole.contains("generated = generated,") && whole.contains("if (overlay != null && overlayLive) overlay(this)"))
        assertTrue(whole.contains("derivedStateOf { auraHeroScrolled(listState, Float.MAX_VALUE) < fadeOutPx * AURA_HERO_OVERLAY_LIVE }"))
        for (cover in listOf("auraHeroDissolve", "hazeEffect", "hazeSource", "HERO_SCRIM_ALPHA")) {
            assertFalse("the frame is never $cover", whole.contains(cover))
        }
        // Its colour under the status bar and the top bar, and the fade below the square, not over it.
        assertTrue(whole.contains("AuraFrameColours.ground(generated.frameKey ?: generated.title)"))
        assertTrue(whole.contains("WindowInsets.systemBars.only(WindowInsetsSides.Top)") && whole.contains(".height(56.dp)"))
        assertTrue(whole.indexOf("overlay(this)") < whole.indexOf(".height(AURA_WHOLE_FRAME_FADE)"))
    }

    @Test
    fun `the whole frame is gone before it reaches the info block, and light frames get dark status-bar icons (re-review)`() {
        val album = main("ui/newui/AuraAlbumScreen.kt")
        val whole = album.substringAfter("private fun AuraWholeFrameHero(").substringBefore("\n}\n")
        // Faded out by the time its foot (parallax 0.35) has crossed the fade strip, or by 60 % of the square.
        assertTrue(whole.contains("minOf(heroWidth.toPx() * 0.6f, AURA_WHOLE_FRAME_FADE.toPx() / AURA_HERO_PARALLAX)"))
        assertTrue(whole.contains("translationY = scrolled * AURA_HERO_PARALLAX") && whole.contains("alpha = frameAlpha(scrolled)"))
        // The fade strip only fades with it: it is never moved by the parallax.
        val strip = whole.substringAfter(".height(AURA_WHOLE_FRAME_FADE)").substringBefore(".background(")
        assertTrue(strip.contains("alpha = frameAlpha(") && !strip.contains("translationY"))
        assertTrue(album.contains("private const val AURA_HERO_PARALLAX = 0.35f"))
        // Drawing order (second re-review): the fade strip comes later in the Column, so the moving strip + square carry a
        // higher zIndex — the square slides OVER the fade, never under it (its photo, name and ✎ stay uncovered).
        val moving = whole.substringAfter("Column(modifier = Modifier.fillMaxWidth()) {").substringBefore("translationY = scrolled * AURA_HERO_PARALLAX")
        assertTrue(moving.contains(".zIndex(1f)"))
        assertTrue(whole.indexOf("translationY = scrolled * AURA_HERO_PARALLAX") < whole.indexOf(".height(AURA_WHOLE_FRAME_FADE)"))
        assertFalse("the fade strip is never raised above the frame", strip.contains("zIndex"))
        assertTrue(album.contains("import androidx.compose.ui.zIndex"))
        // The ✎ leaves once its hero is under 25 % opacity: a button nobody can see takes no tap.
        assertTrue(album.contains("private const val AURA_HERO_OVERLAY_LIVE = 0.75f"))

        // Dark icons only over a light frame (black ink) that runs under the status bar, while it is mostly shown there.
        assertTrue(whole.contains("if (statusBarInset && AuraFrameColours.ink(groundArgb) == android.graphics.Color.BLACK) {"))
        assertTrue(whole.contains("derivedStateOf { auraHeroScrolled(listState, Float.MAX_VALUE) < fadeOutPx * 0.5f }"))
        // Never under the top bar's opaque plate (selection mode): the clock and battery would vanish on its dark glass.
        assertTrue(whole.contains("AuraDarkStatusBarIcons(dark = frameUnderStatusBar && !topBarOpaque)"))
        // Row 1049: the list pages no longer draw the whole frame (no frame on a list's page in the new design), so they no
        // longer hand it the top bar's state; no list page may pass a frame to the hero again.
        for (page in listOf("ui/newui/AuraLocalPlaylistScreen.kt", "ui/newui/AuraOnlinePlaylistScreen.kt")) {
            assertFalse(page, main(page).contains("frameTopBarOpaque = ") || main(page).contains("frameStatusBarInset = "))
        }
        // Those two pages never bring the bar's plate in on scroll or by force, so selection is its only opaque state.
        for (page in listOf("ui/newui/AuraLocalPlaylistScreen.kt", "ui/newui/AuraOnlinePlaylistScreen.kt")) {
            val bar = main(page).substringAfter("AuraDetailTopBar(").substringBefore("selectionActions")
            assertTrue(page, bar.contains("forceOpaque = false,") && bar.contains("pinTitleOnScroll = false,"))
        }
        val icons = album.substringAfter("private fun AuraDarkStatusBarIcons(").substringBefore("\n}\n")
        assertTrue("never over the expanded player", icons.contains("val playerUp = playerSheet == null || LocalOverlayHazeState.current === playerSheet"))
        assertTrue(icons.contains("val want = dark && !playerUp && !view.isInEditMode"))
        assertTrue(icons.contains("DisposableEffect(view, want) {"))
        assertTrue("handed back to the app's light icons", icons.contains("if (AuraDarkStatusBarRequests.count == 0) controller.isAppearanceLightStatusBars = false"))
        // The app's own value is still «dark design → light icons».
        assertTrue(main("MainActivity.kt").contains("isAppearanceLightStatusBars = !isDark"))
    }
}
