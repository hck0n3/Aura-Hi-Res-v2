package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03: «… idéntico a la de Spotify de Android TV en modo TV, y sus animaciones también». TV pages fade in with a
 * slight grow instead of the phone's full-width slide; the card outline fades in with the pop; the player rises as it fades in.
 * All layer animations of a fixed length, none running forever; «Modo ligero» turns the page motion off.
 */
class TvMotionGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `Spotify's durations`() {
        assertEquals(220, TV_PAGE_ENTER_MS)
        assertEquals(150, TV_PAGE_EXIT_MS)
        // Android TV's focus tokens (the TV guide): grow over 300 ms, shrink over 500 ms, a scale from {1.025, 1.05, 1.1}.
        assertEquals(300, TV_FOCUS_ENTER_MS)
        assertEquals(500, TV_FOCUS_EXIT_MS)
        assertEquals(TV_FOCUS_ENTER_MS, TV_FOCUS_ANIM_MS)
        assertEquals(400, TV_BACKDROP_FADE_MS)
        assertTrue(TV_FOCUS_SCALE in listOf(1.025f, 1.05f, 1.1f))
        assertTrue(main("ui/tv/TvDesign.kt").contains("animationSpec = tween(if (focused) TV_FOCUS_ENTER_MS else TV_FOCUS_EXIT_MS, easing = TvEase),"))
    }

    @Test
    fun `the TV shell uses its own page motion, the phone keeps its slide`() {
        val activity = main("MainActivity.kt")
        // Row 873 first: picking a page of the two-pane Ajustes swaps only the right pane, on the TV too; then the TV's fade.
        assertEquals(2, Regex("""\.EnterTransition\.None\n {40}\} else if \(tvShell\) \{\n {44}TvNavMotion\.enter\(\)\n {40}\} else AuraNavMotion\.enter\(""").findAll(activity).count())
        assertEquals(2, Regex("""\.ExitTransition\.None\n {40}\} else if \(tvShell\) \{\n {44}TvNavMotion\.exit\(\)\n {40}\} else AuraNavMotion\.exit\(""").findAll(activity).count())
        assertFalse("the TV motion never wins over the two-pane swap", activity.contains("if (tvShell) TvNavMotion."))
        val motion = main("ui/tv/TvMotion.kt")
        assertTrue(motion.contains("if (LeanMode.isOn()) {\n            EnterTransition.None"))
        assertTrue(motion.contains("if (LeanMode.isOn()) ExitTransition.None"))
        // Layer animations only.
        assertTrue(!motion.contains("slideIn") && !motion.contains("expandIn"))
    }

    @Test
    fun `the card outline and the player animate in the layer`() {
        val components = main("ui/tv/TvComponents.kt")
        assertTrue(components.contains(".graphicsLayer { alpha = outline.value }"))
        val player = main("ui/tv/TvNowPlaying.kt")
        assertTrue(player.contains("translationY = (1f - progress) * TvPlayerRise.toPx()"))
    }
}
