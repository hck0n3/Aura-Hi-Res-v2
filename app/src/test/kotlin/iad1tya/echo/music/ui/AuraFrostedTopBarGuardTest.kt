package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1026 — owner 2026-12-09 (beta6 «Aura = BitChord»): «ese blur que tira la parte de arriba de BitChord también lo
 * quiero». BitChord's top bar and top fade blur, as shared components (AuraFrostedTopBar.kt).
 *
 * Pinned as source text: the scroll reaches the chrome as lambdas (never values read by the screen), the alpha is read in
 * the draw phase, nothing runs forever, the haze is only drawn behind the glass gate (Liquid Glass on, Android 12+, not
 * Modo ligero) at the reduced input scale, and the controls keep 48 dp touch targets and their names.
 */
class AuraFrostedTopBarGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private val src: String by lazy {
        File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraFrostedTopBar.kt")
            .also { assertTrue("AuraFrostedTopBar.kt se movió", it.isFile) }
            .readText()
    }

    @Test
    fun `scrolled and the fade alpha are lambdas, derived, read by the chrome only`() {
        assertTrue(src.contains("    scrolled: () -> Boolean,\n"))
        assertTrue(src.contains("    topFadeAlpha: () -> Float,\n"))
        assertTrue(src.contains("    val scrolled: () -> Boolean,"))
        assertTrue(src.contains("    val topFadeAlpha: () -> Float,"))
        assertTrue(src.contains("scrolled = { scrolledState.value },"))
        assertTrue(src.contains("topFadeAlpha = { alphaState.value },"))
        assertTrue(src.contains("val scrolledState = derivedStateOf {"))
        assertTrue(src.contains("val alphaState = derivedStateOf {"))
        assertTrue("remembered per list, so the lambdas are stable", src.contains("return remember(listState, thresholdPx, fadeStart, fadeRamp) {"))
        // The fade only flips composition at 0; its value is read in graphicsLayer (draw phase).
        assertTrue(src.contains("val visible by remember { derivedStateOf { currentAlpha() > 0f } }"))
        assertEquals(2, Regex("""alpha = currentAlpha\(\)\.coerceIn\(0f, 1f\)""").findAll(src).count())
        assertTrue(src.contains(".graphicsLayer { alpha = titleAlpha.value }"))
    }

    @Test
    fun `nothing runs per frame on its own`() {
        listOf("rememberInfiniteTransition", "infiniteRepeatable", "withFrameNanos", "withFrameMillis", "while (true)", "LaunchedEffect", "repeatMode")
            .forEach { assertFalse("$it in the top chrome", src.contains(it)) }
    }

    @Test
    fun `the haze is only drawn behind the glass gate, at the reduced scale`() {
        assertTrue(
            src.contains("(LocalShellHazeState.current != null || phoneDetail) && isGlassSupported() && !rememberLeanMode()"),
        )
        // Row 1064 (review, owner beta9 «debería mantener el blur… como BitChord»): only the new design's artist and list pages on
        // the phone pass phoneDetail (their own page haze, not the shell's); every other caller keeps the Liquid Glass switch.
        assertTrue(src.contains("private fun auraTopFadeGlassOn(phoneDetail: Boolean = false): Boolean ="))
        assertEquals("one blur, no other haze effect", 1, Regex("""\.hazeEffect\(""").findAll(src).count())
        val gate = src.indexOf("if (auraTopFadeGlassOn(phoneDetail) && hazeState != null) {")
        assertTrue("the blur branch is gated", gate >= 0)
        val effect = src.indexOf(".hazeEffect(state = hazeState)")
        val fallback = src.indexOf("} else {", effect)
        assertTrue("hazeEffect inside the gated branch", effect > gate && fallback > effect)
        assertTrue(src.contains("if (auraTopFadeGlassOn(phoneDetail)) remember { HazeState() } else null"))
        assertTrue(src.contains("if (state == null) this else hazeSource(state)"))
        assertTrue(src.contains("inputScale = HazeInputScale.Fixed(AuraFixedGlass.HAZE_INPUT_SCALE)"))
        // The scrim fallback has no blur at all.
        assertFalse(src.substring(fallback).contains("blur"))
    }

    @Test
    fun `controls keep 48 dp touch targets and their names`() {
        assertTrue(src.contains("private val TouchSlack = (AuraSpacing.MinTouchTarget - AuraTopControlSize) / 2"))
        // The back is AuraDetailBackButton: 48 dp box, «Atrás» via auraButtonName.
        assertTrue(src.contains("AuraDetailBackButton(\n                onClick = onBack,\n                glass = true,"))
        val chrome = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraDetailChrome.kt").readText()
        assertTrue(chrome.contains(".size(AuraSpacing.MinTouchTarget)"))
        assertTrue(chrome.contains(".auraButtonName(stringResource(R.string.cd_back))"))
        // The pill is drawn inside the touch slack; the actions are not shrunk to 44 dp (BitChord does).
        assertTrue(src.contains(".padding(TouchSlack)\n                .auraTopControlGlass(AuraShapes.Pill),"))
        assertFalse(src.contains("LocalMinimumInteractiveComponentSize"))
        // The hidden title is not read twice by TalkBack.
        assertTrue(src.contains(".then(if (showTitle) Modifier else Modifier.clearAndSetSemantics { }),"))
    }

    @Test
    fun `a wide pill does not squeeze the scrolled title to nothing (row 1030 review)`() {
        // 3-4 actions (album, online list, Spotify / Apple list) reserved the pill's width on both sides: 0-4 dp of title.
        assertTrue(src.contains("private val MinCentredTitle = 64.dp"))
        assertTrue(src.contains(".onSizeChanged { barWidthPx = it.width }"))
        assertTrue(src.contains("barWidthPx.toDp() } - mirroredInset * 2 >= MinCentredTitle"))
        // Centred as before whenever it fits; otherwise the room between back and the pill.
        assertTrue(src.contains("if (titleFitsCentred) {"))
        // Second review of row 1030: beside the pill the title clears the back circle (66 dp), the wordmark keeps its inset.
        assertTrue(src.contains("Modifier.padding(start = if (onBack != null) BackCircleClear else leftInset, end = max(ActionsInset, actionsReserve))"))
        assertTrue(src.contains("private val BackCircleClear = 66.dp"))
    }
}
