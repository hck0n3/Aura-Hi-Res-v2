package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-02: «Verifica que todas las animaciones sean fluidas en Aura». No device and no frame profiler in the
 * unit job, so what is pinned here is WHERE the work happens, as source text (the model: [PlayerSheetFluidityGuardTest],
 * [RecompositionScopeGuardTest]). What the eye sees is judged on the phone.
 */
class AnimationFluidityGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the shell glass is its tint only once the player sheet is fully open`() {
        val shell = main("ui/newui/AuraShell.kt")
        // Mini pill: only once it has faded out with the opening sheet (owner 2026-12-03: it keeps its glass mid-swipe;
        // owner 2026-12-05: and through the vertical drag while it shows).
        assertTrue(shell.contains("if (!glassLive && (pillInteractiveGlass ||"))
        // Phone bar: both glass recipes give way to the tint while it moves.
        val bar = shell.substringAfter("fun AuraNavigationBar(").substringBefore("private fun AuraNavIndicator(")
        assertTrue(bar.contains("val glassMoving = glassPaused()"))
        assertTrue(bar.contains("navHazeState != null && glassConfig.navBarEnabled && !glassMoving ->"))
        assertTrue(bar.contains("if (glassMoving) {\n                                    capsule.background(shellGlassTint)"))
        // Wide capsule: same rule.
        val capsule = shell.substringAfter("fun AuraWideNavCapsule(")
        assertTrue(capsule.contains("glassMoving && (liquidGlass || (hazeState != null && glass.navBarEnabled)) -> base.background(shellGlassTint)"))
        // Fed from the sheet, read INSIDE the bar (a lambda), never in MainActivity's large scope.
        val activity = main("MainActivity.kt")
        // Owner 2026-12-12: the bar keeps its glass through every gesture; the tint only once the player is fully open (bar off screen).
        assertTrue(activity.contains("val navGlassPaused = { !navHidden && !splitActive && playerBottomSheetState.isExpanded }"))
        assertTrue(activity.split("glassPaused = navGlassPaused,").size - 1 == 2)
        assertFalse(activity.contains("glassPaused = !"))
    }

    @Test
    fun `the mini pill keeps its glass while it shows during its gestures`() {
        // Registry row 939 (owner 2026-12-05): «no tiene que perder el efecto de cristal líquido… de arriba hacia abajo o a
        // los lados». The tint waits until the pill has faded out (miniAlpha 0, progress 0.25), not 1 dp of sheet travel.
        val player = main("ui/newui/AuraPlayer.kt")
        assertTrue(player.contains("val miniGlassLive by remember(state) { derivedStateOf { BottomSheetVisuals.miniAlpha(state.progress) > 0f } }"))
        assertTrue(player.contains("gesturesEnabled = state.isCollapsed,\n                glassLive = miniGlassLive,"))
        val mini = main("ui/newui/AuraShell.kt").substringAfter("fun AuraMiniPlayer(").substringBefore("private fun Modifier.pointerInputSwipe(")
        assertTrue(mini.contains("glassLive: Boolean = true,"))
        assertFalse("the glass no longer follows the touch gate", mini.contains("if (!gesturesEnabled && (pillInteractiveGlass ||"))
        // Touch stays on the sheet's rest (row 372). The interactive glass's press follows the finger through the sheet
        // drag and springs back on release: no fresh press state and no `interactive` flip the frame the sheet moves 1 dp
        // (that dropped the 1.04 swell and the highlight in one frame, mid-gesture).
        assertTrue(mini.contains("                        Modifier.liquidGlassInteractive("))
        assertFalse(mini.contains("key(gesturesEnabled)"))
        assertTrue(mini.contains("interactive = glassLive,"))
        assertTrue(mini.contains("val swipeEnabled = swipeThumbnailPref && !isListenTogetherGuest && gesturesEnabled"))
        // Sideways: the ground and the glass row ride the same offset before their clip, nothing gates the glass on the swipe.
        assertTrue(mini.split(".offset { IntOffset(offsetX.value.roundToInt(), 0) }\n                .clip(pillShape)").size - 1 == 2)
    }

    @Test
    fun `dragging the scrubber does not recompose the artwork block`() {
        val player = main("ui/newui/AuraPlayer.kt")
        val artwork = player.substringAfter("val artworkContent: @Composable (Modifier) -> Unit =")
            .substringBefore("val controlsContent: @Composable (Boolean) -> Unit")
        assertTrue(artwork.contains("val sliderPositionProvider = remember { { sliderPosition } }"))
        assertFalse(artwork.contains("rememberUpdatedState(sliderPosition)"))
    }

    @Test
    fun `the tab pill slides in the layout phase, not by recomposing`() {
        val indicator = main("ui/newui/AuraShell.kt").substringAfter("private fun AuraNavIndicator(")
            .substringBefore("internal fun auraNavCellAt(")
        assertTrue(indicator.contains(".offset { IntOffset(offsetX.value.roundToPx(), 0) }"))
        assertTrue(indicator.contains("val w = width.value.roundToPx()"))
        assertFalse("ni el desplazamiento ni el ancho se leen al componer", indicator.contains(".offset(x = offsetX.value)"))
        assertFalse(indicator.contains("val w = width.value\n"))
    }

    @Test
    fun `the pull-to-refresh pulse is read when drawing`() {
        val refresh = main("ui/newui/AuraPullRefresh.kt")
        assertTrue(refresh.contains(".drawBehind { drawRect(AuraPalette.Teal.copy(alpha = pulse?.value ?: pullAlpha)) }"))
        assertFalse("el pulso no se desenvuelve al componer", refresh.contains("val value by infinite.animateFloat("))
    }

    @Test
    fun `the listening mic pulses in its layer, not by recomposing the search bar`() {
        val search = main("ui/newui/AuraSearchScreen.kt")
        val mic = search.substringAfter("val micScale: State<Float>? = if (voiceActive) {").substringBefore("if (showSource)")
        assertTrue(mic.contains("val scale = micScale?.value ?: 1f"))
        assertFalse(mic.contains("label = \"micListeningScale\",\n            ).value"))
    }

    @Test
    fun `the player menu chevron turns in its layer`() {
        val menu = main("ui/newui/AuraPlayerMenu.kt").substringAfter("private fun AuraMenuExpandableSection(")
            .substringBefore("AnimatedVisibility(")
        assertTrue(menu.contains(".graphicsLayer { rotationZ = rotation }"))
        assertFalse(menu.contains(".rotate(rotation)"))
    }
}
