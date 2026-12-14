package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1131 — owner 2026-12-13: of mock18's «colores con profundidad, no planos» he chose «C · Profundo con textura»: the cover's
 * tone at the top fading to near-black, a fine film grain over it, tonal cards and a faint light at the top.
 *
 * Pinned as source text: the palette keeps ONE flat tone (rows 1022/1028/1065, [AuraFlatGroundGuardTest]); the grounds of the new
 * design paint the depth, the light and the grain OVER it, only while that flat ground is in force (not the previous design, not
 * TV / car, not AMOLED or a custom Fondo), with their brushes cached and the grain tile made once; the content cards read the
 * tonal fill and the floating surfaces keep theirs.
 */
class AuraDeepGroundGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the depth, the light and the grain are drawn over the flat tone, cached, and only on the flat new design`() {
        val bloom = main("ui/newui/AuraBloom.kt")
        val depth = bloom.substringAfter("internal class AuraGroundDepth {").substringBefore("\n}\n")
        assertTrue("mock18 option C", bloom.contains("internal val AURA_DEPTH_STOPS = arrayOf(0f to 0f, 0.34f to 0.41f, 0.72f to 0.81f, 1f to 0.88f)"))
        assertTrue("black over the tone: black stays black", depth.contains("y to Color.Black.copy(alpha = a)"))
        assertTrue("rebuilt only on a new size", depth.contains("if (w != width || groundHeight != height || offsetY != offset) {"))
        assertTrue("the light only on a new tone", depth.contains("if (tone != lightTone || light == null) {"))
        assertTrue("no light on black", depth.contains("val gate = (maxOf(tone.red, tone.green, tone.blue) / AURA_LIGHT_FULL_AT).coerceIn(0f, 1f)"))
        assertTrue("multiplied grain: black stays black", depth.contains("scope.drawRect(g, blendMode = BlendMode.Modulate)"))
        assertFalse("nothing per frame", Regex("""withFrame|rememberInfiniteTransition|while \(""").containsMatchIn(depth))
        assertTrue("the grain tile, once, in memory", bloom.contains("internal val auraGroundGrainTile: ImageBitmap by lazy {"))
        assertTrue(bloom.contains("val random = java.util.Random(1131L)"))
        val fill = bloom.substringAfter("fun Modifier.auraGroundFill(): Modifier = ").substringBefore("\n}")
        assertTrue(fill.contains("    if (AuraPalette.FlatGround) {\n        // Row 1131"))
        // Row 1148: the tone and its depth are painted by AuraDeepGroundElement from its cached layer (AuraDeepGroundCacheGuardTest).
        assertTrue("the tone on the per-frame ease of row 1065", bloom.contains("private val AuraPageDeepTone: () -> Color? = { if (AuraPalette.FlatGround) AuraPalette.PageGroundDrawn else null }"))
        // Row 1213: the light of the one ground under both panes of Ajustes when one is shared; its own width elsewhere.
        assertTrue(bloom.contains("cached.record {\n                    drawRect(ground)\n                    depth.draw(this, ground, groundWidth = if (shared.isNaN()) size.width else shared, offsetX = offsetX)\n                }"))
        assertTrue(bloom.contains("if (!AuraPalette.FlatGround || top != bottom) return null"))
        assertTrue("plates over the ground", bloom.contains("if (AuraPalette.FlatGround) {\n                if (sharedWidth == null) {\n                    depth.draw(this, tone(), groundHeight = groundHeight, offsetY = top[0])"))
        // The player and its queue (they alone pass drawnBase; the mini pill does not), the split frame, the classic bar.
        assertTrue(main("ui/newui/AuraPlayer.kt").contains("val deepTone = remember(drawnBase) { drawnBase?.let { tone -> { if (AuraPalette.FlatGround) tone() else null } } }"))
        assertTrue(main("ui/newui/AuraPlayer.kt").contains("}.then(if (baseBrush == null && deepTone != null) AuraDeepGroundElement(deepTone) else Modifier),"))
        // Row 1296 (owner 2026-12-14, «Opción 2»): on the deep ground the split frame is the mockup's near-black, no longer this
        // depth (SplitCardsDarkenGuardTest).
        assertTrue(main("ui/newui/AuraWideChrome.kt").contains("drawPath(frame, AuraSplitFrameGround, alpha = a)"))
        assertTrue(main("ui/component/AuraMaterialChrome.kt").contains(".then(if (depthPlate) Modifier.auraGroundDepthPlate { AuraPalette.GroundDrawn } else Modifier)"))
        // Review: a page that paints its own FLAT ground keeps a flat bar (no depth step at the bar's foot).
        assertTrue(main("ui/component/AuraMaterialChrome.kt").contains("val depthPlate = perFrame && deepGround"))
        listOf("ui/screens/PodcastScreen.kt", "ui/screens/recognition/RecognitionHistoryScreen.kt")
            .forEach { assertTrue(it, main(it).contains("deepGround = false,")) }
        // Row 1213 (owner 2026-12-14, «todo tiene que coincidir»): these keep their flat ground and flat bar except on the Ajustes
        // deep ground, where the ground is the index's and the bar wears its depth (SettingsOneGroundGuardTest).
        listOf(
            "ui/screens/ListenTogetherScreen.kt", "ui/screens/settings/UptimeScreen.kt",
            "ui/screens/settings/integrations/DeviceSyncSettings.kt",
            "ui/screens/settings/integrations/HeldRemovalsScreen.kt", "ui/screens/settings/integrations/ListenTogetherSettings.kt",
        ).forEach { assertTrue(it, main(it).contains("deepGround = deepSettings,")) }
        // Review: Novedades' featured photo dissolves into the deep ground too (no opaque tone band at its foot).
        assertTrue(main("ui/newui/AuraNovedadesScreen.kt").contains("Modifier.auraHeroDissolve(AURA_HERO_FOOT_DISSOLVE)"))
        // Inicio's and Biblioteca's photos dissolve into the deep ground instead of ending on the flat tone.
        listOf("AuraHomeHero.kt", "AuraLibraryHero.kt").forEach { name ->
            val hero = main("ui/newui/$name")
            assertTrue(name, hero.contains("Modifier.auraHeroDissolve(AURA_HERO_FOOT_DISSOLVE)"))
            assertTrue(name, hero.contains("Brush.verticalGradient(0f to ground.copy(alpha = 0.5f), 0.18f to Color.Transparent)"))
        }
        File(root, "app/src/main/kotlin/com/music/echo/ui/tv").walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach {
            val src = it.readText()
            assertFalse(it.name, src.contains("AuraGroundDepth") || src.contains("auraGroundDepthPlate") || src.contains("CardFill"))
        }
    }

    @Test
    fun `content cards take the tonal fill on the deep ground, the floating surfaces keep theirs`() {
        val palette = main("ui/newui/AuraPalette.kt")
        assertTrue(palette.contains("val SurfaceFill = Color.White.copy(alpha = 0.07f)"))
        assertTrue(palette.contains("get() = if (flatCoverGround) auraToneLift(PageGround, CARD_TINT_LIFT).copy(alpha = CARD_TINT_ALPHA) else SurfaceFill"))
        assertTrue("mock18 C card", palette.contains("internal const val CARD_TINT_LIFT = 101f / 255f") && palette.contains("internal const val CARD_TINT_ALPHA = 0.13f"))
        assertTrue(main("ui/newui/AuraHomeLayout.kt").substringAfter("private fun AuraBlockCard(").contains(".background(AuraPalette.CardFill)"))
        assertTrue(main("ui/newui/AuraSettingsScreen.kt").contains(".background(if (on) AuraPalette.Teal.copy(alpha = 0.22f) else AuraPalette.CardFill)"))
        for (floating in listOf("ui/newui/AuraGlassSlab.kt", "ui/newui/AuraShell.kt", "ui/newui/AuraFloatingChrome.kt", "ui/menu/LyricsMenu.kt", "ui/newui/AuraDownloadSheet.kt")) {
            assertFalse(floating, main(floating).contains("CardFill"))
        }
    }
}
