package iad1tya.echo.music.ui

import androidx.compose.ui.graphics.Color
import iad1tya.echo.music.ui.newui.AURA_SPLIT_CARD_DIM
import iad1tya.echo.music.ui.newui.AuraSplitCardDimBase
import iad1tya.echo.music.ui.newui.AuraSplitCardEdge
import iad1tya.echo.music.ui.newui.AuraSplitCardEdgeWidth
import iad1tya.echo.music.ui.newui.AuraSplitFrameGround
import iad1tya.echo.music.ui.newui.auraSplitCardTone
import iad1tya.echo.music.ui.newui.auraSplitCardsShown
import java.io.File
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1296 — owner 2026-12-14, unfolded foldable (same two cards on a tablet): «Opción 2 · Cada tarjeta con su color, los dos
 * apagados hacia un oscuro común». The page keeps its tone and the player the song's, both pulled the same way toward one dark;
 * a near-black frame between and around them and a thin edge on each card.
 *
 * The values are the mockup's (`opcion-2.html`: mix 0.45 toward rgb(12,13,16), window #07080a, 1 px rgba(255,255,255,.10)),
 * checked here on its two sample tones. The darkening is drawn, never composed: it follows the frame's alpha on the frames of the
 * sheet's flip and nothing runs at rest; off the new design's deep ground, and wherever the frame is not composed (phone, TV,
 * car, the full-screen wide player), every ground is exactly what it was.
 */
class SplitCardsDarkenGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun rgb(c: Color) = listOf((c.red * 255).roundToInt(), (c.green * 255).roundToInt(), (c.blue * 255).roundToInt())

    @Test
    fun `the mockup's values, and its two cards come out as it drew them`() {
        assertEquals(0.45f, AURA_SPLIT_CARD_DIM, 0f)
        assertEquals(listOf(12, 13, 16), rgb(AuraSplitCardDimBase))
        assertEquals(listOf(7, 8, 10), rgb(AuraSplitFrameGround))
        assertEquals(1f, AuraSplitFrameGround.alpha, 0f)
        assertEquals(listOf(255, 255, 255), rgb(AuraSplitCardEdge))
        assertEquals(0.10f, AuraSplitCardEdge.alpha, 1f / 255f) // an sRGB Color keeps 8 bits per channel: 26/255
        assertEquals(1f, AuraSplitCardEdgeWidth.value, 0f)
        // gen.js: BLUE [31,58,95] (the page) → rgba(22,38,59); RED [92,26,34] (the song) → rgba(56,20,26).
        assertEquals(listOf(22, 38, 59), rgb(auraSplitCardTone(Color(31, 58, 95), 1f)))
        assertEquals(listOf(56, 20, 26), rgb(auraSplitCardTone(Color(92, 26, 34), 1f)))
    }

    @Test
    fun `the darkening follows the frame, nothing while collapsed`() {
        val tone = Color(92, 26, 34)
        assertEquals(tone, auraSplitCardTone(tone, 0f))
        assertEquals(0f, auraSplitCardsShown(0f), 0f)
        assertEquals(0f, auraSplitCardsShown(0.15f), 0f)
        assertEquals(1f, auraSplitCardsShown(0.75f), 0f)
        assertEquals(1f, auraSplitCardsShown(1f), 0f)
        assertEquals(auraSplitCardTone(tone, 1f), auraSplitCardTone(tone, 2f))
        val half = rgb(auraSplitCardTone(tone, 0.5f))
        assertTrue(half[0] in 56..92)
        assertEquals(0.4f, auraSplitCardTone(tone.copy(alpha = 0.4f), 1f).alpha, 0.001f)
    }

    @Test
    fun `the frame is near-black with an edge on each card, on the deep ground only, and the grounds darken only while drawing`() {
        val chrome = main("ui/newui/AuraWideChrome.kt")
        val frame = chrome.substringAfter("fun AuraSplitCardsFrame(")
        assertTrue(frame.contains("val a = auraSplitCardsShown(progress())"))
        assertTrue(frame.contains("if (a > 0f && AuraPalette.FlatGround) {\n                        drawPath(frame, AuraSplitFrameGround, alpha = a)"))
        assertTrue(frame.contains("drawRoundRect(AuraSplitCardEdge, leftEdge.topLeft, leftEdge.size, cornerRadius = edgeCorner, style = edge, alpha = a)"))
        assertTrue(frame.contains("drawRoundRect(AuraSplitCardEdge, rightEdge.topLeft, rightEdge.size, cornerRadius = edgeCorner, style = edge, alpha = a)"))
        // AMOLED / a custom Fondo keep the frame they had.
        assertTrue(frame.contains("} else if (a > 0f) {\n                        val ground = AuraPalette.GroundDrawn\n                        drawPath(frame, ground, alpha = a)"))
        assertTrue("registered only while the frame is composed",
            frame.contains("AuraPalette.splitCardsShown = shown\n        onDispose { if (AuraPalette.splitCardsShown === shown) AuraPalette.splitCardsShown = null }"))
        val palette = main("ui/newui/AuraPalette.kt")
        assertTrue(palette.contains("internal var splitCardsShown by mutableStateOf<(() -> Float)?>(null)"))
        assertTrue("only on the deep ground", palette.contains("return if (flatCoverGround) auraSplitCardTone(tone, shown()) else tone"))
        // Only the draw-phase grounds; the composed ones (PageGround, PlayerGround, Ground) never read the sheet's progress.
        assertTrue(palette.contains("val PageGroundDrawn: Color\n        get() = splitCardTone(pageGroundEased)"))
        assertTrue(palette.contains("val PlayerGroundDrawn: Color\n        get() = splitCardTone(playerGroundEased)"))
        assertTrue(palette.contains("val GroundDrawn: Color\n        get() = splitCardTone(groundEased)"))
        assertEquals(4, palette.split("splitCardTone(").size - 1)
        assertTrue(palette.contains("get() = pageGroundTarget?.let { eased(fromPageGround, it) } ?: Ground"))
        assertTrue(palette.contains("get() = playerGroundTarget?.let { eased(fromPlayerGround, it) } ?: Ground"))
        assertFalse(palette.substringAfter("val Ground: Color").substringBefore("val GroundDrawn").contains("splitCard"))
        // Composed only where the split player is (MainActivity: `if (splitActive)`), so a phone never darkens.
        assertTrue(main("MainActivity.kt").contains("if (splitActive) {\n                                        iad1tya.echo.music.ui.newui.AuraSplitCardsFrame("))
    }
}
