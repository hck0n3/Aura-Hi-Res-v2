package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1148 (review of row 1131, rule 7): the deep ground costs nothing per frame.
 *  (a) The player's fill no longer reads the smooth tone in its cache block (which rebuilt the cache, and a new AuraGroundDepth,
 *      on every frame of the 1 s colour ease); no fill allocates a depth in a cache block.
 *  (b) The pages', the lyrics' and the player's / queue's deep ground is drawn from ONE offscreen layer per node, recorded again
 *      only when the tone or the size changes, so a frame with something animating above is one blit.
 *  (c) A plate's light is centred on the pane the ground fills, not on the plate.
 * Source guards (no Android SDK in the unit job).
 */
class AuraDeepGroundCacheGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val bloom by lazy { main("ui/newui/AuraBloom.kt") }

    @Test
    fun `the deep ground is one cached offscreen layer, recorded again only on a new tone or size`() {
        val node = bloom.substringAfter("internal class AuraDeepGroundNode(").substringBefore("\n}\n")
        assertTrue(node.contains("private val depth = AuraGroundDepth()"))
        assertTrue(node.contains("layer = requireGraphicsContext().createGraphicsLayer().apply { compositingStrategy = CompositingStrategy.Offscreen }"))
        assertTrue("released when detached", node.contains("layer?.let { requireGraphicsContext().releaseGraphicsLayer(it) }"))
        // Row 1206: and when the shared ground of the two-pane Ajustes (its width, this ground's place on it) changes.
        assertTrue(node.contains("if (ground != recordedTone || size != recordedSize || !shared.equals(recordedShared) || offsetX != recordedLeft) {"))
        assertTrue(node.contains("drawLayer(cached)"))
        assertTrue(node.contains("drawContent()"))
        assertFalse("nothing per frame", Regex("""withFrame|rememberInfiniteTransition|while \(""").containsMatchIn(node))
        assertTrue(bloom.contains("override fun equals(other: Any?): Boolean = other is AuraDeepGroundElement && other.tone === tone"))
    }

    @Test
    fun `the fills use it and build nothing per frame`() {
        val page = bloom.substringAfter("fun Modifier.auraGroundFill(): Modifier = ").substringBefore("\n/**")
        assertTrue(page.contains("}.then(AuraDeepGroundElement(AuraPageDeepTone)).graphicsLayer()"))
        val player = bloom.substringAfter("fun Modifier.auraPlayerGroundFill(smooth: Boolean = true): Modifier = ").substringBefore("\n/**")
        assertTrue(player.contains("}.then(AuraDeepGroundElement(if (smooth) AuraPlayerDeepToneSmooth else AuraPlayerDeepToneStepped)).graphicsLayer()"))
        for ((name, fill) in listOf("page" to page, "player" to player)) {
            assertFalse("$name: no depth built in the cache block", fill.contains("AuraGroundDepth()"))
        }
        // The player's cache block reads the stepped tone; the smooth one only inside its draw.
        val cacheBlock = player.substringAfter("drawWithCache {").substringBefore("onDrawBehind")
        assertFalse(cacheBlock.contains("PlayerGroundDrawn"))
        assertTrue(cacheBlock.contains("val topColor = AuraPalette.PlayerGround\n"))
        // The player and its queue.
        val ground = main("ui/newui/AuraPlayer.kt").substringAfter("internal fun AuraGroundLayer(").substringBefore("\n}\n")
        assertFalse(ground.contains("AuraGroundDepth()"))
        assertTrue(ground.contains(".then(if (baseBrush == null && deepTone != null) AuraDeepGroundElement(deepTone) else Modifier)"))
        assertEquals("the deep ground is not painted twice", 1, Regex("""depth\.draw\(""").findAll(bloom.substringAfter("internal class AuraDeepGroundNode(").substringBefore("\n}\n")).count())
    }

    @Test
    fun `a plate's light is centred on the plate (row 1148 review)`() {
        val depth = bloom.substringAfter("internal class AuraGroundDepth {").substringBefore("\n}\n")
        assertTrue(depth.contains("groundWidth: Float = scope.size.width,"))
        assertTrue(depth.contains("offsetX: Float = 0f,"))
        assertTrue(depth.contains("val rx = AURA_LIGHT_RADIUS_X * groundWidth"))
        assertTrue(depth.contains("val cx = groundWidth / 2f - offsetX"))
        assertTrue("the light is rebuilt when its place changes", depth.contains("if (groundWidth != lightWidth || offsetX != lightOffsetX) {"))
        val plate = bloom.substringAfter("internal fun Modifier.auraGroundDepthPlate(").substringBefore("\n}\n")
        // The pane width is overridden for inner panes (Ajustes' right pane), so a window-x offset misplaced the light there.
        // Row 1206: the X is read too, only used on the two-pane Ajustes' shared ground (LocalAuraSharedGroundWidth).
        assertTrue(plate.contains(".onGloballyPositioned { top[0] = it.positionInWindow().y; left[0] = it.positionInWindow().x }"))
        assertTrue(plate.contains("depth.draw(this, tone(), groundHeight = groundHeight, offsetY = top[0])"))
        assertTrue(!plate.contains("auraPaneWidthDp()"))
    }
}
