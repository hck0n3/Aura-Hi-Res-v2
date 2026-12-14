package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1065 ground transitions / TIDAL recipe, updated by owner 2026-12-11: browsing an album / playlist / EP / artist keeps
 * that page's colours even while something else plays; Inicio and the fullscreen player keep the playing song.
 *
 * Pinned as source text: page cover while on a page; the screens' fill read while drawing on the unquantised ease, in its own
 * layer, and a new fade starting from what is drawn; the recipe in Oklab with its measured caps.
 */
class LoadedSongGroundGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `a page wears its own cover while browsing - Inicio and the player keep the song`() {
        val palette = main("ui/newui/AuraPalette.kt")
        val sync = palette.substringAfter("fun AuraPaletteSync() {").substringBefore("internal const val GROUND_TRANSITION_MS")
        assertTrue(sync.contains("val playingId = nowPlaying?.id"))
        assertTrue(sync.contains("val pageCover = if (flatNewDesign) AuraCoverFocus.screen?.takeIf { it.page } else null"))
        assertFalse(sync.contains("songHasNoColour"))
        assertTrue("the same key the song's entry gives up on",
            palette.contains("val cover = if (key.isNullOrEmpty() || url.isNullOrEmpty()) null else \"\$key\\n\$url\""))
        assertTrue(palette.contains("fun gaveUpOn(role: String, cover: String): Boolean = gaveUp[role] == cover"))
        val entry = palette.substringAfter("private fun rememberAuraFlatEntry(").substringBefore("\n}\n")
        assertTrue(entry.contains("AuraBloomCache.ensureFlat(context, key, url)\n        if (AuraBloomCache.entry(key)?.flatGround != null) {"))
        assertTrue(entry.indexOf("AuraFlatHold.retry(role, cover)") > entry.indexOf("AuraBloomCache.ensureFlat(context, key, url)"))
        assertEquals(1, Regex("""AuraFlatHold\.retry\(""").findAll(palette).count())
        assertTrue(entry.contains("} else if (!AuraFlatHold.gaveUpOn(role, cover)) {"))
        assertTrue("a colour that lands later restarts the attempt", entry.contains("flatSource?.flatGround != null) {"))
        assertTrue("without a page, the song's key", sync.contains("val flatKey = pageCover?.key ?: playingId"))
        assertTrue(sync.contains("val pageGround = if (flatInForce) flatEntry?.flatGround ?: BitChordPageBlack else null"))
        assertTrue(sync.contains("val playerGround = if (flatInForce) songFlatEntry?.flatGround ?: BitChordPageBlack else null"))
    }

    @Test
    fun `the screens' ground fades on every frame, read only while drawing, in its own layer`() {
        val palette = main("ui/newui/AuraPalette.kt")
        assertTrue(palette.contains("get() = pageGroundTarget?.let { eased(fromPageGround, it, drawTransition) } ?: PageGround"))
        // Row 1296: what is drawn before the split cards' darkening (PageGroundDrawn = that, darkened while the two cards show).
        assertTrue("a new fade starts from what is drawn", palette.contains("val page = pageGroundEased"))
        // Review 2: [GroundDrawn]'s own start too (and its bottom), on the flat new design; the old design keeps the composed one.
        assertTrue(palette.contains("val drawn = if (pageGroundTarget != null) drawTransition else transition\n" +
            "                    val ground = eased(fromGround, groundTarget, drawn)\n" +
            "                    val bottom = eased(fromGroundBottom, groundBottomTarget, drawn)"))
        assertTrue(palette.contains("get() = if (pageGroundTarget != null) eased(fromGround, groundTarget, drawTransition) else Ground"))
        assertTrue("the composed colours keep their 16 writes",
            palette.contains("get() = pageGroundTarget?.let { eased(fromPageGround, it) } ?: Ground"))
        assertTrue("one driver, a frame at a time, only while the ease runs",
            palette.contains("while (!AuraPalette.stepGroundTransition(android.os.SystemClock.uptimeMillis())) {\n            withFrameMillis { }\n        }"))
        val bloom = main("ui/newui/AuraBloom.kt")
        val fill = bloom.substringAfter("fun Modifier.auraGroundFill(): Modifier = ").substringBefore("\n}")
        assertTrue("its own layer", fill.startsWith("this.graphicsLayer().drawWithCache {"))
        assertTrue("read while drawing", fill.contains("onDrawBehind { drawRect(AuraPalette.PageGroundDrawn) }"))
        assertTrue("the content above in its own layer", bloom.contains("        onDrawBehind { drawRect(brush) }\n    }\n}.then(AuraDeepGroundElement(AuraPageDeepTone)).graphicsLayer()\n\n/**\n * Row 1028 (2nd review)"))
    }

    @Test
    fun `what is drawn over the ground reads its per-frame colour while drawing, never a composed step`() {
        // Review of row 1065: scrims, strips, plates and bars over the smooth ground stepped 16 times against it.
        val palette = main("ui/newui/AuraPalette.kt")
        assertTrue("only on the flat new design (old design and TV: the composed colour)",
            palette.contains("get() = if (pageGroundTarget != null) eased(fromGround, groundTarget, drawTransition) else Ground"))
        val strip = main("ui/newui/AuraFrostedTopBar.kt").substringAfter("fun AuraTopFadeBlur(").substringBefore("\n}\n")
        assertTrue(strip.contains("    pageColor: () -> Color,"))
        assertTrue("haze re-reads its block under observeReads: a redraw", strip.contains("backgroundColor = pageColor()"))
        assertTrue(strip.contains(".drawWithCache {\n                    val color = pageColor()"))
        val newui = File(root, "app/src/main/kotlin/com/music/echo/ui/newui").listFiles()!!.filter { it.name.endsWith(".kt") }
        for (file in newui) {
            val src = file.readText()
            assertFalse(file.name, Regex("""(?<!val )pageColor = AuraPalette\.""").containsMatchIn(src))
            assertFalse(file.name, src.contains("AuraPalette.PageGround.copy("))
        }
        listOf("AuraArtistScreen.kt", "AuraAlbumScreen.kt", "AuraOnlinePlaylistScreen.kt").forEach {
            assertTrue(it, main("ui/newui/$it").contains("AuraPalette.PageGroundDrawn.copy(alpha = HERO_SCRIM_ALPHA)"))
        }
        assertTrue(main("ui/newui/AuraHomeHero.kt").contains(".drawWithCache {\n                    val ground = AuraPalette.GroundDrawn"))
        assertTrue(main("ui/newui/AuraWideChrome.kt").contains("val ground = AuraPalette.GroundDrawn\n                        drawPath(frame, ground, alpha = a)"))
        val chrome = main("ui/component/AuraMaterialChrome.kt")
        // Review 2: the plate only on the flat new design; the old design and TV keep their exact composed fill and no plate
        // (a scrolled bar there went Transparent → GroundRaised over the plate instead of Ground → GroundRaised).
        assertTrue(chrome.contains("val perFrame = premium && AuraPalette.GroundDrawnPerFrame"))
        // Row 1131 (owner 2026-12-13, «C · Profundo con textura»): the deep ground's depth over that plate, so the bar ends on it.
        assertTrue(chrome.contains("modifier = if (perFrame) modifier.drawBehind { drawRect(AuraPalette.GroundDrawn.copy(alpha = 0.94f)) }.then(if (depthPlate) Modifier.auraGroundDepthPlate { AuraPalette.GroundDrawn } else Modifier) else modifier,"))
        assertTrue(chrome.contains("containerColor = if (perFrame) Color.Transparent else AuraPalette.Ground.copy(alpha = 0.94f),"))
        assertTrue(chrome.contains("colors = if (premium) auraTopBarColors(perFrame) else colors,"))
        assertFalse(chrome.contains("modifier = if (premium) modifier.drawBehind"))
        assertTrue("the same gate as GroundDrawn's", palette.contains("val GroundDrawnPerFrame: Boolean get() = pageGroundTarget != null"))
    }

    @Test
    fun `the TIDAL ground is picked in Oklab with the measured caps`() {
        val recipe = main("ui/newui/AuraFlatGround.kt")
        assertTrue(recipe.contains("const val MAX_RELATIVE_CHROMA = 0.85f"))
        assertTrue(recipe.contains("const val GROUND_MIN_LIGHTNESS = 0.23f"))
        assertTrue(recipe.contains("const val GROUND_MAX_LIGHTNESS = 0.55f"))
        assertTrue(recipe.contains("const val MIN_WHITE_CONTRAST = 4.5f"))
        assertTrue("a dark cover keeps a dark ground", recipe.contains("val darkCeiling = (medianBin + 0.5f) / LIGHTNESS_BINS + MEDIAN_HEADROOM"))
        assertTrue("no colour at the gamut's edge",
            recipe.contains("minOf(chroma, chromaCap, relative * maxChroma(lightness, hue))"))
        // Review of row 1086: the yellow-to-green weight is read on the cover's own hue, before the amber shift, for all three.
        assertTrue(recipe.contains("const val TIDAL_RELATIVE_CHROMA = 0.65f"))
        assertTrue(recipe.contains("val relative = TIDAL_RELATIVE_CHROMA + (MAX_RELATIVE_CHROMA - TIDAL_RELATIVE_CHROMA) * (1f - keep)"))
        assertTrue(recipe.contains("(MAX_GROUND_CHROMA - TIDAL_MAX_CHROMA) * (1f - keep)"))
        assertTrue(recipe.indexOf("keep = yellowGreenWeight(hue)") < recipe.indexOf("hue -= AMBER_SHIFT * amber"))
        // Review: TIDAL's own measured maximum chroma (the lips', 0.081), and yellow / gold onto TIDAL's amber, never olive.
        // Owner 2026-12-12 (option B): 0.13, 1.6× the cover's chroma and the vote by area; TIDAL's 0.081 kept on the yellow-to-green hues.
        assertTrue(recipe.contains("const val MAX_GROUND_CHROMA = 0.13f"))
        assertTrue(recipe.contains("const val TIDAL_MAX_CHROMA = 0.081f"))
        assertTrue(recipe.contains("const val CHROMA_BOOST = 1.6f"))
        assertTrue(recipe.contains("val vote = if (chroma >= AREA_VOTE_CHROMA) 1f else AREA_VOTE_FAINT"))
        // Review 2: by degrees (a raised cosine, no cliff at the band's edges), the cover's own lightness kept in TIDAL's warm range.
        assertTrue(recipe.contains("val amber = amberWeight(hue)\n        lightness += (warm - lightness) * amber\n        hue -= AMBER_SHIFT * amber"))
        assertTrue(recipe.contains("return 0.5f - 0.5f * cos(Math.PI * t).toFloat()"))
        assertTrue(recipe.contains("(WARM_MAX_LIGHTNESS - GROUND_MIN_LIGHTNESS) / (1f - GROUND_MIN_LIGHTNESS)"))
        // Review 3: pure yellow (109.8°) wholly to amber, and a ground still in the olive hues faded to a warm neutral.
        assertTrue(recipe.contains("const val AMBER_FULL_MAX = 112f"))
        assertTrue(recipe.contains("const val OLIVE_MAX_CHROMA = 0.015f"))
        // Review 4: 3° of margin left #474C1B olive after 8-bit rounding; 4° is the measured minimum with none.
        assertTrue(recipe.contains("const val OLIVE_HUE_MARGIN = 4f"))
        assertTrue(recipe.contains("val chromaCap = TIDAL_MAX_CHROMA - (TIDAL_MAX_CHROMA - OLIVE_MAX_CHROMA) * oliveWeight(hue) +"))
        assertTrue(recipe.indexOf("hue -= AMBER_SHIFT * amber") < recipe.indexOf("val chromaCap = "))
        assertTrue(recipe.indexOf("val chromaCap = ") < recipe.indexOf("whiteContrast(ground) >= MIN_WHITE_CONTRAST"))
        // Still once per cover, off the main thread, bounded (row 1022): the caller is unchanged.
        assertTrue(main("ui/newui/AuraBloom.kt").contains("AuraFlatGround.groundArgb(samples, n)"))
    }
}
