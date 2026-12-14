package iad1tya.echo.music.ui.component

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1224 (owner 2026-12-14: «LA BARRA O LINEA DE TIEMPO DE LA CANCION NO ES COMO LA DE LEVYRA»): the «Forma de
 * onda» bar is drawn as Levyra's (LUC4N3X/Levyra-deepsound@6749643, PremiumSeekbar with the notched thumb of its default Flow
 * player): its numbers, its geometry, its own thumb instead of Material's 4 × 44 dp handle, and nothing per frame (rule 7).
 */
class WaveformSeekTrackLevyraTest {

    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun source(path: String): String =
        File(repoRoot, path).also { assertTrue("$path moved: update this test", it.isFile) }.readText()

    private val component = "app/src/main/kotlin/com/music/echo/ui/component"

    @Test
    fun `Levyra's numbers`() {
        assertEquals(96, WAVEFORM_BAR_COUNT)
        assertEquals(5f, WAVEFORM_RAIL.value)
        assertEquals(8f, WAVEFORM_RAIL_DRAGGED.value)
        assertEquals(7f, WAVEFORM_THUMB_RADIUS.value)
        assertEquals(10f, WAVEFORM_THUMB_RADIUS_DRAGGED.value)
        assertEquals(3f, WAVEFORM_NOTCH_GAP.value)
        assertEquals(2f, WAVEFORM_BAR_WIDTH.value)
        assertEquals(10f, WAVEFORM_BAR_MAX_HALF.value)
        assertEquals(0.72f, WAVEFORM_BAR_MIN_HALF_OF_RAIL)
        assertEquals(0.46f, WAVEFORM_UNPLAYED_ALPHA)
        assertEquals(0.32f, WAVEFORM_BUFFERED_ALPHA)
        // The rail holds the tallest bar (20 dp) and the dragged thumb with its clear ring (26 dp).
        assertTrue(WAVEFORM_TRACK_HEIGHT.value >= 2 * (WAVEFORM_THUMB_RADIUS_DRAGGED.value + WAVEFORM_NOTCH_GAP.value))
    }

    @Test
    fun `the thumb stays whole on the rail at both ends`() {
        assertEquals(7f, waveformHandleOffset(0f, 300f, 7f))
        assertEquals(293f, waveformHandleOffset(1f, 300f, 7f))
        assertEquals(150f, waveformHandleOffset(0.5f, 300f, 7f))
        assertEquals(7f, waveformHandleOffset(-1f, 300f, 7f))
        assertEquals(5f, waveformHandleOffset(0.9f, 10f, 7f))
        assertEquals(0f, waveformHandleOffset(Float.NaN, 300f, 7f))
        assertEquals(0f, waveformHandleOffset(0.5f, 0f, 7f))
    }

    @Test
    fun `bars stand from 72 percent of the rail to 10 dp, and lie on the rail when paused or dragged`() {
        val eps = 1e-4f
        assertEquals(3.6f, waveformBarHalfHeight(0f, 5f, 10f, 1f), eps)
        assertEquals(10f, waveformBarHalfHeight(1f, 5f, 10f, 1f), eps)
        assertEquals(6.8f, waveformBarHalfHeight(0.5f, 5f, 10f, 1f), eps)
        assertEquals(10f, waveformBarHalfHeight(2f, 5f, 10f, 1f), eps)
        for (level in listOf(0f, 0.4f, 1f)) assertEquals(2.5f, waveformBarHalfHeight(level, 5f, 10f, 0f), eps)
        assertEquals(2.5f + (10f - 2.5f) / 2f, waveformBarHalfHeight(1f, 5f, 10f, 0.5f), eps)
    }

    @Test
    fun `the bar draws its own notched thumb, not Material's handle, and nothing runs per frame`() {
        val slider = source("$component/PlayerSlider.kt")
        val branch = slider.substringAfter("SliderStyle.WAVEFORM -> {").substringBefore("\n        }\n")
        assertTrue(branch.contains("thumb = { Spacer(modifier = Modifier.size(0.dp)) },"))
        assertTrue(branch.contains("interactionSource = railInteraction,"))
        assertTrue(branch.contains("WaveformSliderTrack(sliderState = sliderState, colors = colors, enabled = enabled, levels = levels) { railMotion }"))
        // Only on a drag or a play/pause: no clock, no loop, no per-frame effect.
        assertTrue(branch.contains("targetValue = if (railDragged) 1f else 0f,"))
        assertTrue(branch.contains("targetValue = if (isPlaying && !railDragged) 1f else 0f,"))
        for (banned in listOf("rememberInfiniteTransition", "LaunchedEffect", "withFrameNanos", "withFrameMillis", "delay(", "Animatable(")) {
            assertFalse(banned, branch.contains(banned))
        }
        val track = source("$component/WaveformSeekTrack.kt")
        val draw = track.substringAfter("internal fun WaveformSliderTrack(").substringAfter("onDrawBehind {")
        assertTrue(draw.contains("val now = motion()"))
        assertTrue(draw.contains("clipPath(notch, ClipOp.Difference) {"))
        assertTrue(draw.contains("drawCircle(thumb, thumbRadius, Offset(headX, y))"))
        assertTrue("no levels yet: Levyra's plain rail, not a row of flat bars", draw.contains("piece(played, start, head)"))
        assertFalse(track.contains("WaveSeekEnvelope.RESTING"))
        // The motion states are read while drawing only.
        val body = track.substringAfter("internal fun WaveformSliderTrack(").substringBefore("onDrawBehind {")
        assertFalse(body.contains(".scrub.value") || body.contains("scrub?.value") || body.contains("swell?.value"))
        // Review 1: Levyra's alpha floors only while enabled (a Listen Together guest keeps the faint disabled rail).
        assertTrue(body.contains("val unplayedBars = if (enabled) rest.copy(alpha = maxOf(rest.alpha, WAVEFORM_UNPLAYED_ALPHA)) else rest"))
        assertTrue(body.contains("val bufferedRail = if (enabled) rest.copy(alpha = maxOf(rest.alpha, WAVEFORM_BUFFERED_ALPHA)) else rest"))
        // Review 1: the new design bleeds the slider 2 dp past the column while the times sit 2 dp inside it; the rail is
        // drawn that far in, never closer to the edge than Levyra's half-rail cap, and only the waveform style takes it.
        assertTrue(draw.contains("val start = maxOf(rail / 2f, (now?.inset ?: 0.dp).toPx())"))
        assertTrue(draw.contains("val length = (size.width - 2f * start).coerceAtLeast(0f)"))
        assertTrue(branch.contains("WaveformRailMotion(railScrub, railSwell, railBuffered, waveformRailInset)"))
        val player = source("app/src/main/kotlin/com/music/echo/ui/newui/AuraPlayer.kt")
        assertTrue(player.contains("waveformRailInset = if (tidal != null) TIDAL_SLIDER_BLEED * 2 else 0.dp,"))
        assertTrue(player.contains("Modifier.height(tidal.timesHeight + tidal.timesToTransport).padding(horizontal = TIDAL_SLIDER_BLEED)"))
        assertTrue(player.contains(".then(if (tidal != null) Modifier.auraBleedHorizontal(TIDAL_SLIDER_BLEED) else Modifier)"))
        assertTrue("attribution header", slider.startsWith("/*\n * The SliderStyle.WAVEFORM branch's drag and play/pause animations are adapted from Levyra-deepsound"))
        assertTrue(slider.substringBefore("package ").contains("SPDX-License-Identifier: GPL-3.0-only"))
        // The settings preview shows the same thumb.
        val settings = source("app/src/main/kotlin/com/music/echo/ui/screens/settings/AppearanceSettings.kt")
        val preview = settings.substringAfter("val waveformPreviewLevels = remember {").substringBefore("WaveformSliderTrack(")
        assertTrue(preview.contains("thumb = { Spacer(modifier = Modifier.size(0.dp)) },"))
    }
}
