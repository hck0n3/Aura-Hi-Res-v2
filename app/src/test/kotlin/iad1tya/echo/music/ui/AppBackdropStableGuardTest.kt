package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1520 — owner 2026-12-16 (2.0.76-beta2, screenshot of Ajustes ▸ «Actualización de Aura Hi-Res»): «En la parte de abajo puedes
 * ver cómo el mini reproductor pierde el cristal líquido».
 *
 * The mini pill was its own flat ground under the glass tint: the glass drew no backdrop at all. The backdrop every bar glass samples
 * (`appBackdrop`) was built from a lambda that captured `baseBg`, the theme background, which follows each song's cover (dynamic
 * theme). A new colour built a new LayerBackdrop; the vendored node nulls the old one's coordinates and the new one only gets them
 * from the NavHost's next `onGloballyPositioned`, so until then `LayerBackdrop.drawBackdrop` returned early for every glass.
 * The backdrop must stay the same object for the whole session: the colour is read through a State when the layer records.
 */
class AppBackdropStableGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the app backdrop's draw block captures no colour that changes with the song`() {
        val main = main("MainActivity.kt")
        val block = main.substringAfter("val appBackdrop = rememberLayerBackdrop {").substringBefore("\n                }")
        assertTrue(block.contains("drawRect(baseBgNow.value)"))
        assertTrue(block.contains("drawContent()"))
        assertFalse("a captured colour rebuilds the backdrop on each song", block.contains("drawRect(baseBg)"))
        assertTrue(main.contains("val baseBgNow = androidx.compose.runtime.rememberUpdatedState(baseBg)\n"))
    }

    @Test
    fun `why - a new backdrop has no position until the next layout`() {
        val remember = main("ui/component/backdrop/backdrops/LayerBackdrop.kt")
        assertTrue(remember.contains("remember(graphicsLayer, onDraw)"))
        val node = main("ui/component/backdrop/backdrops/LayerBackdropModifier.kt")
        assertTrue(node.contains("node.backdrop.layerCoordinates = null"))
        assertTrue(node.contains("backdrop.layerCoordinates = coordinates"))
        val draw = main("ui/component/backdrop/backdrops/LayerBackdrop.kt")
        assertTrue(draw.contains("val layerCoordinates = layerCoordinates ?: return"))
    }
}
