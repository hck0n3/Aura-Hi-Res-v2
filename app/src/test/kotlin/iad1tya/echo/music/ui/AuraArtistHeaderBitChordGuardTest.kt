package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1050 (owner 2026-12-09, new design only, with BitChord's release header as the model — screenshot 5.png):
 *  · «que el estilo de las portadas de los artistas tenga ese blur que sale arriba y que abajo tenga degradado» and «que lo
 *    borroso de abajo solo esté en la parte de arriba» — the artist hero's blur runs down from the top edge, the foot keeps
 *    only the scrim and the dissolve;
 *  · «centrando los nombres de los artistas y la información de abajo utilizando estilo y tipografía de BitChord» — the name
 *    and the counts centred in the release header's type.
 * The previous design, the TV and the car keep the bottom band, the start-aligned name and the chips.
 */
class AuraArtistHeaderBitChordGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val artist: String by lazy { main("ui/newui/AuraArtistScreen.kt") }

    private fun count(text: String, needle: String) = Regex(Regex.escape(needle)).findAll(text).count()

    @Test
    fun `the new design's artist hero blurs at the top and only fades at the foot`() {
        // The gate: the new design on a phone or tablet only (false with the switch off, on TV and in the car).
        assertTrue(artist.contains("                            blurMovingMedia = headerWidth == null,\n                            topBlur = auraBitChordChrome(),\n"))
        assertEquals("one hero call", 1, count(artist, "topBlur = auraBitChordChrome(),"))
        val hero = artist.substringAfter("private fun AuraArtistHero(").substringBefore("\n}\n")
        assertTrue(hero.contains("    topBlur: Boolean = false,\n"))
        // One band, moved: BitChord's top strip height at the top edge, the old 200 dp at the foot otherwise.
        assertEquals("a single blur band", 1, count(hero, ".hazeEffect(heroHaze) {"))
        assertTrue(hero.contains(".height(if (topBlur) auraTopBarHeight() + FadeRun else 200.dp)"))
        assertTrue(hero.contains(".align(if (topBlur) Alignment.TopCenter else Alignment.BottomCenter)"))
        assertTrue(hero.contains("!topBlur || listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0"))
        assertTrue("hardest along the top edge", hero.contains("startIntensity = if (topBlur) 1f else 0f,"))
        assertTrue(hero.contains("endIntensity = if (topBlur) 0f else 1f,"))
        assertTrue(hero.contains("blurRadius = 32.dp"))
        // The foot: still the scrim gradient and the dissolve (row 355).
        assertTrue(hero.contains(".auraHeroDissolve()"))
        // Row 1065 (review): read while drawing, on the ground's per-frame ease.
        assertTrue(hero.contains("colors = listOf(Color.Transparent, AuraPalette.PageGroundDrawn.copy(alpha = HERO_SCRIM_ALPHA)),"))
        // Battery (rule 7): the band samples the hero's own layer, under the same gates as before.
        assertTrue(hero.contains("if (heroBlurOff) Modifier else Modifier.hazeSource(heroHaze)"))
        assertTrue(hero.contains("} else if (!blurMovingMedia && backgroundVideoUrl != null && showBackgroundVideo) {"))
        assertFalse("never the list or the screen", hero.contains("auraTopFadeSource") || hero.contains("LocalShellHazeState"))
        // Nothing of the hero is lost: the photo and the background video stay inside the blurred layer.
        assertTrue(hero.contains("AuraCover(") && hero.contains("ArtistVideo("))
    }

    @Test
    fun `the new design centres the artist's name and counts in BitChord's release header type`() {
        val header = artist.substringAfter("val artistHeader: @Composable (Boolean) -> Unit = { startAligned ->")
            .substringBefore("if (!bitChord && !showLocal && showArtistDescription && artistPage != null) {")
        assertTrue(header.contains("val centred = !startAligned && auraBitChordChrome()"))
        // The name (with the small video beside it), centred in headlineMedium; ScreenTitle where it was.
        assertTrue(header.contains("Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)\n                            } else Arrangement.spacedBy(10.dp),"))
        assertTrue(header.contains("style = if (centred) MaterialTheme.typography.headlineMedium.copy(textAlign = TextAlign.Center) else AuraType.ScreenTitle,"))
        assertTrue(header.contains("smallArtistVideo()"))
        assertTrue(header.contains("modifier = Modifier.weight(1f, fill = !centred),"))
        // The counts: the release header's credit (subscribers) and meta (listeners) lines, same settings and texts.
        val lines = header.substringAfter("if (!bitChord && centred) {").substringBefore("} else if (!bitChord) FlowRow(")
        assertTrue(lines.contains("showArtistSubscriberCount") && lines.contains("R.string.subscribers"))
        assertTrue(lines.contains("if (showMonthlyListeners) {"))
        assertTrue(lines.contains("ArtistMonthlyListeners.headerCount(artistPage)") && lines.contains("R.string.artist_monthly_listeners"))
        assertTrue(lines.contains("spotifyInfo?.monthlyListeners") && lines.contains("R.string.artist_spotify_monthly_listeners"))
        assertTrue(lines.contains("style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal, fontSize = 19.sp),"))
        assertTrue(lines.contains("style = MaterialTheme.typography.labelMedium,"))
        assertEquals("both kinds of line centred", 2, count(lines, "textAlign = TextAlign.Center,"))
        // The same styles as BitChord's release header in Aura.
        val release = main("ui/newui/AuraBitChordRelease.kt")
        assertTrue(release.contains("style = MaterialTheme.typography.headlineMedium,"))
        assertTrue(release.contains("style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Normal, fontSize = 19.sp),"))
        // The previous design and the wide top keep their chips.
        assertTrue(header.contains("} else if (!bitChord) FlowRow(") && header.contains("AuraArtistStatChip("))
    }
}
