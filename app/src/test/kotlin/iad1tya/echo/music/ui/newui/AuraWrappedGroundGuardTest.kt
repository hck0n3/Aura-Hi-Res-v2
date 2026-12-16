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
    fun `the top genres' tiles are vivid, one colour per rank, like Buscar's`() {
        val src = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraWrappedScreen.kt").readText()
        assertTrue(src.contains("color = AuraWrappedGenreTileColors[genres.indexOf(genre).coerceAtLeast(0) % AuraWrappedGenreTileColors.size],"))
        assertTrue("five top genres, five different colours", AuraWrappedGenreTileColors.distinct().size >= 5)
    }
}
