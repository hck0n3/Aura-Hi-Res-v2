package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1054 (owner 2026-12-09, beta7: «el blur del carrusel grande en el inicio … no es el mismo blur de BitChord»; then
 * «las funciones de ese carrusel deben ser idénticas», «verifica en dónde el carrusel tira blur y dónde no» and the caption's
 * type): the foot of every release / song card of Inicio's Top Picks row is BitChord's `BackdropBlur` (the cover's lower 40 %,
 * 48 px across, three box-blur passes of radius 3 each way), done once by the image loader and drawn as a still, in BitChord's
 * band (42 %), wash and fade; a card with no cover is still BitChord's black card; the card title keeps BitChord's tracking.
 * Pinned as source text.
 */
class AuraTopPickFootBlurGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private val picks: String by lazy {
        File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraTopPicks.kt").also { assertTrue("AuraTopPicks.kt se movió", it.isFile) }.readText()
    }

    @Test
    fun `the foot is BitChord's backdrop blur, run once by the image loader`() {
        val blur = picks.substringAfter("private object AuraTopPickFootBlur : Transformation() {").substringBefore("\n}\n")
        // BitChord's constants, as is: not a 16 px decode of the whole cover stretched over the band (the beta7 look).
        for (constant in listOf(
            "private const val STRIP = 0.4f",
            "private const val WIDTH = 48",
            "private const val RADIUS = 3",
            "private const val PASSES = 3",
        )) {
            assertTrue("AuraTopPickFootBlur: $constant", blur.contains(constant))
        }
        // Only the cover's lower strip is blurred, so the foot continues the cover's own lower edge.
        assertTrue(blur.contains("val top = (input.height * (1f - STRIP)).toInt().coerceIn(0, input.height - 1)"))
        assertTrue(blur.contains("boxBlur(pixels, WIDTH, height, RADIUS, horizontal = true)"))
        assertTrue(blur.contains("boxBlur(pixels, WIDTH, height, RADIUS, horizontal = false)"))
        // From the sharp cover's own download at BitChord's 160 px, never the old 16 px.
        val art = picks.substringAfter("private fun AuraTopPickReleaseArt(").substringBefore("\n}\n")
        assertTrue(art.contains(".size(160, 160)") && art.contains(".transformations(AuraTopPickFootBlur)"))
        assertFalse(art.contains(".size(16, 16)"))
        // Review of row 1054: asked only once the sharp cover has loaded (its cached file), never a second download beside it.
        assertTrue(art.contains("if (!sharpLoaded) return@remember null"))
        assertTrue(art.contains("onSuccess = { sharpLoaded = true },"))
        assertTrue(art.contains("val foot = remember(sharp, sharpLoaded) {"))
        // BitChord's band, wash and fade.
        assertTrue(art.contains(".fillMaxHeight(0.42f),"))
        assertTrue(picks.contains("0.6f to Color.Black.copy(alpha = 0.08f),") && picks.contains("1f to Color.Black.copy(alpha = 0.38f),"))
        assertTrue(picks.contains("Brush.verticalGradient(0.78f to Color.Black, 1f to Color.Transparent)"))
        // Battery: nothing blurs on screen or per frame.
        for (gone in listOf("Modifier.blur", "RenderEffect", "hazeEffect", "BlurMaskFilter")) {
            assertFalse("AuraTopPicks.kt: $gone", picks.contains(gone))
        }
    }

    @Test
    fun `a card with no cover is still BitChord's black card, and the title keeps BitChord's tracking`() {
        val art = picks.substringAfter("private fun AuraTopPickReleaseArt(").substringBefore("\n}\n")
        // No early return: the black ground, the wash and the clip are drawn whatever the URL (BitChord's ReleaseArt).
        assertFalse(art.contains("if (url == null) return"))
        assertTrue(art.contains("Box(Modifier.fillMaxSize().background(Color.Black)) {"))
        assertEquals(1, Regex(Regex.escape("motion?.invoke()")).findAll(art).count())
        // BitChord's CardCaption title: titleMedium at 17 / 21 sp, 0.05 sp tracking.
        assertTrue(picks.contains("style = AuraType.RowTitle.copy(fontSize = 17.sp, lineHeight = 21.sp, letterSpacing = 0.05.sp),"))
    }
}
