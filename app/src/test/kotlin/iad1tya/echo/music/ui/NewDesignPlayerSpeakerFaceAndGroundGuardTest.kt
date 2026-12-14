package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1047 — owner 2026-12-09, the new design's (TIDAL) player: (1) the top-right button is always a speaker («que no cambie a
 * otro icono»); (2) the lyrics wear the player's typeface; (3) the colour change on a new song is smooth («se ven los cuadros
 * por segundo»), without per-frame work at rest. The previous design and the TV keep their paths.
 */
class NewDesignPlayerSpeakerFaceAndGroundGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the header's output button is always the speaker, its sheet unchanged`() {
        val player = main("ui/newui/AuraPlayer.kt")
        val header = player.substringAfter("val newDesignHeader: @Composable (Modifier) -> Unit = { headerModifier ->")
            .substringBefore("val newDesignMenuExtras")
        assertTrue(header.contains("painter = painterResource(R.drawable.speaker_apple),"))
        assertFalse("no headphones' icon", header.contains("headset_applemusic"))
        assertFalse("no Bluetooth read for an icon", header.contains("rememberAuraBluetoothHeadphone()"))
        assertTrue("the same sheet", header.contains("showNewDesignAudioOutput = true"))
        // The previous design's queue bar keeps its swap.
        assertTrue(main("ui/newui/AuraQueue.kt").contains("if (isBluetoothConnected) R.drawable.headset_applemusic else R.drawable.speaker_apple,"))
    }

    @Test
    fun `the lyrics wear the player's face in the new design only`() {
        val lyrics = main("ui/component/Lyrics.kt")
        assertTrue(lyrics.contains("val LocalLyricsFontFamily = compositionLocalOf<androidx.compose.ui.text.font.FontFamily?> { null }"))
        val echo = main("ui/component/EchoMusicLyrics.kt")
        assertTrue(echo.contains("val lyricsFontFamily = LocalLyricsFontFamily.current"))
        assertEquals("both word styles", 2, Regex("""style = TextStyle\(\n\s+fontFamily = lyricsFontFamily,""").findAll(echo).count())
        val metro = main("ui/component/MetroLyrics.kt")
        assertTrue(metro.contains("    val lyricStyle = TextStyle(\n        fontFamily = LocalLyricsFontFamily.current,"))
        assertTrue("the glow in the same face", metro.contains("lyricStyle.fontFamily?.let { fontFamilyResolver.resolveAsTypeface(it, FontWeight.Bold).value }"))
        assertTrue(metro.contains("glowPaint.typeface = glowTypeface ?: android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)"))
        val palette = main("ui/newui/AuraPalette.kt")
        assertTrue(palette.contains("fun AuraLyricsInk(playerFace: Boolean = false, content: @Composable () -> Unit) {"))
        assertTrue(palette.contains("LocalLyricsFontFamily provides if (playerFace) AppFontFamily else LocalLyricsFontFamily.current,"))
        // The player's own face is AppFontFamily (row 1024 keeps it in the player).
        assertTrue(main("ui/newui/AuraType.kt").contains("val NewDesignPlayerTitle = TextStyle(\n        fontFamily = AppFontFamily,"))
        val player = main("ui/newui/AuraPlayer.kt")
        assertTrue("inline lyrics", player.contains("AuraLyricsInk(playerFace = newDesignPortrait) {"))
        assertTrue("full-screen lyrics", player.contains("lyricsFooter = lyricsFooter,\n                playerFace = newDesignPortrait,"))
        assertTrue(main("ui/newui/AuraLyricsScreen.kt").contains("AuraLyricsInk(playerFace = playerFace) {"))
        assertTrue("the queue's lyrics tab", main("ui/newui/AuraQueue.kt").contains("AuraLyricsInk(playerFace = newDesignGround) {"))
        File(root, "app/src/main/kotlin/com/music/echo/ui/tv").walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach {
            assertFalse(it.name, it.readText().contains("LocalLyricsFontFamily"))
        }
    }

    @Test
    fun `the player's ground eases on every frame, read only while drawing, and stops by itself`() {
        val palette = main("ui/newui/AuraPalette.kt")
        assertTrue(palette.contains("private var drawTransition by mutableFloatStateOf(1f)"))
        assertTrue(palette.contains("get() = playerGroundTarget?.let { eased(fromPlayerGround, it, drawTransition) } ?: Ground"))
        assertTrue(palette.contains("val smooth = groundTransitionEase(nowMs - transitionStartMs)\n        if (smooth > drawTransition) drawTransition = smooth"))
        assertTrue("a cut lands at once", palette.contains("if (!ease && drawTransition < 1f) drawTransition = 1f"))
        // Row 1296: what is drawn before the split cards' darkening (PlayerGroundDrawn = that, darkened while the two cards show).
        assertTrue("a skip starts from what is drawn", palette.contains("val player = playerGroundEased"))
        // One driver, a frame at a time, only while the ease runs (stepGroundTransition returns true at the end).
        assertTrue(palette.contains("while (!AuraPalette.stepGroundTransition(android.os.SystemClock.uptimeMillis())) {\n            withFrameMillis { }\n        }"))
        assertFalse("no 16 Hz timer", palette.contains("GROUND_TRANSITION_TICK_MS"))
        // The composed colours keep their 16 quantised writes per change.
        assertTrue(palette.contains("(kotlin.math.floor(groundTransitionEase(elapsedMs) * GROUND_TRANSITION_STEPS) / GROUND_TRANSITION_STEPS)"))
        val player = main("ui/newui/AuraPlayer.kt")
        // Row 1065 (review): the split pane's card too — the page beside it and the frame around it fade on every frame now.
        assertTrue(player.contains("drawnBase = if (newDesignOn && !isTvOrCar) { { AuraPalette.PlayerGroundDrawn } } else null,"))
        assertTrue("its own layer, read while drawing",
            player.contains("modifier.fillMaxSize().then(if (drawnBase != null) Modifier.graphicsLayer() else Modifier).drawBehind {\n            if (baseBrush != null) {\n                drawRect(baseBrush)\n            } else if (drawnBase == null || !AuraPalette.FlatGround) {\n                drawRect(drawnBase?.invoke() ?: base)"))
        assertTrue(main("ui/newui/AuraQueue.kt").contains("drawnBase = if (newDesignGround) { { AuraPalette.PlayerGroundDrawn } } else null,"))
        // Row 1148: the smooth tone is read while drawing, no longer in the cache block (which rebuilt on every frame of the ease).
        assertTrue(main("ui/newui/AuraBloom.kt").contains("if (!deep) drawRect(if (smooth) AuraPalette.PlayerGroundDrawn else AuraPalette.PlayerGround)"))
        assertTrue(main("ui/newui/AuraBloom.kt").contains("private val AuraPlayerDeepToneSmooth: () -> Color? = { auraPlayerDeepTone(smooth = true) }"))
        // Row 1047 review: the fill closes its own layer. Row 1065 (review): the lyrics fade on every frame in every layout now
        // (outside the new design's flat ground the drawn colour is the composed one, so the old design and TV are unchanged).
        assertTrue(main("ui/newui/AuraLyricsScreen.kt").contains(".auraScreenBackground(bloom, intensity = 0.55f, onPlayer = true),"))
        assertTrue(palette.contains("get() = playerGroundTarget?.let { eased(fromPlayerGround, it, drawTransition) } ?: Ground"))
        assertTrue(main("ui/newui/AuraBloom.kt").contains("fun Modifier.auraPlayerGroundFill(smooth: Boolean = true): Modifier = this.graphicsLayer().drawWithCache {"))
        assertTrue(Regex("""fun Modifier\.auraPlayerGroundFill[\s\S]*?\n\}\.then\(AuraDeepGroundElement\(if \(smooth\) AuraPlayerDeepToneSmooth else AuraPlayerDeepToneStepped\)\)\.graphicsLayer\(\)\n""").containsMatchIn(main("ui/newui/AuraBloom.kt")))
    }
}
