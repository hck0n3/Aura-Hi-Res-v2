package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1065 — owner 2026-12-10, the new design's colour on the phone: (1) «los colores de la portada que se está reproduciendo
 * predominan en toda la app mientras se reproduce algo; si se deja de reproducir, toma el color del álbum o playlist donde esté
 * metido» and «en pausa sigue la canción»; (2) «la transición… del negro al color nuevo… no es fluida, se notan los cuadros»;
 * (3) a palette «más fiel a la portada, estilo TIDAL» (its maths: `com/music/echo/ui/newui/AuraFlatGroundTest.kt`).
 *
 * Pinned as source text: a page's own cover only with nothing loaded; the screens' fill read while drawing on the unquantised
 * ease, in its own layer, and a new fade starting from what is drawn; the recipe in Oklab with its measured caps.
 */
class LoadedSongGroundGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `a loaded song rules every screen, a page wears its own cover only with nothing loaded`() {
        val palette = main("ui/newui/AuraPalette.kt")
        val sync = palette.substringAfter("fun AuraPaletteSync() {").substringBefore("internal const val GROUND_TRANSITION_MS")
        assertTrue(sync.contains("val playingId = nowPlaying?.id"))
        assertTrue(sync.contains("val pageCover = if (flatNewDesign && songHasNoColour) AuraCoverFocus.screen?.takeIf { it.page } else null"))
        // Review: «nothing loaded» or a loaded song with no colour to give (no cover, or its extraction gave up) — never a page's
        // own tone over a song that has one.
        assertTrue(sync.contains("val songCover = if (playingId.isNullOrEmpty() || playingUrl.isNullOrEmpty()) null else \"\$playingId\\n\$playingUrl\""))
        assertTrue(sync.contains("val songHasNoColour = songCover == null || AuraFlatHold.gaveUpOn(AURA_FLAT_SONG, songCover)"))
        assertTrue("the same key the song's entry gives up on",
            palette.contains("val cover = if (key.isNullOrEmpty() || url.isNullOrEmpty()) null else \"\$key\\n\$url\""))
        assertTrue(palette.contains("fun gaveUpOn(role: String, cover: String): Boolean = gaveUp[role] == cover"))
        // Review 2: one more AuraPaletteSync copy composing (a page, the queue, the menu) never lifts the song's give-up — only an
        // attempt that worked does — so a page shows its own colour at once, not the song's for 4 s first.
        val entry = palette.substringAfter("private fun rememberAuraFlatEntry(").substringBefore("\n}\n")
        assertTrue(entry.contains("AuraBloomCache.ensureFlat(context, key, url)\n        if (AuraBloomCache.entry(key)?.flatGround != null) {"))
        assertTrue(entry.indexOf("AuraFlatHold.retry(role, cover)") > entry.indexOf("AuraBloomCache.ensureFlat(context, key, url)"))
        assertEquals(1, Regex("""AuraFlatHold\.retry\(""").findAll(palette).count())
        assertTrue(entry.contains("} else if (!AuraFlatHold.gaveUpOn(role, cover)) {"))
        assertTrue("a colour that lands later restarts the attempt", entry.contains("flatSource?.flatGround != null) {"))
        assertTrue("the page's tone falls back to the song's", sync.contains("val flatKey = pageCover?.key ?: playingId"))
        assertTrue(sync.contains("val pageGround = if (flatInForce) flatEntry?.flatGround ?: BitChordPageBlack else null"))
        assertFalse("no page cover while a song is loaded", sync.contains("val pageCover = if (flatNewDesign) AuraCoverFocus"))
    }

    @Test
    fun `the screens' ground fades on every frame, read only while drawing, in its own layer`() {
        val palette = main("ui/newui/AuraPalette.kt")
        assertTrue(palette.contains("get() = pageGroundTarget?.let { eased(fromPageGround, it, drawTransition) } ?: PageGround"))
        assertTrue("a new fade starts from what is drawn", palette.contains("val page = PageGroundDrawn"))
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
        assertTrue("the content above in its own layer", bloom.contains("        onDrawBehind { drawRect(brush) }\n    }\n}.graphicsLayer()\n\n/**\n * Row 1028 (2nd review)"))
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
        assertTrue(chrome.contains("modifier = if (perFrame) modifier.drawBehind { drawRect(AuraPalette.GroundDrawn.copy(alpha = 0.94f)) } else modifier,"))
        assertTrue(chrome.contains("containerColor = if (perFrame) Color.Transparent else AuraPalette.Ground.copy(alpha = 0.94f),"))
        assertTrue(chrome.contains("colors = if (premium) auraTopBarColors(perFrame) else colors,"))
        assertFalse(chrome.contains("modifier = if (premium) modifier.drawBehind"))
        assertTrue("the same gate as GroundDrawn's", palette.contains("val GroundDrawnPerFrame: Boolean get() = pageGroundTarget != null"))
    }

    @Test
    fun `the TIDAL ground is picked in Oklab with the measured caps`() {
        val recipe = main("ui/newui/AuraFlatGround.kt")
        assertTrue(recipe.contains("const val MAX_RELATIVE_CHROMA = 0.65f"))
        assertTrue(recipe.contains("const val GROUND_MIN_LIGHTNESS = 0.23f"))
        assertTrue(recipe.contains("const val GROUND_MAX_LIGHTNESS = 0.55f"))
        assertTrue(recipe.contains("const val MIN_WHITE_CONTRAST = 4.5f"))
        assertTrue("a dark cover keeps a dark ground", recipe.contains("val darkCeiling = (medianBin + 0.5f) / LIGHTNESS_BINS + MEDIAN_HEADROOM"))
        assertTrue("no colour at the gamut's edge",
            recipe.contains("minOf(chroma, chromaCap, MAX_RELATIVE_CHROMA * maxChroma(lightness, hue))"))
        // Review: TIDAL's own measured maximum chroma (the lips', 0.081), and yellow / gold onto TIDAL's amber, never olive.
        assertTrue(recipe.contains("const val MAX_GROUND_CHROMA = 0.081f"))
        // Review 2: by degrees (a raised cosine, no cliff at the band's edges), the cover's own lightness kept in TIDAL's warm range.
        assertTrue(recipe.contains("val amber = amberWeight(hue)\n        lightness += (warm - lightness) * amber\n        hue -= AMBER_SHIFT * amber"))
        assertTrue(recipe.contains("return 0.5f - 0.5f * cos(Math.PI * t).toFloat()"))
        assertTrue(recipe.contains("(WARM_MAX_LIGHTNESS - GROUND_MIN_LIGHTNESS) / (1f - GROUND_MIN_LIGHTNESS)"))
        // Review 3: pure yellow (109.8°) wholly to amber, and a ground still in the olive hues faded to a warm neutral.
        assertTrue(recipe.contains("const val AMBER_FULL_MAX = 112f"))
        assertTrue(recipe.contains("const val OLIVE_MAX_CHROMA = 0.015f"))
        // Review 4: 3° of margin left #474C1B olive after 8-bit rounding; 4° is the measured minimum with none.
        assertTrue(recipe.contains("const val OLIVE_HUE_MARGIN = 4f"))
        assertTrue(recipe.contains("val chromaCap = MAX_GROUND_CHROMA - (MAX_GROUND_CHROMA - OLIVE_MAX_CHROMA) * oliveWeight(hue)"))
        assertTrue(recipe.indexOf("hue -= AMBER_SHIFT * amber") < recipe.indexOf("val chromaCap = "))
        assertTrue(recipe.indexOf("val chromaCap = ") < recipe.indexOf("whiteContrast(ground) >= MIN_WHITE_CONTRAST"))
        // Still once per cover, off the main thread, bounded (row 1022): the caller is unchanged.
        assertTrue(main("ui/newui/AuraBloom.kt").contains("AuraFlatGround.groundArgb(samples, n)"))
    }
}
