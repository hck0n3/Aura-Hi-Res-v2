/*
 * The bar drawing is adapted from Levyra-deepsound (https://github.com/LUC4N3X/Levyra-deepsound), commit 6749643,
 * app/src/main/java/com/luc4n3x/levyra/ui/components/PremiumSeekbar.kt (drawMeasuredWaveform).
 * Copyright 2026 LUC4N3X and Levyra contributors. SPDX-License-Identifier: GPL-3.0-only
 * Modified for Aura Hi-Res (registry row 1201): one pass, each bar in the played or the unplayed colour, Material's
 * SliderColors (enabled and disabled), right-to-left, a flat bar while nothing is known. See THIRD-PARTY-NOTICES.md.
 */
package iad1tya.echo.music.ui.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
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
private val WAVEFORM_SLOT = 3.dp
private val WAVEFORM_BAR = 2.dp

/**
 * Registry row 1201: the levels for the song on screen, in [WaveSeekEnvelope.BUCKETS] steps, or null while nothing is known
 * (the track then draws a flat bar). Order: the envelope kept for this song (disk, read off the main thread) → the live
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
 * The «Forma de onda» rail: one bar per [WAVEFORM_SLOT], the played ones in [SliderColors.activeTrackColor] and the rest in
 * [SliderColors.inactiveTrackColor] (their disabled versions when [enabled] is false, e.g. a Listen Together guest). The
 * slider's value is read in the draw phase only, so the position tick redraws this canvas and recomposes nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WaveformSliderTrack(
    sliderState: SliderState,
    colors: SliderColors,
    enabled: Boolean,
    levels: FloatArray?,
    modifier: Modifier = Modifier,
) {
    val played = if (enabled) colors.activeTrackColor else colors.disabledActiveTrackColor
    val rest = if (enabled) colors.inactiveTrackColor else colors.disabledInactiveTrackColor
    Spacer(
        modifier
            .fillMaxWidth()
            .height(WAVEFORM_TRACK_HEIGHT)
            .drawWithCache {
                val slot = WAVEFORM_SLOT.toPx()
                val count = (size.width / slot).toInt().coerceAtLeast(1)
                val bars = levels?.let { waveSeekBars(it, count) }
                val barWidth = WAVEFORM_BAR.toPx()
                val maxHalf = size.height / 2f
                val minHalf = barWidth / 2f
                val rtl = layoutDirection == LayoutDirection.Rtl
                val step = size.width / count
                onDrawBehind {
                    val range = sliderState.trackRange
                    val span = range.endInclusive - range.start
                    val fraction = if (span <= 0f) 0f else
                        ((sliderState.value.coerceIn(range.start, range.endInclusive) - range.start) / span).coerceIn(0f, 1f)
                    val head = size.width * fraction
                    for (i in 0 until count) {
                        val along = (i + 0.5f) * step
                        val level = bars?.get(i) ?: WaveSeekEnvelope.RESTING
                        val half = (maxHalf * level).coerceAtLeast(minHalf)
                        val x = if (rtl) size.width - along else along
                        drawLine(
                            color = if (along <= head) played else rest,
                            start = Offset(x, center.y - half + minHalf),
                            end = Offset(x, center.y + half - minHalf),
                            strokeWidth = barWidth,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            },
    )
}
