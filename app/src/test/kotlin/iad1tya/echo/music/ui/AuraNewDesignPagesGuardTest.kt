package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1021 (owner 2026-12-09), new design only (Ajustes ▸ Apariencia; never on a TV or car screen):
 *  1. «la vista previa del mini reproductor cuando esté reproduciendo un vídeo no se vea cuadrada, se vea estrecha… solo con la
 *     música debe dejar el estilo que ya tiene» — a 16:9 thumbnail at the same 40 dp height while video mode is on;
 *  2. «el carrusel del inicio de la parte de arriba quiero que tenga la misma altura de las carátulas de los álbumes de inicio»
 *     (replaced by row 1025: the new design opens Inicio on BitChord's «Top Picks» row instead of that carousel);
 *  3. «ese nuevo estilo que le diste al inicio en los tamaños y distribución se los apliques a los artistas»;
 *  4. «así mismo quiero ese estilo y distribución para cuando entro en un género y veo su contenido».
 *
 * Pinned as source text: each change is gated by the new design's scale (null = the previous design, drawn exactly as before),
 * the sizes come from the new Inicio's one helper, and the TV screens never read it.
 */
class AuraNewDesignPagesGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the mini thumbnail is 16 by 9 at 40 dp tall while a video plays, square for music, only in the new design`() {
        val shell = main("ui/newui/AuraShell.kt")
        assertTrue(shell.contains("internal const val AURA_MINI_VIDEO_THUMB_RATIO = 16f / 9f"))
        assertTrue(shell.contains("internal val AURA_MINI_VIDEO_THUMB_WIDTH: Dp = 40.dp * AURA_MINI_VIDEO_THUMB_RATIO"))
        val mini = shell.substringAfter("fun AuraMiniPlayer(").substringBefore("internal fun Modifier.unstealableClick(")
        assertTrue(mini.contains("iad1tya.echo.music.constants.AuraNewDesignKey,"))
        // Only while a video is really drawn there (the video surface's own condition); resolving, it is the square cover.
        assertTrue(mini.contains("val wideVideoThumb = newDesignOn && !isTvOrCar && videoMode && !videoUrl.isNullOrEmpty() && shouldBindVideoSurface"))
        assertTrue(mini.contains("if (videoMode && !videoUrl.isNullOrEmpty() && shouldBindVideoSurface) {"))
        // Row 1027 (owner 2026-12-09, «el mini reproductor … exactamente igual al de BitChord»): BitChord's MiniPlayer keeps the
        // 40 dp square. Row 1045 («todo el mini reproductor», too thin): the new design's phone mini, glass bar or not, draws a
        // 48 dp cover, still 16:9 at that height while a video plays; wide windows keep 40 dp.
        assertTrue("wide windows keep their 40 dp square", mini.contains("} else if (wideVideoThumb) AURA_MINI_VIDEO_THUMB_WIDTH else 40.dp,"))
        assertTrue(
            "the phone mini's cover is 16:9 at its own height for a video",
            mini.contains("if (wideVideoThumb) AURA_MINI_TALL_ART * AURA_MINI_VIDEO_THUMB_RATIO else AURA_MINI_TALL_ART"),
        )
        assertTrue(shell.contains("internal val AURA_MINI_TALL_ART: Dp = 48.dp"))
        assertTrue(mini.contains("ratio = if (wideVideoThumb) AURA_MINI_VIDEO_THUMB_RATIO else 1f,"))
        assertTrue("the video fills the wide frame", mini.contains("fillCrop = wideVideoThumb,"))
        // The title column still takes the rest of the pill and cuts to one line.
        val texts = mini.substringAfter("modifier = Modifier.weight(1f),").substringBefore("if (isCasting) {")
        assertTrue(texts.contains("maxLines = 1,"))
    }

    @Test
    fun `the hero carousel is the previous design's only, at its own heights (row 1025 replaced point 2)`() {
        // Row 1025 (owner 2026-12-09, «reemplaza mi carrusel grande del inicio por el de BitChord, clónalo»): the new design draws
        // BitChord's «Top Picks» row (AuraBitChordLayoutGuardTest), so point 2's album-cover-height carousel and its one-line
        // compact card left with it; the masked carousel is back to the previous design's card and heights.
        val home = main("ui/newui/AuraHomeScreen.kt")
        val hero = home.substringAfter("item(key = \"aura_quick_picks\"").substringBefore("item(key = \"aura_home_music_videos\"")
        assertTrue(hero.contains("AuraTopPicksShelf(") && hero.contains("AuraQuickPicksCarousel("))
        val carousel = home.substringAfter("private fun AuraQuickPicksCarousel(").substringBefore("private fun AuraHeroCarouselCard(")
        assertTrue(carousel.contains(".height(wideSize?.height ?: 260.dp)"))
        assertFalse(home.contains("cardHeight"))
        val card = home.substringAfter("private fun AuraHeroCarouselCard(").substringBefore("private fun AuraCarouselDots(")
        assertFalse(card.contains("compact"))
        assertEquals(2, Regex(Regex.escape("maxLines = 2,")).findAll(card).count())
    }

    @Test
    fun `the artist page and the genre pages take the new Inicio's scale from the same helper`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        val helper = home.substringAfter("internal fun rememberAuraNewHomeScale(): Float? {").substringBefore("\n}\n")
        assertTrue(helper.contains("return if (newDesignOn && !isTvOrCar) auraNewHomeUserScale(homeRichLayout, gridItemSize) else null"))
        assertTrue("Inicio itself uses the same formula", home.contains("        auraNewHomeUserScale(homeRichLayout, gridItemSize)\n    } else null"))
        assertTrue(home.contains("auraNewHomeCardWidth(auraContentKind(item), userScale, paneWidthDp) / auraTypeVisual(item).shelfWidth"))
        for (path in listOf("ui/newui/AuraArtistScreen.kt", "ui/screens/YouTubeBrowseScreen.kt")) {
            assertEquals(path, 1, Regex(Regex.escape("val newHomeScale = rememberAuraNewHomeScale()")).findAll(main(path)).count())
        }
        // The TV draws its own artist and genre pages and never reads the phone's new design.
        for (tv in File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty()) {
            assertFalse(tv.name, tv.readText().contains("rememberAuraNewHomeScale("))
        }
    }

    @Test
    fun `the artist page draws one row of the new Inicio's sizes and pages its songs by four`() {
        val artist = main("ui/newui/AuraArtistScreen.kt")
        assertTrue("every song-only section pages by four", artist.contains("if (isArtistPopularSectionTitle(section.title) || newHomeScale != null) {"))
        // Row 1069 (owner, beta9): on a phone the new design takes Apple Music's sizes first; tablets and wide panes keep these.
        assertTrue("videos 248 dp", artist.contains("cardScale = artistApple?.let { auraArtistAppleCardScale(item, it, applePaneWidth) }\n                                                    ?: newHomeScale?.let { auraNewHomeCardScale(item, it, auraWideSizingPaneDp()) } ?: 1.2f,"))
        assertTrue("releases 150 dp", artist.contains("cardScale = artistApple?.let { auraArtistAppleCardScale(item, it, applePaneWidth) }\n                                            ?: newHomeScale?.let { auraNewHomeCardScale(item, it, auraWideSizingPaneDp()) } ?: albumCardScale,"))
        val releases = artist.substringAfter("val releaseKey = { position: Int -> \"\${sectionKey}_card_\$position\" }").substringBefore("if (onlineArtistSections.isNotEmpty()")
        assertTrue("one row in the new design", releases.contains("if (newHomeScale != null) {") && releases.contains("AuraShelf(modifier = Modifier.animateItem()) {"))
        assertTrue("two rows in the previous design", releases.contains("AuraDoubleRowShelf("))
        val local = artist.substringAfter("item(key = \"aura_artist_local_albums_row\"").substringBefore("} else {\n                    // Popular")
        assertTrue(local.contains("val albumW = artistApple?.let { auraArtistAppleCardWidth(AuraContentKind.Album, it, applePaneWidth) }\n                                ?: newHomeScale?.let { auraNewHomeCardWidth(AuraContentKind.Album, it, auraWideSizingPaneDp()) }\n                                ?: AuraAlbumShelfWidth * 1.2f"))
        assertTrue(local.contains("AuraShelf(modifier = Modifier.animateItem()) {") && local.contains("AuraDoubleRowShelf("))
    }

    @Test
    fun `a genre page's shelves are the new Inicio's in the new design`() {
        val page = main("ui/screens/YouTubeBrowseScreen.kt")
        assertEquals("YouTube Music's sections and the Spotify / Apple shelves", 2, Regex(Regex.escape("newHomeScale = newHomeScale,")).findAll(page).count())
        // The shared shelves: one size per kind, one row, songs in pages of four, no tablet boost — the new Inicio's own code.
        val shelves = main("ui/newui/AuraHomeScreen.kt").substringAfter("internal fun AuraGroupedYtItemShelves(").substringBefore("internal fun auraWideShelfBoost(")
        assertTrue(shelves.contains("newHomeScale != null -> auraNewHomeCardWidth(kind, newHomeScale, widePane) / visual.shelfWidth"))
        assertTrue(shelves.contains("if (group.size >= 4 && newHomeScale == null) {"))
        assertTrue(shelves.contains("AuraSongPages(itemCount = newHomeSongs.size)"))
    }
}
