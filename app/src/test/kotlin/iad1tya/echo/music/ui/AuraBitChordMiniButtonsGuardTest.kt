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
 * Same row, «esa barra la siento muy delgada» = «todo el mini reproductor»: BitChord's MiniPlayer is 56 dp (40 dp cover + 8 + 8,
 * MiniPlayer.kt:119 / :440) and its glass accessory 48 dp (GlassNavBar.kt); the owner finds even that thin, so every phone mini
 * of the new design (glass bar and folded too) is the whole 64 dp slot: 48 dp cover, play 32 dp, next 26 dp, spinner 22 dp.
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
        val previous = mini.substringAfter("miniSkipsRoom && !bitChordTransport) {").substringBefore("Box(modifier = playMorph")
        assertTrue(previous.contains("contentDescription = stringResource(R.string.previous)"))
        val next = mini.substringAfter("if (widePillMode?.miniCompact != true && miniSkipsRoom) {")
        assertTrue(next.trimStart().startsWith("Box(nextConveyor) {\n                    AuraIconButton(\n                        icon = if (fixedGlass) AuraBitChordBarIcons.SkipNext else AuraIcons.SkipNext,"))
        // Review: TalkBack keeps previous and next as the pill's actions (BitChord's bar has no previous button).
        assertTrue(mini.contains("if (bitChordTransport && gesturesEnabled && !isListenTogetherGuest) {\n                    Modifier.semantics {\n                        customActions = buildList {"))
        assertTrue(mini.contains("CustomAccessibilityAction(previousLabel) {"))
        assertTrue(mini.contains("CustomAccessibilityAction(nextLabel) {"))
        // The home shortcut is not drawn by a route with the bar (see the MainActivity test below); its code stays for the
        // screens that own the whole window.
        assertTrue(mini.contains("visible = homeShortcut != null,"))
    }

    @Test
    fun `play pause morphs and next runs its conveyor, only on the new design's phone mini`() {
        assertTrue(mini.contains("val nextMotion = rememberAuraSkipMotion(active = bitChordTransport && gesturesEnabled)"))
        assertTrue(mini.contains("active = bitChordTransport && gesturesEnabled && !miniBuffering && !isListenTogetherGuest,"))
        assertTrue(mini.contains("val playMorph = if (bitChordTransport && !isListenTogetherGuest) {\n                Modifier.auraPlayPauseMorph(playPauseMotion, Icons.Rounded.PlayArrow, Icons.Rounded.Pause, AuraPalette.OnGround, playGlyphSize)"))
        assertTrue(mini.contains("Box(modifier = playMorph, contentAlignment = Alignment.Center) {"))
        assertTrue(mini.contains("if (bitChordTransport) nextMotion.onTap()"))
        // Review: the conveyor dims with the button (35 %).
        assertTrue(mini.contains("val nextEnabled = canSkipNext && !isListenTogetherGuest"))
        assertTrue(mini.contains("enabled = nextEnabled,"))
        assertTrue(mini.contains("val nextConveyor = if (bitChordTransport) {\n                Modifier.auraSkipConveyor(\n                    nextMotion,\n                    AuraBitChordBarIcons.SkipNext,\n                    if (nextEnabled) AuraPalette.OnGround else AuraPalette.OnGround.copy(alpha = AuraPalette.OnGround.alpha * 0.35f),\n                    26.dp,"))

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
        // Review: BitChord's rememberIsForeground — a change made in the background snaps instead of replaying on return.
        assertTrue(motion.contains("val shown = active && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)"))
        assertTrue(motion.contains("} else if (!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {\n                motion.wasVisible = false"))
        // Review 2: each ON_RESUME re-runs the effect (lock / unlock may never show `shown` false), so the first tap morphs.
        assertTrue(motion.contains("var resumes by remember { mutableIntStateOf(0) }"))
        assertTrue(motion.contains("if (event == Lifecycle.Event.ON_RESUME) {\n                resumes++"))
        assertTrue(motion.contains("LaunchedEffect(isPlaying, shown, resumes) {"))
    }

    @Test
    fun `spinner while buffering and BitChord's type, only on the new design's phone mini`() {
        assertTrue(mini.contains("val miniBuffering = bitChordTransport && gesturesEnabled && !isCasting && !isListenTogetherGuest &&\n                playbackState == Player.STATE_BUFFERING"))
        assertTrue(mini.contains("strokeWidth = 2.dp,"))
        assertTrue(mini.contains("modifier = Modifier.size(22.dp),"))
        // Review: the spinner sits over the live play button (tap still plays / pauses), TalkBack hears «Cargando».
        assertTrue(mini.contains("}.let { if (miniBuffering) \"\$loadingLabel, \$it\" else it },"))
        assertTrue(mini.contains("miniBuffering -> Color.Transparent"))
        assertTrue(!mini.contains("} else AuraIconButton("))
        assertTrue(!mini.contains("foldedAccessory -> 18.dp") && !mini.contains("glassAccessory -> 20.dp"))
        assertTrue(mini.contains("AuraType.MiniTitle.copy(fontSize = 16.sp, lineHeight = TextUnit.Unspecified)"))
        assertTrue(mini.contains("AuraType.MiniArtist.copy(fontSize = 14.sp, lineHeight = TextUnit.Unspecified)"))
        // «Todo el mini reproductor» taller than BitChord's: the 64 dp slot, 48 dp cover, play 32 dp everywhere, next 26 dp.
        assertTrue(mini.contains("val playGlyphSize = when {\n                fixedGlass -> 32.dp\n                else -> 25.dp\n            }"))
        assertTrue(mini.contains("size = if (bitChordTransport) 26.dp else if (fixedGlass) 25.dp else 22.dp,"))
        val shell = main("ui/newui/AuraShell.kt")
        assertTrue(shell.contains("private val AURA_MINI_TALL_INSET: Dp = 0.dp"))
        assertTrue(shell.contains("internal val AURA_MINI_TALL_ART: Dp = 48.dp"))
        // Owner 2026-12-11: wide capsule row fills 64 dp (0 inset); phone BitChord still uses tall inset.
        assertTrue(mini.contains("bitChordTransport -> AURA_MINI_TALL_INSET"))
        assertTrue(mini.contains("widePillMode != null -> 0.dp"))
        assertTrue(mini.contains("else -> AURA_MINI_BAR_INSET"))
        assertTrue(mini.contains("if (wideVideoThumb) AURA_MINI_TALL_ART * AURA_MINI_VIDEO_THUMB_RATIO else AURA_MINI_TALL_ART"))
        assertTrue(mini.contains("start = 12.dp,\n                            end = if (foldedAccessory) 0.dp else 8.dp,\n                            top = 8.dp,\n                            bottom = 8.dp,"))
        // Nothing overlaps it: the sheet rests 7 dp higher and every page's bottom inset grows by the same 7 dp.
        val fold = main("ui/newui/AuraNavFold.kt")
        assertTrue(fold.contains("else -> MiniPlayerHeight + AURA_NEW_DESIGN_MINI_GAP"))
        assertTrue(fold.contains("internal val AURA_NEW_DESIGN_MINI_GAP: Dp = 7.dp"))
        assertTrue(main("MainActivity.kt").contains("if (!playerBottomSheetState.isDismissed) bottom += MiniPlayerHeight\n                        // Row 1045"))
        assertTrue(main("MainActivity.kt").contains("if (newDesignPhone && navBarShown && !playerBottomSheetState.isDismissed) {\n                            bottom += iad1tya.echo.music.ui.newui.AURA_NEW_DESIGN_MINI_GAP\n                        }"))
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
        // Review: «Tu año en Aura» keeps the phone's whole height for its stories (no bar there); the wide capsule unchanged.
        assertTrue(phone.contains("currentRoute != \"spotify_login\" &&\n                        currentRoute?.startsWith(\"wrapped/\") != true"))
        assertTrue(!shown.substringBefore("} else if (newDesignPhone && !tvShell) {").contains("wrapped/"))
        assertTrue("previous design and TV keep shouldShowNavigationBar", shown.contains("} else {\n                    shouldShowNavigationBar\n                }"))
        // The shortcut still exists exactly where the bar is hidden.
        assertTrue(src.contains("if (!navBarShown && !tvShell) {\n                        { navController.goHomeAlways() }"))
    }

    @Test
    fun `pages that now sit over the bar clear it with the player-aware inset`() {
        // Review: Auto-EQ's headphone list and Theme's cards had fixed bottom paddings (96 / 120 dp) shorter than the bar + mini.
        val autoEq = main("ui/screens/equalizer/autoeq/AutoEqScreen.kt")
        assertTrue(autoEq.contains("val playerAwareBottom = iad1tya.echo.music.LocalPlayerAwareWindowInsets.current"))
        assertTrue(autoEq.contains("contentPadding = PaddingValues(bottom = maxOf(96.dp, playerAwareBottom)),"))
        assertTrue(!autoEq.contains("PaddingValues(bottom = 96.dp)"))
        val theme = main("ui/screens/settings/ThemeScreen.kt")
        assertTrue(theme.contains("(playerAwareBottom - innerPadding.calculateBottomPadding()).coerceAtLeast(0.dp) + 16.dp,"))
        assertTrue(theme.contains("contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = listBottom),"))
    }
}
