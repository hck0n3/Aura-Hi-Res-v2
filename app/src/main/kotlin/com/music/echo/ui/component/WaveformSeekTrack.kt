/*
 * The bar drawing is adapted from Levyra-deepsound (https://github.com/LUC4N3X/Levyra-deepsound), commit 6749643,
 * app/src/main/java/com/luc4n3x/levyra/ui/components/PremiumSeekbar.kt (PremiumSeekbar with a notched thumb, as its default
 * Flow player draws it: drawMeasuredWaveform, drawNotchedThumb, the rail, its end stop and the buffered part) and
 * SeekbarGeometry.kt (seekbarHandleCenterX).
 * Copyright 2026 LUC4N3X and Levyra contributors. SPDX-License-Identifier: GPL-3.0-only
 * Modified for Aura Hi-Res (registry rows 1201, 1224): Material's SliderColors (enabled and disabled), right-to-left, the
 * notch clipped out instead of an offscreen layer, no tweened position between ticks and no decorative wave (rule 7).
 * See THIRD-PARTY-NOTICES.md.
 */
package iad1tya.echo.music.ui.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.playback.waveseek.WaveSeekDecoder
import iad1tya.echo.music.playback.waveseek.WaveSeekEnvelope
import iad1tya.echo.music.playback.waveseek.WaveSeekRules
import iad1tya.echo.music.playback.waveseek.WaveSeekRuntime
import iad1tya.echo.music.playback.waveseek.WaveSeekStore
import iad1tya.echo.music.playback.waveseek.waveSeekBars
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Height of the waveform rail; the bars are drawn inside it, centred. */
internal val WAVEFORM_TRACK_HEIGHT = 28.dp

// Registry row 1224 (owner 2026-12-14: «no es como la de Levyra»): Levyra's own numbers (PlayerDesign.kt, PremiumSeekbar.kt,
// PlayerProgress.kt at 6749643). The rail and the thumb grow while dragged; a standing bar's half-height runs from 72 % of the
// rail (the shortest bar is 1.44 × the rail) up to 10 dp (a 20 dp bar).
internal const val WAVEFORM_BAR_COUNT = 96
internal val WAVEFORM_RAIL = 5.dp
internal val WAVEFORM_RAIL_DRAGGED = 8.dp
internal val WAVEFORM_THUMB_RADIUS = 7.dp
internal val WAVEFORM_THUMB_RADIUS_DRAGGED = 10.dp
internal val WAVEFORM_NOTCH_GAP = 3.dp
internal val WAVEFORM_BAR_WIDTH = 2.dp
internal val WAVEFORM_BAR_MAX_HALF = 10.dp
internal const val WAVEFORM_BAR_MIN_HALF_OF_RAIL = 0.72f
internal const val WAVEFORM_UNPLAYED_ALPHA = 0.46f
internal const val WAVEFORM_BUFFERED_ALPHA = 0.32f
private val WAVEFORM_STOP_RADIUS = 2.dp
private const val WAVEFORM_STOP_ALPHA = 0.7f

/**
 * Row 1224: where the thumb's centre sits, in px from the rail's start, for [fraction] of a rail [length] px long: Levyra's
 * `seekbarHandleCenterX`, which keeps the whole thumb ([thumbRadius]) on the rail at both ends. Pure, for test.
 */
internal fun waveformHandleOffset(fraction: Float, length: Float, thumbRadius: Float): Float {
    if (!fraction.isFinite() || !length.isFinite() || !thumbRadius.isFinite() || length <= 0f) return 0f
    val half = thumbRadius.coerceAtLeast(0f).coerceAtMost(length / 2f)
    return (fraction.coerceIn(0f, 1f) * length).coerceIn(half, length - half)
}

/**
 * Row 1224: half the height of one bar, in px: Levyra's `drawMeasuredWaveform`. [level] 0..1 maps the half-height from 72 %
 * of the [rail] height (a bar 1.44 × the rail) to [maxHalf]; [swell] 0 lays every bar down on the rail (half the rail), 1
 * stands it up. Pure, for test.
 */
internal fun waveformBarHalfHeight(level: Float, rail: Float, maxHalf: Float, swell: Float): Float {
    val minHalf = rail * WAVEFORM_BAR_MIN_HALF_OF_RAIL
    val standing = minHalf + (maxHalf - minHalf) * level.coerceIn(0f, 1f)
    return rail / 2f + (standing - rail / 2f) * swell.coerceIn(0f, 1f)
}

/**
 * Row 1224: what Levyra animates on this bar, handed over as states and read in the draw phase only, so a change redraws the
 * rail and recomposes nothing. [scrub] 0→1 while dragged (rail 5→8 dp, thumb 7→10 dp); [swell] 1 while playing and not
 * dragged (the bars stand up), 0 paused or dragged (they lie on the rail); [buffered] the fraction already buffered, or null;
 * [inset] where the rail's ends sit from the canvas's sides, when the caller widened the slider past the time labels (the new
 * design's 2 dp bleed, row 1224 review): never less than Levyra's half-rail cap, so 0 keeps Levyra's geometry.
 */
@Stable
internal class WaveformRailMotion(
    val scrub: State<Float>,
    val swell: State<Float>,
    val buffered: State<Float?>,
    val inset: Dp = 0.dp,
)

/**
 * Registry row 1201: the levels for the song on screen, in [WaveSeekEnvelope.BUCKETS] steps, or null while nothing is known
 * (the track then draws Levyra's plain rail, row 1224). Order: the envelope kept for this song (disk, read off the main thread) → the live
 * capture of the player that is playing it (first play: fills as the song plays) → null.
 *
 * Battery (rule 7): nothing here runs on a clock. The live envelope is rebuilt only when the capture has new audio AND the
 * bar recomposes anyway (it does on the position tick it already had); a song that is complete on the phone is decoded once
 * in the background ([WaveSeekDecoder]).
 */
@Composable
internal fun rememberWaveSeekLevels(): FloatArray? {
    val connection = LocalPlayerConnection.current
    val context = LocalContext.current
    val metadata by (connection?.mediaMetadata?.collectAsState() ?: remember { mutableStateOf(null) })
    val mediaId = metadata?.id
    val player = connection?.player
    // Review 1 of row 1201: the bar's range can still hold the PREVIOUS song's duration for a moment after the song
    // changes (the player screen refreshes it on its own tick). The envelope's key and the decode need THIS song's own
    // duration, so it is taken from the player, only while the player is on this song; until then nothing is asked.
    val durationMs = player?.takeIf { mediaId != null && it.currentMediaItem?.mediaId == mediaId }
        ?.duration?.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
    val storeRevision by WaveSeekStore.revision.collectAsState()

    val stored by produceState<FloatArray?>(null, mediaId, durationMs, storeRevision) {
        if (mediaId == null || durationMs <= 0L) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.IO) { WaveSeekStore.load(context, mediaId, durationMs)?.levels() }
        if (value == null && connection != null) {
            val service = connection.service
            WaveSeekDecoder.request(context, mediaId, durationMs, service.downloadCache, service.playerCache)
        }
    }
    stored?.let { return it }

    if (player == null || durationMs <= 0L) return null
    val tap = WaveSeekRuntime.tapOf(player) ?: return null
    val positionMs = player.currentPosition
    val current = tap.current
    val previous = tap.previous
    val bins = when (
        WaveSeekRules.liveCapture(
            currentStream = current.stream, currentLastUs = current.lastPositionUs, currentMaxBin = current.maxBin,
            previousStream = previous.stream, previousLastUs = previous.lastPositionUs, previousMaxBin = previous.maxBin,
            positionMs = positionMs, durationMs = durationMs,
        )
    ) {
        WaveSeekRules.CURRENT -> current
        WaveSeekRules.PREVIOUS -> previous
        else -> return null
    }
    // About once a second (4 slices a second): rebuilt only when the capture moved on.
    val step = bins.revision shr 2
    return remember(bins, bins.generation, step, durationMs) {
        WaveSeekRules.liveEnvelope(bins.peaks, bins.maxBin, durationMs)?.levels()
    }
}

/**
 * The «Forma de onda» rail, drawn as Levyra's bar (row 1224): a 5 dp rounded rail from the thumb on, with its end stop and the
 * buffered part; over it [WAVEFORM_BAR_COUNT] round bars 2 dp wide, centred, the played ones (clipped exactly at the thumb) in
 * [SliderColors.activeTrackColor] and the rest in [SliderColors.inactiveTrackColor] at ≥ 46 %; then a round thumb in
 * [SliderColors.thumbColor] with a 3 dp clear ring cut through rail and bars. With no levels yet the played part is the rail
 * itself. Disabled colours when [enabled] is false (a Listen Together guest). The caller passes no thumb to the Slider: the
 * thumb is drawn here. The slider's value and [motion] are read in the draw phase only, so the position tick redraws this
 * canvas and recomposes nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WaveformSliderTrack(
    sliderState: SliderState,
    colors: SliderColors,
    enabled: Boolean,
    levels: FloatArray?,
    modifier: Modifier = Modifier,
    motion: () -> WaveformRailMotion? = { null },
) {
    val played = if (enabled) colors.activeTrackColor else colors.disabledActiveTrackColor
    val rest = if (enabled) colors.inactiveTrackColor else colors.disabledInactiveTrackColor
    val thumb = if (enabled) colors.thumbColor else colors.disabledThumbColor
    // Levyra's floors only while enabled: a Listen Together guest keeps the faint disabled rail, so played still stands out.
    val unplayedBars = if (enabled) rest.copy(alpha = maxOf(rest.alpha, WAVEFORM_UNPLAYED_ALPHA)) else rest
    val bufferedRail = if (enabled) rest.copy(alpha = maxOf(rest.alpha, WAVEFORM_BUFFERED_ALPHA)) else rest
    val stop = played.copy(alpha = played.alpha * WAVEFORM_STOP_ALPHA)
    Spacer(
        modifier
            .fillMaxWidth()
            .height(WAVEFORM_TRACK_HEIGHT)
            .drawWithCache {
                val bars = levels?.let { waveSeekBars(it, WAVEFORM_BAR_COUNT) }?.takeIf { it.isNotEmpty() }
                val rtl = layoutDirection == LayoutDirection.Rtl
                val notch = Path()
                onDrawBehind {
                    val range = sliderState.trackRange
                    val span = range.endInclusive - range.start
                    val fraction = if (span <= 0f) 0f else
                        ((sliderState.value.coerceIn(range.start, range.endInclusive) - range.start) / span).coerceIn(0f, 1f)
                    val now = motion()
                    val scrub = now?.scrub?.value ?: 0f
                    val swell = now?.swell?.value ?: 1f
                    val buffered = maxOf(now?.buffered?.value ?: 0f, fraction).coerceIn(0f, 1f)
                    val rail = WAVEFORM_RAIL.toPx() + (WAVEFORM_RAIL_DRAGGED - WAVEFORM_RAIL).toPx() * scrub
                    val thumbRadius = WAVEFORM_THUMB_RADIUS.toPx() +
                        (WAVEFORM_THUMB_RADIUS_DRAGGED - WAVEFORM_THUMB_RADIUS).toPx() * scrub
                    val start = maxOf(rail / 2f, (now?.inset ?: 0.dp).toPx())
                    val length = (size.width - 2f * start).coerceAtLeast(0f)
                    val head = start + waveformHandleOffset(fraction, length, thumbRadius)
                    val y = center.y
                    val corner = CornerRadius(rail / 2f, rail / 2f)
                    fun x(px: Float) = if (rtl) size.width - px else px
                    // A horizontal piece of the rail from [from] to [to] px along it, mirrored when right-to-left.
                    fun piece(color: Color, from: Float, to: Float) {
                        if (to <= from) return
                        drawRoundRect(color, Offset(minOf(x(from), x(to)), y - rail / 2f), Size(to - from, rail), corner)
                    }
                    val headX = x(head)
                    notch.reset()
                    notch.addOval(Rect(Offset(headX, y), thumbRadius + WAVEFORM_NOTCH_GAP.toPx()))
                    clipPath(notch, ClipOp.Difference) {
                        // What is still to play: the rail, its end stop and the buffered part, from the thumb on.
                        clipRect(left = if (rtl) 0f else headX, right = if (rtl) headX else size.width) {
                            piece(rest, start, start + length)
                            drawCircle(stop, WAVEFORM_STOP_RADIUS.toPx(), Offset(x(start + length - WAVEFORM_STOP_RADIUS.toPx()), y))
                            piece(bufferedRail, start, start + buffered * length)
                        }
                        if (bars == null) {
                            piece(played, start, head)
                        } else {
                            val slot = length / bars.size
                            val barWidth = minOf(WAVEFORM_BAR_WIDTH.toPx(), slot * 0.58f).coerceAtLeast(1f)
                            val barCorner = CornerRadius(barWidth / 2f, barWidth / 2f)
                            val maxHalf = WAVEFORM_BAR_MAX_HALF.toPx()
                            fun drawBars(color: Color) {
                                for (i in bars.indices) {
                                    val half = waveformBarHalfHeight(bars[i], rail, maxHalf, swell)
                                    val along = x(start + (i + 0.5f) * slot)
                                    drawRoundRect(color, Offset(along - barWidth / 2f, y - half), Size(barWidth, half * 2f), barCorner)
                                }
                            }
                            drawBars(unplayedBars)
                            clipRect(left = if (rtl) headX else 0f, right = if (rtl) size.width else headX) {
                                drawBars(played)
                            }
                        }
                    }
                    drawCircle(thumb, thumbRadius, Offset(headX, y))
                }
            },
    )
}
