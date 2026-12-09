package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1045 (owner 2026-12-09): «Los botones del mini reproductor no coinciden con los de BitChord y su comportamiento».
 * Measured in kushagrasinghx/BitChord@06b6585: MiniPlayer.kt (play 32 dp in a 40 dp slot, 8 dp gap, next 25 dp squashed to 0.85,
 * spinner 22 dp / 2 dp stroke, title titleMedium 16 sp, artist bodyMedium 14 sp; no previous, no home, no progress line) and
 * GlassNavBar.kt (the accessory: the same two buttons, spinner 20 / 18 dp); PlayerPlayPauseMotion.kt and PlayerSkipMotion.kt
 * (the morph and the conveyor); MainActivity.kt (its tab bar under every page). The previous design, TV, car and wide windows
 * keep Aura's mini.
 */
class AuraBitChordMiniButtonsGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val mini by lazy {
        main("ui/newui/AuraShell.kt").substringAfter("fun AuraMiniPlayer(").substringBefore("internal fun Modifier.unstealableClick(")
    }

    @Test
    fun `the new design's phone mini has BitChord's play pause and next only`() {
        assertTrue(mini.contains("val bitChordTransport = fixedGlass && widePillMode == null"))
        // Previous leaves the new design's phone mini; next keeps the fold gate of row 1027.
        assertEquals(1, Regex("""if \(widePillMode\?\.miniCompact != true && miniSkipsRoom && !bitChordTransport\) \{""").findAll(mini).count())
        assertEquals(1, Regex("""if \(widePillMode\?\.miniCompact != true && miniSkipsRoom\) \{""").findAll(mini).count())
        val previous = mini.substringAfter("miniSkipsRoom && !bitChordTransport) {").substringBefore("val playGlyphSize")
        assertTrue(previous.contains("contentDescription = stringResource(R.string.previous)"))
        val next = mini.substringAfter("if (widePillMode?.miniCompact != true && miniSkipsRoom) {")
        assertTrue(next.trimStart().startsWith("AuraIconButton(\n                        icon = if (fixedGlass) AuraBitChordBarIcons.SkipNext else AuraIcons.SkipNext,"))
        // The home shortcut is not drawn by a route with the bar (see the MainActivity test below); its code stays for the
        // screens that own the whole window.
        assertTrue(mini.contains("visible = homeShortcut != null,"))
    }

    @Test
    fun `play pause morphs and next runs its conveyor, only on the new design's phone mini`() {
        assertTrue(mini.contains("val nextMotion = rememberAuraSkipMotion(active = bitChordTransport && gesturesEnabled)"))
        assertTrue(mini.contains("active = bitChordTransport && gesturesEnabled && !miniBuffering && !isListenTogetherGuest,"))
        assertTrue(mini.contains("if (bitChordTransport && !isListenTogetherGuest) {\n                            Modifier.auraPlayPauseMorph(playPauseMotion, Icons.Rounded.PlayArrow, Icons.Rounded.Pause, AuraPalette.OnGround, playGlyphSize)"))
        assertTrue(mini.contains("if (bitChordTransport) nextMotion.onTap()"))
        assertTrue(mini.contains("Modifier.auraSkipConveyor(nextMotion, AuraBitChordBarIcons.SkipNext, AuraPalette.OnGround, 25.dp)"))

        val motion = main("ui/newui/AuraBitChordMiniMotion.kt")
        assertTrue(motion.contains("internal const val AURA_PLAY_PAUSE_MORPH_DAMPING = Spring.DampingRatioLowBouncy"))
        assertTrue(motion.contains("internal const val AURA_PLAY_PAUSE_MORPH_STIFFNESS = Spring.StiffnessLow"))
        assertTrue(motion.contains("internal const val AURA_PLAY_PAUSE_DIP_SCALE = 0.12f"))
        assertTrue(motion.contains("internal const val AURA_PLAY_PAUSE_DIP_STIFFNESS = 2500f"))
        assertTrue(motion.contains("internal const val AURA_PLAY_PAUSE_RETURN_STIFFNESS = 322f"))
        assertTrue(motion.contains("internal const val AURA_PLAY_PAUSE_RETURN_DAMPING = 0.68f"))
        assertTrue(motion.contains("internal const val AURA_SKIP_DURATION_MS = 600"))
        assertTrue(motion.contains("internal const val AURA_SKIP_SETTLED = 0.90f"))
        // Battery: both draw from the draw phase only, at rest the button's own icon.
        assertTrue(motion.contains("onDrawWithContent {"))
        assertTrue(motion.contains("if (!motion.active.value || p == 0f || p >= AURA_SKIP_SETTLED) {\n            drawContent()"))
        assertTrue(!motion.contains("withFrameNanos") && !motion.contains("rememberInfiniteTransition"))
    }

    @Test
    fun `spinner while buffering and BitChord's type, only on the new design's phone mini`() {
        assertTrue(mini.contains("val miniBuffering = bitChordTransport && gesturesEnabled && !isCasting && !isListenTogetherGuest &&\n                playbackState == Player.STATE_BUFFERING"))
        assertTrue(mini.contains("strokeWidth = 2.dp,"))
        assertTrue(mini.contains("foldedAccessory -> 18.dp\n                                    glassAccessory -> 20.dp\n                                    else -> 22.dp"))
        assertTrue(mini.contains("AuraType.MiniTitle.copy(fontSize = 16.sp, lineHeight = TextUnit.Unspecified)"))
        assertTrue(mini.contains("AuraType.MiniArtist.copy(fontSize = 14.sp, lineHeight = TextUnit.Unspecified)"))
        // Row 1023 / 1027 sizes stay: 56 dp bar, 48 dp accessory, 32 / 29 / 24 dp play, 25 dp next.
        assertTrue(mini.contains("fixedGlass -> 32.dp"))
        assertTrue(mini.contains("glassAccessory -> 29.dp"))
        assertTrue(mini.contains("foldedAccessory -> 24.dp"))
        assertTrue(mini.contains("size = if (fixedGlass) 25.dp else 22.dp,"))
    }

    @Test
    fun `the previous design, TV, car and wide windows keep Aura's mini`() {
        // Everything new hangs on bitChordTransport (new design, not TV / car, not wide).
        assertTrue(mini.contains("icon = if (fixedGlass) AuraBitChordBarIcons.SkipPrevious else AuraIcons.SkipPrevious,"))
        assertTrue(mini.contains("effectiveIsPlaying -> if (fixedGlass) Icons.Rounded.Pause else AuraIcons.Pause"))
        assertTrue(mini.contains("else -> if (fixedGlass) Icons.Rounded.PlayArrow else AuraIcons.Play"))
        assertTrue(mini.contains("} else {\n                        AuraType.MiniTitle\n                    },"))
        assertTrue(mini.contains("} else AuraType.MiniArtist,"))
        assertTrue(mini.contains("else -> 25.dp"))
        assertTrue(mini.contains("} else Modifier.padding(start = 10.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),"))
        // The progress hairline (an Aura option BitChord does not have) is still drawn on every mini.
        assertTrue(mini.contains("colors = AuraPalette.ProgressSpectrum,"))
    }

    @Test
    fun `the new design's phone keeps the bottom bar under every page, so Home replaces the mini's shortcut`() {
        val src = main("MainActivity.kt")
        val shown = src.substringAfter("val navBarShown = if (auraWideBottom) {").substringBefore("val shellNavBarHeight")
        val routes = "!inOnboarding && currentRoute != \"update\" &&\n                        currentRoute != \"ambient_mode\" && currentRoute != \"login\" && currentRoute != \"spotify_login\""
        assertTrue("wide unchanged", shown.trimStart().startsWith(routes + "\n                } else if (newDesignPhone && !tvShell) {"))
        val phone = shown.substringAfter("} else if (newDesignPhone && !tvShell) {").substringBefore("} else {")
        assertTrue("same full-window screens as the wide capsule", phone.contains(routes))
        assertTrue("previous design and TV keep shouldShowNavigationBar", shown.contains("} else {\n                    shouldShowNavigationBar\n                }"))
        // The shortcut still exists exactly where the bar is hidden.
        assertTrue(src.contains("if (!navBarShown && !tvShell) {\n                        { navController.goHomeAlways() }"))
    }
}
