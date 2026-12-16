package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-16: his Aura animation (3 s, with sound) plays only when the app opens from fully closed — once per process,
 * from the launcher icon — square and never stretched, on its own background colour around it, and it never blocks the app.
 */
class ColdStartIntroGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the intro plays once per process, from the launcher, around the whole app`() {
        val activity = main("MainActivity.kt")
        assertTrue(activity.contains("val playIntro = savedInstanceState == null && !introPlayedThisProcess &&"))
        assertTrue(activity.contains("intent?.action == Intent.ACTION_MAIN && intent?.hasCategory(Intent.CATEGORY_LAUNCHER) == true"))
        assertTrue(activity.contains("introPlayedThisProcess = true"))
        val root = activity.substringAfter("setContent {").substringBefore("iad1tya.echo.music.legal.TermsGate {")
        assertTrue(root.contains("iad1tya.echo.music.ui.screens.AuraColdStartIntro(play = playIntro) {"))
        assertTrue(File(root(), "app/src/main/res/raw/aura_intro.mp4").isFile)
    }

    private fun root() = root

    @Test
    fun `the video keeps its shape, ends by itself and never traps the app`() {
        val intro = main("ui/screens/AuraColdStartIntro.kt")
        assertTrue(intro.contains("val side = if (maxWidth < maxHeight) maxWidth else maxHeight"))
        assertTrue(intro.contains(".size(side)"))
        assertTrue(intro.contains(".background(IntroGround)"))
        assertTrue(intro.contains("player.setOnCompletionListener { finish() }"))
        assertTrue(intro.contains("player.setOnErrorListener { _, _, _ -> finish(); true }"))
        assertTrue(intro.contains("delay(INTRO_MAX_MS)"))
        assertTrue(intro.contains("runCatching { player.release() }"))
        assertTrue(intro.contains("abandonAudioFocusRequest(focus)"))
        // A TextureView (the fade applies to it), never a SurfaceView or a VideoView.
        assertFalse(intro.contains("SurfaceView(") || intro.contains("VideoView("))
    }
}
