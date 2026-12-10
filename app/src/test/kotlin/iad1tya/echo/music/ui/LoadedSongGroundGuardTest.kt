package iad1tya.echo.music.ui

import java.io.File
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
        assertTrue("the page's tone falls back to the song's", sync.contains("val flatKey = pageCover?.key ?: playingId"))
        assertTrue(sync.contains("val pageGround = if (flatInForce) flatEntry?.flatGround ?: BitChordPageBlack else null"))
        assertFalse("no page cover while a song is loaded", sync.contains("val pageCover = if (flatNewDesign) AuraCoverFocus"))
    }

    @Test
    fun `the screens' ground fades on every frame, read only while drawing, in its own layer`() {
        val palette = main("ui/newui/AuraPalette.kt")
        assertTrue(palette.contains("get() = pageGroundTarget?.let { eased(fromPageGround, it, drawTransition) } ?: PageGround"))
        assertTrue("a new fade starts from what is drawn", palette.contains("val page = PageGroundDrawn"))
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
    fun `the TIDAL ground is picked in Oklab with the measured caps`() {
        val recipe = main("ui/newui/AuraFlatGround.kt")
        assertTrue(recipe.contains("const val MAX_RELATIVE_CHROMA = 0.65f"))
        assertTrue(recipe.contains("const val GROUND_MIN_LIGHTNESS = 0.23f"))
        assertTrue(recipe.contains("const val GROUND_MAX_LIGHTNESS = 0.55f"))
        assertTrue(recipe.contains("const val MIN_WHITE_CONTRAST = 4.5f"))
        assertTrue("a dark cover keeps a dark ground", recipe.contains("val darkCeiling = (medianBin + 0.5f) / LIGHTNESS_BINS + MEDIAN_HEADROOM"))
        assertTrue("no colour at the gamut's edge",
            recipe.contains("minOf(chroma, MAX_GROUND_CHROMA, MAX_RELATIVE_CHROMA * maxChroma(lightness, hue))"))
        // Still once per cover, off the main thread, bounded (row 1022): the caller is unchanged.
        assertTrue(main("ui/newui/AuraBloom.kt").contains("AuraFlatGround.groundArgb(samples, n)"))
    }
}
