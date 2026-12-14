/*
 * The SliderStyle.WAVEFORM branch's drag and play/pause animations are adapted from Levyra-deepsound
 * (https://github.com/LUC4N3X/Levyra-deepsound), commit 6749643, app/src/main/java/com/luc4n3x/levyra/ui/components/PremiumSeekbar.kt
 * (scrubAmount, waveIntensity) and ui/theme/LevyraMotion.kt (its expressive spring).
 * Copyright 2026 LUC4N3X and Levyra contributors. SPDX-License-Identifier: GPL-3.0-only
 * Modified for Aura Hi-Res (registry row 1224): Material's drag interaction instead of Levyra's gesture detector, always
 * animated, handed to the rail as states read while drawing. The rest of this file is Aura's own. See THIRD-PARTY-NOTICES.md.
 */


package iad1tya.echo.music.ui.component

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.constants.SliderStyle
import iad1tya.echo.music.constants.SliderStyleKey
import iad1tya.echo.music.constants.SquigglySliderKey
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberPerfGatedBoolean

/**
 * THE player timeline. One implementation, shared by every player shape.
 *
 * `SliderStyleKey` + `SquigglySliderKey` select between the four styles the Ajustes screen offers —
 * DEFAULT, WAVY (Material 3 expressive), WAVY+squiggly and SLIM. **This composable is the single read
 * site of both preferences**, so a player shape honours the setting by calling it and cannot honour it
 * halfway. Duplicating this `when` elsewhere is how the two copies drift and how "Estilo de la barra de
 * progreso" turns into a control that does nothing.
 *
 * Presentation only: the caller keeps owning the seek (`player.seekTo` / `castHandler.seekTo`) through
 * [onValueChange] / [onValueChangeFinished], exactly as before.
 *
 * @param colors the caller's palette — each player shape tints its own timeline.
 * @param isPlaying drives the wave animation of the two WAVY styles (a paused wave flattens).
 * @param enabled false disables ALL four styles. Previously only DEFAULT and SLIM were disabled, so a
 *   Listen Together guest could still scrub a wavy timeline; the guard is now uniform.
 * @param slimTrackGrowsOnDrag SLIM only: grow the track 10→16 dp while touched. The classic player's
 *   "nuevo diseño" turns this off, so it stays a parameter instead of a second copy of the style.
 * @param activeTrackPaint optional painter for the PLAYED segment (the new UI's animated cover gradient,
 *   owner 2026-10-09). Used by DEFAULT (with a buffered extent) and SLIM, and only while [enabled]: a
 *   disabled timeline keeps its grey disabled colours. The two WAVY styles draw their own wave and keep
 *   the flat [SliderColors]. Null — every classic caller — is byte-identical to before.
 */
@Composable
fun PlayerProgressSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    colors: SliderColors,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    slimTrackGrowsOnDrag: Boolean = true,
    /** D3: fraction (0..1) of the timeline already buffered, drawn as a translucent inactive track. */
    bufferedFraction: Float? = null,
    activeTrackPaint: PlayerSliderActivePaint? = null,
    /**
     * Owner 2026-12-09 (registry 1020): non-null = the new design, whose DEFAULT style is TIDAL's bar, measured on his
     * screenshots — a 4 dp rail, the played part these colours' [SliderColors.activeTrackColor], the rest their
     * [SliderColors.inactiveTrackColor], an 8 × 16 dp pill thumb with a 6 dp clear gap on each side, no buffered extent and no
     * [activeTrackPaint]. The other styles stay what Ajustes picks, with [colors], so the setting is never dead.
     */
    tidalColors: SliderColors? = null,
    /**
     * WAVEFORM only (row 1224 review): where the waveform rail's ends sit from the slider's sides, for a caller that widened the
     * slider past its time labels (the new design's [tidalColors] layout bleeds 2 dp each side). Touch target unchanged.
     */
    waveformRailInset: Dp = 0.dp,
) {
    val activePaint = if (enabled) activeTrackPaint else null
    val sliderStyle by rememberEnumPreference(SliderStyleKey, SliderStyle.DEFAULT)
    val squigglySlider by rememberPerfGatedBoolean(SquigglySliderKey, false)

    if (tidalColors != null && sliderStyle == SliderStyle.DEFAULT) {
        val state = remember(valueRange) { SliderState(value, trackRange = valueRange) }
        state.value = value
        Slider(
            state = state,
            onValueChange = { if (enabled) onValueChange(it) },
            onValueChangeFinished = { if (enabled) onValueChangeFinished() },
            enabled = enabled,
            colors = tidalColors,
            // The thumb's own width is what Material insets the rail by, so its centre runs exactly end to end.
            thumb = {
                Box(
                    Modifier
                        .size(TIDAL_THUMB_WIDTH, TIDAL_THUMB_HEIGHT)
                        .background(
                            if (enabled) tidalColors.thumbColor else tidalColors.disabledThumbColor,
                            RoundedCornerShape(TIDAL_THUMB_WIDTH / 2),
                        ),
                )
            },
            track = { sliderState -> TidalSliderTrack(sliderState, tidalColors, enabled) },
            modifier = modifier,
        )
        return
    }

    // AUDIT (explorer report) — two corrections to the first D3 pass:
    // 1. NO dedicated scrub haptic: MainActivity's GLOBAL haptics layer (MainActivity.kt:819-843)
    //    already fires CLOCK_TICK on every over-slop drag, throttled 100ms — a second tick here
    //    double-buzzes. The scrub feel ships with zero new code.
    // 2. The DEFAULT style keeps its NATIVE M3 track unless the caller actually reports a buffered
    //    extent (newui passes it; the classic player doesn't) — a caller that doesn't know the
    //    buffer renders byte-identical to before, so no style changes look on any device we
    //    couldn't see. The shared interaction source stays for future use.

    when (sliderStyle) {
        SliderStyle.DEFAULT -> {
            if (bufferedFraction != null) {
                val state = remember(valueRange) { SliderState(value, trackRange = valueRange) }
                state.value = value
                Slider(
                    state = state,
                    onValueChange = { if (enabled) onValueChange(it) },
                    onValueChangeFinished = { if (enabled) onValueChangeFinished() },
                    enabled = enabled,
                    colors = colors,
                    track = { sliderState ->
                        BufferedSliderTrack(
                            sliderState = sliderState,
                            colors = colors,
                            bufferedFraction = bufferedFraction,
                            activePaint = activePaint,
                        )
                    },
                    modifier = modifier,
                )
            } else {
                Slider(
                    value = value,
                    valueRange = valueRange,
                    onValueChange = { if (enabled) onValueChange(it) },
                    onValueChangeFinished = { if (enabled) onValueChangeFinished() },
                    enabled = enabled,
                    colors = colors,
                    modifier = modifier,
                )
            }
        }

        SliderStyle.WAVY -> {
            if (squigglySlider) {
                SquigglySlider(
                    value = value,
                    valueRange = valueRange,
                    onValueChange = { if (enabled) onValueChange(it) },
                    onValueChangeFinished = { if (enabled) onValueChangeFinished() },
                    enabled = enabled,
                    colors = colors,
                    isPlaying = isPlaying,
                    modifier = modifier,
                )
            } else {
                WavySlider(
                    value = value,
                    valueRange = valueRange,
                    onValueChange = { if (enabled) onValueChange(it) },
                    onValueChangeFinished = { if (enabled) onValueChangeFinished() },
                    enabled = enabled,
                    colors = colors,
                    isPlaying = isPlaying,
                    modifier = modifier,
                )
            }
        }

        SliderStyle.SLIM -> {
            val trackInteractionSource = remember { MutableInteractionSource() }
            val isTrackDragged by trackInteractionSource.collectIsDraggedAsState()
            val isTrackPressed by trackInteractionSource.collectIsPressedAsState()
            val isTrackActive = (isTrackDragged || isTrackPressed) && slimTrackGrowsOnDrag

            val trackHeight by animateDpAsState(
                targetValue = if (isTrackActive) 16.dp else 10.dp,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
                label = "trackHeight",
            )

            val state = remember(valueRange) { SliderState(value, trackRange = valueRange) }
            state.value = value
            Slider(
                state = state,
                onValueChange = { if (enabled) onValueChange(it) },
                onValueChangeFinished = { if (enabled) onValueChangeFinished() },
                enabled = enabled,
                interactionSource = trackInteractionSource,
                thumb = { Spacer(modifier = Modifier.size(0.dp)) },
                track = { sliderState ->
                    PlayerSliderTrack(
                        sliderState = sliderState,
                        trackHeight = trackHeight,
                        colors = colors,
                        activePaint = activePaint,
                    )
                },
                modifier = modifier,
            )
        }

        // Registry row 1201 (owner 2026-12-14): the song's waveform, the played part tinted. Same Material Slider and the
        // same callbacks as the other styles, so dragging and seeking are unchanged; only the rail is drawn differently.
        SliderStyle.WAVEFORM -> {
            val levels = rememberWaveSeekLevels()
            val state = remember(valueRange) { SliderState(value, trackRange = valueRange) }
            state.value = value
            // Row 1224 (owner 2026-12-14, «no es como la de Levyra»): Levyra's bar draws its own round thumb in the rail, so
            // Material's 4 × 44 dp handle gives way to nothing (as SLIM does). Dragging grows rail and thumb with Levyra's
            // spring; paused or dragged, the bars lie down on the rail in 180 ms. Both run only on those events, never on the
            // position tick (rule 7), and the rail reads them while drawing.
            val railInteraction = remember { MutableInteractionSource() }
            val railDragged by railInteraction.collectIsDraggedAsState()
            val railScrub = animateFloatAsState(
                targetValue = if (railDragged) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.64f, stiffness = 460f),
                label = "waveformScrub",
            )
            val railSwell = animateFloatAsState(
                targetValue = if (isPlaying && !railDragged) 1f else 0f,
                animationSpec = tween(durationMillis = 180),
                label = "waveformSwell",
            )
            val railBuffered = rememberUpdatedState(bufferedFraction)
            val railMotion = remember(railScrub, railSwell, railBuffered, waveformRailInset) {
                WaveformRailMotion(railScrub, railSwell, railBuffered, waveformRailInset)
            }
            Slider(
                state = state,
                onValueChange = { if (enabled) onValueChange(it) },
                onValueChangeFinished = { if (enabled) onValueChangeFinished() },
                enabled = enabled,
                colors = colors,
                interactionSource = railInteraction,
                thumb = { Spacer(modifier = Modifier.size(0.dp)) },
                track = { sliderState ->
                    WaveformSliderTrack(sliderState = sliderState, colors = colors, enabled = enabled, levels = levels) { railMotion }
                },
                modifier = modifier,
            )
        }
    }
}

/**
 * Paints the PLAYED segment of the timeline instead of a flat [SliderColors.activeTrackColor] line.
 * Called from the track's draw phase only — an implementation may read snapshot state there (an
 * animation clock, the palette) and it then invalidates the track's DRAW, never a recomposition.
 */
interface PlayerSliderActivePaint {
    /**
     * Draws the played segment from [start] to [end] with a round-capped stroke of [strokeWidth] px,
     * plus any decoration at [end] (the play head). [trackWidth] is the whole rail, in px.
     */
    fun drawPlayed(scope: DrawScope, start: Offset, end: Offset, strokeWidth: Float, trackWidth: Float)
}

/** The track's own layer when it animates: a paint step then re-records this canvas, not the player. */
private fun Modifier.activePaintLayer(activePaint: PlayerSliderActivePaint?): Modifier =
    if (activePaint != null) this.graphicsLayer() else this

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerSliderTrack(
    sliderState: SliderState,
    modifier: Modifier = Modifier,
    colors: SliderColors = SliderDefaults.colors(),
    trackHeight: Dp = 10.dp,
    activePaint: PlayerSliderActivePaint? = null,
) {
    val inactiveTrackColor = colors.inactiveTrackColor
    val activeTrackColor = colors.activeTrackColor
    val inactiveTickColor = colors.inactiveTickColor
    val activeTickColor = colors.activeTickColor
    val valueRange = sliderState.trackRange
    Canvas(
        modifier
            .fillMaxWidth()
            .height(trackHeight)
            .activePaintLayer(activePaint)
    ) {
        drawTrack(
            stepsToTickFractions(sliderState.steps),
            0f,
            calcFraction(
                valueRange.start,
                valueRange.endInclusive,
                sliderState.value.coerceIn(valueRange.start, valueRange.endInclusive)
            ),
            inactiveTrackColor,
            activeTrackColor,
            inactiveTickColor,
            activeTickColor,
            trackHeight,
            activePaint,
        )
    }
}

private fun DrawScope.drawTrack(
    tickFractions: FloatArray,
    activeRangeStart: Float,
    activeRangeEnd: Float,
    inactiveTrackColor: Color,
    activeTrackColor: Color,
    inactiveTickColor: Color,
    activeTickColor: Color,
    trackHeight: Dp = 2.dp,
    activePaint: PlayerSliderActivePaint? = null,
) {
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val sliderLeft = Offset(0f, center.y)
    val sliderRight = Offset(size.width, center.y)
    val sliderStart = if (isRtl) sliderRight else sliderLeft
    val sliderEnd = if (isRtl) sliderLeft else sliderRight
    val tickSize = 2.0.dp.toPx()
    val trackStrokeWidth = trackHeight.toPx()
    drawLine(
        inactiveTrackColor,
        sliderStart,
        sliderEnd,
        trackStrokeWidth,
        StrokeCap.Round
    )
    val sliderValueEnd = Offset(
        sliderStart.x +
                (sliderEnd.x - sliderStart.x) * activeRangeEnd,
        center.y
    )
    val sliderValueStart = Offset(
        sliderStart.x +
                (sliderEnd.x - sliderStart.x) * activeRangeStart,
        center.y
    )
    if (activePaint != null) {
        activePaint.drawPlayed(this, sliderValueStart, sliderValueEnd, trackStrokeWidth, size.width)
    } else {
        drawLine(
            activeTrackColor,
            sliderValueStart,
            sliderValueEnd,
            trackStrokeWidth,
            StrokeCap.Round
        )
    }
    for (tick in tickFractions) {
        val outsideFraction = tick > activeRangeEnd || tick < activeRangeStart
        drawCircle(
            color = if (outsideFraction) inactiveTickColor else activeTickColor,
            center = Offset(lerp(sliderStart, sliderEnd, tick).x, center.y),
            radius = tickSize / 2f
        )
    }
}

// TIDAL's bar, measured on the owner's five screenshots (1080 px wide at 2.625 px/dp): rail rows 1964–1974 (11 px), thumb
// 21 × 42 px, 15–16 px clear on each side of it, the rail's ends where the thumb's centre stops (x 68 and 1011).
internal val TIDAL_TRACK_HEIGHT = 4.dp
internal val TIDAL_THUMB_WIDTH = 8.dp
internal val TIDAL_THUMB_HEIGHT = 16.dp
internal val TIDAL_THUMB_GAP = 6.dp

/**
 * The two segments of TIDAL's rail, each round-capped, with [gapHalf] cleared around the thumb's centre at [fraction] of
 * [width]. Returns (playedStart, playedEnd, restStart, restEnd) in px from the rail's start; an end ≤ its start means the
 * segment is not drawn. Pure, for test.
 */
internal fun tidalSliderSegments(width: Float, fraction: Float, gapHalf: Float): FloatArray {
    val centre = width * fraction.coerceIn(0f, 1f)
    return floatArrayOf(0f, centre - gapHalf, centre + gapHalf, width)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TidalSliderTrack(sliderState: SliderState, colors: SliderColors, enabled: Boolean) {
    val played = if (enabled) colors.activeTrackColor else colors.disabledActiveTrackColor
    val rest = if (enabled) colors.inactiveTrackColor else colors.disabledInactiveTrackColor
    val valueRange = sliderState.trackRange
    Canvas(Modifier.fillMaxWidth().height(TIDAL_TRACK_HEIGHT)) {
        val fraction = calcFraction(
            valueRange.start,
            valueRange.endInclusive,
            sliderState.value.coerceIn(valueRange.start, valueRange.endInclusive),
        )
        val stroke = size.height
        val cap = stroke / 2f
        val segments = tidalSliderSegments(size.width, fraction, (TIDAL_THUMB_WIDTH / 2 + TIDAL_THUMB_GAP).toPx())
        val rtl = layoutDirection == LayoutDirection.Rtl
        fun x(px: Float) = if (rtl) size.width - px else px
        fun segment(color: Color, start: Float, end: Float) {
            // A round cap adds half the stroke at each end: inset by it so the segment ENDS where Tidal's does.
            if (end - start < stroke) return
            drawLine(color, Offset(x(start + cap), center.y), Offset(x(end - cap), center.y), stroke, StrokeCap.Round)
        }
        segment(played, segments[0], segments[1])
        segment(rest, segments[2], segments[3])
    }
}

private fun stepsToTickFractions(steps: Int): FloatArray {
    return if (steps == 0) floatArrayOf() else FloatArray(steps + 2) { it.toFloat() / (steps + 1) }
}

private fun calcFraction(a: Float, b: Float, pos: Float) =
    (if (b - a == 0f) 0f else (pos - a) / (b - a)).coerceIn(0f, 1f)

/**
 * D3: the DEFAULT style's track with the buffered extent drawn as a translucent inactive-bar
 * segment. The buffered segment sits BETWEEN the played value and the buffered end — the visual
 * language every 2026 streaming player uses (YTM/Spotify), so the user can see how much of the
 * song is safely cached ahead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BufferedSliderTrack(
    sliderState: SliderState,
    modifier: Modifier = Modifier,
    colors: SliderColors = SliderDefaults.colors(),
    bufferedFraction: Float? = null,
    activePaint: PlayerSliderActivePaint? = null,
) {
    val inactiveTrackColor = colors.inactiveTrackColor
    val activeTrackColor = colors.activeTrackColor
    val bufferedColor = activeTrackColor.copy(alpha = 0.30f)
    val valueRange = sliderState.trackRange
    val fraction = calcFraction(
        valueRange.start,
        valueRange.endInclusive,
        sliderState.value.coerceIn(valueRange.start, valueRange.endInclusive),
    )
    val buffered = (bufferedFraction ?: 0f).coerceIn(0f, 1f)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(14.dp)
            .activePaintLayer(activePaint)
    ) {
        val stroke = 10.dp.toPx()
        val y = center.y
        // Full inactive rail.
        drawLine(inactiveTrackColor, Offset(0f, y), Offset(size.width, y), stroke, StrokeCap.Round)
        // Buffered ahead of the played position (only when it actually extends past it).
        if (buffered > fraction) {
            val startX = size.width * fraction
            val endX = size.width * buffered
            drawLine(bufferedColor, Offset(startX, y), Offset(endX, y), stroke, StrokeCap.Round)
        }
        // Played portion.
        if (activePaint != null) {
            activePaint.drawPlayed(this, Offset(0f, y), Offset(size.width * fraction, y), stroke, size.width)
        } else {
            drawLine(
                activeTrackColor,
                Offset(0f, y),
                Offset(size.width * fraction, y),
                stroke,
                StrokeCap.Round,
            )
        }
    }
}
