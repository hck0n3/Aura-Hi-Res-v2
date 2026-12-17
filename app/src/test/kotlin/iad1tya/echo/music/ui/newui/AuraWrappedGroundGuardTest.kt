package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 1402: «Tu año en Aura» on the phone stands on the app's own ground (tone, depth, bloom), like every page. */
class AuraWrappedGroundGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
    }

    @Test
    fun `the hub uses the page ground, the stories keep theirs`() {
        val src = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraWrappedScreen.kt").readText()
        assertTrue(src.contains("val hubGround = Modifier.auraShellScreenBackground(enabled = true, intensity = 0.40f)"))
        assertTrue(src.contains(".then(if (dialPhone && storyStart < 0) hubGround else Modifier.background(AuraPalette.Ground).background(background)),"))
        assertFalse("no flat black under the hub", src.contains("            .background(AuraPalette.Ground)\n            // The stories keep today's ground"))
    }

    @Test
    fun `the hero's picture fades into the ground drawn below, with no edge`() {
        // Row 1512 (owner: «abajo de la portada se ve un corte horrible»): the backdrop ended in a painted AuraPalette.Ground,
        // which is not the page ground of row 1402. It is now masked to nothing over its foot, so the page's ground shows.
        val src = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraWrappedScreen.kt").readText()
        val portada = src.substringAfter("private fun AuraWrappedPortada(").substringBefore("        Column(\n")
        assertTrue(portada.contains("                .matchParentSize()\n                .auraWrappedPortadaFootFade(),\n        ) {\n            if (top != null && photo != null) {"))
        assertTrue("the violet wash without a photo too", portada.indexOf("AuraPalette.Violet.copy(alpha = 0.55f)") > portada.indexOf(".auraWrappedPortadaFootFade()"))
        assertTrue(src.contains("private const val AURA_WRAPPED_PORTADA_FADE = 0.38f"))
        val fade = src.substringAfter("private fun Modifier.auraWrappedPortadaFootFade(): Modifier = this").substringBefore("\n/**")
        assertTrue(fade.contains("compositingStrategy = CompositingStrategy.Offscreen"))
        assertTrue("built once per size, not per frame", fade.contains(".drawWithCache {"))
        assertTrue(fade.contains("startY = size.height * (1f - AURA_WRAPPED_PORTADA_FADE),"))
        assertTrue("ends in nothing: the ground below shows", fade.contains("1f to Color.Transparent,"))
        assertTrue(fade.contains("drawRect(mask, blendMode = BlendMode.DstIn)"))
        for (perFrame in listOf("withFrameNanos", "rememberInfiniteTransition", "animate")) assertFalse(fade.contains(perFrame))
    }

    @Test
    fun `the top genres' tiles are vivid, one colour per rank, like Buscar's`() {
        val src = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraWrappedScreen.kt").readText()
        assertTrue(src.contains("color = AuraWrappedGenreTileColors[genres.indexOf(genre).coerceAtLeast(0) % AuraWrappedGenreTileColors.size],"))
        assertTrue("five top genres, five different colours", AuraWrappedGenreTileColors.distinct().size >= 5)
    }
}
