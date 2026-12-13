package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1064 (owner 2026-12-10) + owner 2026-12-11 (cover pages): (1) top blur like Inicio — none over the cover at
 * rest, full once the header has scrolled away, then it stays on while the list scrolls; no title coming in (row 1037);
 * (2) «Todos los títulos cuando uno entra en álbum, artista, playlist deben estar centrados y con el estilo de BitChord».
 * Source guards (no Android SDK in the unit job): TV / car, the wide header and the old design keep what they had.
 */
class AuraListTopBlurAndTitleGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun count(text: String, literal: String) = Regex(Regex.escape(literal)).findAll(text).count()

    /** Each list page and what says its content is there. */
    private val lists = mapOf(
        "ui/newui/AuraOnlinePlaylistScreen.kt" to "currentPlaylist != null",
        "ui/newui/AuraLocalPlaylistScreen.kt" to "playlist != null",
        "ui/newui/AuraExternalListScreen.kt" to "page != null",
        "ui/newui/AuraCollectionScreens.kt" to "songs != null",
    )

    @Test
    fun `the gate is the new design's phone layout only`() {
        val bar = main("ui/newui/AuraFrostedTopBar.kt")
        assertTrue(bar.contains("internal fun auraDetailTopFadeOn(): Boolean = auraBitChordChrome() && auraPaneWidthDp().dp < AURA_WIDE_HERO_MIN_WIDTH"))
        // Review: a real blur on these pages whatever the Liquid Glass switch says (their own page haze, as the bar of row 1051);
        // Modo ligero and Android < 12 keep BitChord's page-colour fade. Every other page still follows the switch.
        // Row 1140 (owner 2026-12-13): Inicio, Novedades, Radio and the Library hub take the album's gate too
        // (AuraTabTopBlurGuardTest); the Library's full lists (bar above the list, nothing under it) do not.
        val blur = bar.substringAfter("fun AuraTopFadeBlur(").substringBefore("\n}\n")
        assertTrue(blur.contains("if (auraTopFadeGlassOn(phoneDetail) && hazeState != null) {"))
        assertTrue(bar.contains("(LocalShellHazeState.current != null || phoneDetail) && isGlassSupported() && !rememberLeanMode()"))
        assertTrue(bar.contains("fun rememberAuraTopFadeHazeState(phoneDetail: Boolean = false): HazeState? ="))
        for (other in listOf(
            "ui/newui/AuraLibraryScreen.kt",
        )) assertFalse(other, main(other).contains("phoneDetail"))
        // The album / EP / single page too (coordinator, owner's «como BitChord» on every detail page): its haze and its strip
        // take the same phone-only gate; the moving-sleeve and loading rules still hand it no haze.
        val album = main("ui/newui/AuraAlbumScreen.kt")
        assertTrue(album.contains("val fadeHaze = if (bitChordRelease) rememberAuraTopFadeHazeState(phoneDetail = auraDetailTopFadeOn()) else null"))
        assertTrue(album.contains("topFadeHaze = if (releaseMovingSleeve && sleeveUnderStrip || bitChordRelease && album == null) null else fadeHaze,"))
        val chrome = main("ui/newui/AuraBitChordRelease.kt").substringAfter("internal fun AuraReleaseTopChrome(").substringBefore("\n}\n")
        // Row 1065 (review): the page's tone is read while drawing (`pageColor` is a lambda), on the ground's per-frame ease.
        // Owner 2026-12-11: alpha comes from the caller's scroll (cover at rest = 0), never hardcoded 1f.
        assertTrue(chrome.contains("AuraTopFadeBlur(hazeState = topFadeHaze, pageColor = { AuraPalette.PageGroundDrawn }, topFadeAlpha = topFadeAlpha, phoneDetail = auraDetailTopFadeOn())"))
        assertTrue(chrome.contains("topFadeAlpha: () -> Float,"))
        assertFalse(chrome.contains("topFadeAlpha = { 1f }"))
        val detailBar = main("ui/newui/AuraAlbumScreen.kt").substringAfter("internal fun AuraDetailTopBar(").substringBefore("\n    // A threshold cross")
        assertTrue(detailBar.contains("val coverFade = rememberAuraTopChromeScroll(listState)"))
        assertTrue(detailBar.contains("topFadeAlpha = coverFade.topFadeAlpha,"))
    }

    @Test
    fun `the list strip is a leaf that never washes the cover at rest`() {
        val leaf = main("ui/newui/AuraFrostedTopBar.kt").substringAfter("internal fun AuraListTopFade(").substringBefore("\n}\n")
        // Owner 2026-12-11: same scroll ramp as Inicio / release chrome — none over the cover, full once the header is gone.
        assertTrue(leaf.contains("val coverFade = rememberAuraTopChromeScroll(listState)"))
        assertTrue(leaf.contains("topFadeAlpha = coverFade.topFadeAlpha,"))
        assertFalse(leaf.contains("topFadeAlpha = if (hazeState != null) ({ 1f })"))
        assertTrue(leaf.contains("phoneDetail = true,"))
    }

    @Test
    fun `every list page keeps the top blur over its list once the cover has scrolled away`() {
        for ((page, loaded) in lists) {
            val src = main(page)
            assertTrue(page, src.contains("val topFadeOn = !bitChordRelease && auraDetailTopFadeOn() && $loaded && !isSearching"))
            assertTrue(page, src.contains("val fadeHaze = if (bitChordRelease || topFadeOn) rememberAuraTopFadeHazeState(phoneDetail = topFadeOn || bitChordRelease && auraDetailTopFadeOn()) else null"))
            assertTrue(page, src.contains(".auraTopFadeSource(fadeHaze)"))
            val listState = if (page.endsWith("AuraCollectionScreens.kt")) "listState" else "lazyListState"
            val strip ="if (topFadeOn) {\n            AuraListTopFade(hazeState = fadeHaze, listState = $listState, modifier = Modifier.align(Alignment.TopCenter))\n        }"
            assertEquals(page, 1, count(src, strip))
            // Battery (rule 7, row 1050 review 4): the page's tone eases 16 steps on a track change; read at the page root it would
            // recompose the whole list on each. Only the strip's leaf reads it.
            assertFalse(page, src.contains("pageColor = AuraPalette.PageGround"))
            // A sibling drawn over the list it samples, under the floating bar (the bar's glass controls stay on top).
            assertTrue(page, src.indexOf(".auraTopFadeSource(fadeHaze)") < src.indexOf(strip))
            assertTrue(page, src.indexOf(strip) < src.indexOf("AuraDetailTopBar("))
            // Row 1037: the page itself does not bring a title in on scroll (the chrome leaf may read scroll for blur only).
            assertFalse(page, src.contains("rememberAuraTopChromeScroll("))
        }
        val leaf = main("ui/newui/AuraFrostedTopBar.kt").substringAfter("internal fun AuraListTopFade(").substringBefore("\n}\n")
        assertTrue(leaf.contains("pageColor = { AuraPalette.PageGroundDrawn },"))
        assertTrue(leaf.contains("rememberAuraTopChromeScroll(listState)"))
        // The collections' pull-to-refresh indicator is drawn over the strip, not under it.
        val collections = main("ui/newui/AuraCollectionScreens.kt")
        assertTrue(collections.indexOf("AuraListTopFade(") < collections.indexOf("AuraPullRefreshIndicator("))
    }

    @Test
    fun `the artist's blur takes over from the hero's band and keeps its battery gates`() {
        val artist = main("ui/newui/AuraArtistScreen.kt")
        assertTrue(artist.contains("val heroTopFade = !bitChord && auraDetailTopFadeOn() && !wideTop && headerWidth == null"))
        assertTrue(artist.contains("val topFadeHaze = if (bitChord || heroTopFade) rememberAuraTopFadeHazeState(phoneDetail = heroTopFade) else null"))
        // Any video, the loading shimmer or a playing row → BitChord's page-colour fade instead of a blur (rule 7).
        assertTrue(artist.contains("val topFadeBlurState = topFadeHaze?.takeUnless { pageAnimates }"))
        assertTrue(artist.contains("hazeState = hazeState?.takeUnless { playingHere() },"))
        val fade = artist.substringAfter("if (heroTopFade) {").substringBefore("\n        if (bitChord) {")
        // At rest the hero's own band (row 1050) is the blur; this one is whole once the list has scrolled the band's height.
        assertTrue(fade.contains("val stripPx = with(LocalDensity.current) { (auraTopBarHeight() + FadeRun).toPx() }"))
        assertTrue(fade.contains("if (listState.firstVisibleItemIndex > 0) 1f else (listState.firstVisibleItemScrollOffset / stripPx).coerceIn(0f, 1f)"))
        assertTrue(fade.contains("AuraArtistTopFade(") && fade.contains("hazeState = topFadeBlurState,") && fade.contains("playingHere = playingHere,") && fade.contains("phoneDetail = true,"))
        assertTrue(artist.contains("topBlur = auraBitChordChrome(),"))
        // The old design's bar and the share action, unchanged; no title on scroll in the new design.
        assertTrue(artist.contains("} else AuraDetailTopBar("))
        // Review: the old bar's plate (88 % page colour, or the shell glass) never stacks over the strip after 220 px.
        val oldBar = artist.substringAfter("} else AuraDetailTopBar(").substringBefore("\n        )\n")
        assertTrue(oldBar.contains("pinTitleOnScroll = !heroTopFade,"))
        val bar = main("ui/newui/AuraAlbumScreen.kt").substringAfter("internal fun AuraDetailTopBar(").substringBefore("\n}\n")
        assertTrue(bar.contains("alpha = if (showChrome && (!bitChord || inSelectMode || forceOpaque)) 1f else 0f"))
    }

    @Test
    fun `the list headers' name and lines are centred in BitChord's release-header type on the phone`() {
        val type = main("ui/newui/AuraBitChordHeaderType.kt")
        assertTrue(type.contains("MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center)"))
        assertTrue(type.contains("MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal, fontSize = 19.sp, textAlign = TextAlign.Center)"))
        assertTrue(type.contains("MaterialTheme.typography.labelMedium.copy(textAlign = TextAlign.Center)"))
        // The same type the album page (BitChord's release header) and the artist's centred header already draw.
        val release = main("ui/newui/AuraBitChordRelease.kt")
        assertTrue(release.contains("style = MaterialTheme.typography.headlineMedium,") && release.contains("textAlign = TextAlign.Center,"))
        assertTrue(main("ui/newui/AuraArtistScreen.kt").contains("style = if (centred) MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center) else AuraType.ScreenTitle,"))
        for (page in lists.keys) {
            val src = main(page)
            val gate = if (page.endsWith("AuraOnlinePlaylistScreen.kt")) "val bitChordTitle = newDesignHero && !wide" else "val bitChordTitle = !wide && auraBitChordChrome()"
            assertTrue(page, src.contains(gate))
            // The name: BitChord's title where the gate holds, today's ScreenTitle elsewhere; two lines, ellipsis, 24 dp in.
            assertEquals(page, 1, count(src, "style = if (bitChordTitle) AuraBitChordHeaderType.Title else AuraType.ScreenTitle,"))
            assertFalse(page, src.contains("style = AuraType.ScreenTitle,"))
            assertTrue(page, src.contains("if (bitChordTitle) AURA_BITCHORD_HEADER_GUTTER else textPad"))
            assertTrue(page, src.contains("style = if (bitChordTitle) AuraBitChordHeaderType.Meta else AuraType.RowSubtitle,"))
        }
        // Author / artist lines as BitChord's credit; the Spotify / Apple artist line still opens the artist.
        assertTrue(main("ui/newui/AuraOnlinePlaylistScreen.kt").contains("style = if (bitChordTitle) AuraBitChordHeaderType.Credit else AuraType.RowSubtitle,"))
        val external = main("ui/newui/AuraExternalListScreen.kt")
        assertTrue(external.contains("style = if (bitChordTitle) AuraBitChordHeaderType.Credit else AuraType.RowTitle,"))
        assertTrue(external.contains(".auraClickableInternal(onClick = onOpenArtist, contentDescription = artistName)"))
    }
}
