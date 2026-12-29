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
        val top = activity.substringAfter("setContent {").substringBefore("iad1tya.echo.music.legal.TermsGate {")
        assertTrue(top.contains("iad1tya.echo.music.ui.screens.AuraColdStartIntro(play = playIntro) {"))
        assertTrue(File(root, "app/src/main/res/raw/aura_intro.mp4").isFile)
    }

    @Test
    fun `the video keeps its shape, ends by itself and never traps the app`() {
        val intro = main("ui/screens/AuraColdStartIntro.kt")
        assertTrue(intro.contains("val side = if (maxWidth < maxHeight) maxWidth else maxHeight"))
        assertTrue(intro.contains(".size(side)"))
        assertTrue(intro.contains(".background(IntroGround)"))
        assertTrue(intro.contains("player.setOnCompletionListener { finish() }")) // row 1595
        assertTrue(intro.contains("player.setOnErrorListener { _, _, _ -> finish(); true }"))
                assertTrue(intro.contains("runCatching { player.release() }"))
        assertTrue(intro.contains("abandonAudioFocusRequest(focus)"))
        // Row 1356: a SurfaceView, never a TextureView (its frames wait for the busy main thread at cold start and fall behind
        // the sound); the poster (the video's own last frame) covers it before the first frame and during the fade.
        assertTrue(intro.contains("SurfaceView(ctx)"))
        assertFalse(intro.contains("TextureView") || intro.contains("VideoView("))
        // Review of row 1356: no poster before the first frame (hiding it waits for the main thread), and the cap counts
        // from the start of the video.
        assertTrue(intro.contains("if (ending) {"))
        assertFalse(intro.contains("!rendering"))
        assertTrue(intro.contains("delay(if (playing) INTRO_MAX_MS else INTRO_START_MS)"))
        assertTrue(intro.contains("it.visibility = if (ending) View.INVISIBLE else View.VISIBLE"))
        assertTrue(File(root, "app/src/main/res/drawable-nodpi/aura_intro_poster.webp").isFile)
    }

    @Test
    fun `Android 12 launch splash is black with no icon, so only the video shows`() {
        val styles = File(root, "app/src/main/res/values/styles.xml").readText()
        val theme = styles.substringAfter("<style name=\"Theme.echomusic\"").substringBefore("</style>")
        assertTrue(theme.contains("android:windowSplashScreenBackground\" tools:ignore=\"NewApi\">#000000"))
        assertTrue(theme.contains("android:windowSplashScreenAnimatedIcon\" tools:ignore=\"NewApi\">@drawable/aura_splash_blank"))
        assertTrue(theme.contains("android:windowBackground\">#000000"))
    }

    @Test
    fun `the launch image fade is asked for on Android 12 and later only`() {
        // Row 2353 (owner 2026-12-29, Amazon TV): below Android 12 the listener inflates the library's launch view, whose size is a
        // Theme.SplashScreen attribute Theme.echomusic does not define, and the app crashed on every start.
        val activity = main("MainActivity.kt")
        assertTrue(activity.contains("if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) splash.setOnExitAnimationListener {"))
        assertTrue(activity.split("setOnExitAnimationListener").size == 2)
    }

    @Test
    fun intro_is_only_the_double_pulse() {
        // Row 1530 (owner 2026-12-16): only the logo's two beats, then the app — a short clip and a short cap.
        val clip = File(root, "app/src/main/res/raw/aura_intro.mp4")
        assertTrue("clip too large for a 1.35 s intro", clip.length() < 300_000L)
        val intro = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/AuraColdStartIntro.kt").readText()
        val cap = Regex("INTRO_MAX_MS = ([0-9_]+)L").find(intro)!!.groupValues[1].replace("_", "").toLong()
        assertTrue("cap $cap ms keeps the app waiting after the two beats", cap <= 2_500L)
    }

    @Test
    fun intro_is_fast_and_silent() {
        // Row 1580 (owner 2026-12-16): «acelera la animación y quítale el audio» — 1.5× clip with no sound, no audio focus asked.
        val intro = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/AuraColdStartIntro.kt").readText()
        assertTrue(!intro.contains("requestAudioFocus"))
        val cap = Regex("INTRO_MAX_MS = ([0-9_]+)L").find(intro)!!.groupValues[1].replace("_", "").toLong()
        assertTrue("row 1595: room for a slow cold start, still short", cap <= 2_000L)
        val clip = File(root, "app/src/main/res/raw/aura_intro.mp4").readBytes()
        assertTrue("the clip carries a sound track", String(clip, Charsets.ISO_8859_1).indexOf("soun") < 0)
    }

    @Test
    fun intro_opens_onto_the_app() {
        // Row 1595 (owner, beta 5: «al final queda una pantalla negra y luego de golpe muestra la app»; replaces row 1589's
        // fade to black): the clip ends on the settled logo, its last frame stands in for the video, and both dissolve into
        // the app once it draws smoothly.
        val intro = File(root, "app/src/main/kotlin/com/music/echo/ui/screens/AuraColdStartIntro.kt").readText()
        assertFalse(intro.contains("INTRO_REVEAL_SCALE"))
        assertFalse(intro.contains("completed"))
        assertTrue(intro.contains("player.setOnCompletionListener { finish() }"))
        assertTrue(intro.contains("        if (ending) {\n            Image("))
        assertTrue(intro.contains("smooth = if (now - last < INTRO_SMOOTH_FRAME_NS) smooth + 1 else 0"))
        assertTrue(intro.contains("alpha.animateTo(0f, tween(INTRO_FADE_MS, easing = FastOutSlowInEasing))"))
        assertTrue(File(root, "app/src/main/res/raw/aura_intro.mp4").length() < 120_000L)
    }
}
