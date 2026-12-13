

package iad1tya.echo.music.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TargetBasedAnimation
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.ThumbnailCornerRadius
import iad1tya.echo.music.ui.newui.AuraAmbientMotion
import kotlinx.coroutines.delay
import kotlin.random.Random

@Composable
fun PlayingIndicator(
    color: Color,
    modifier: Modifier = Modifier,
    bars: Int = 3,
    barWidth: Dp = 4.dp,
    cornerRadius: Dp = ThumbnailCornerRadius,
) {
    val heights =
        remember {
            List(bars) {
                mutableFloatStateOf(0.1f)
            }
        }

    // Row 1156: the same spring to a new random height per bar and the same 50 ms rest as before, but sampled at the ambient
    // clock's 15 fps ([AuraAmbientMotion.TICK_MS]) instead of at the panel's rate: the bars sit in the pages the shell's glass
    // blurs, so each of their frames made the bar and the mini blur again, for as long as the music played. Only the drawing is
    // invalidated, and `withFrameNanos` stops with the app in the background.
    LaunchedEffect(Unit) {
        delay(300)
        val animations = Array(bars) { nextPlayingBarAnimation(heights[it].floatValue) }
        val startNanos = LongArray(bars) { -1L }
        while (true) {
            withFrameNanos { frameNanos ->
                for (i in 0 until bars) {
                    if (startNanos[i] < 0L) startNanos[i] = frameNanos
                    val playNanos = frameNanos - startNanos[i]
                    heights[i].floatValue = animations[i].getValueFromNanos(playNanos)
                    if (playNanos >= animations[i].durationNanos + PLAYING_BAR_REST_NANOS) {
                        animations[i] = nextPlayingBarAnimation(heights[i].floatValue)
                        startNanos[i] = frameNanos
                    }
                }
            }
            delay(AuraAmbientMotion.TICK_MS)
        }
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = modifier,
    ) {
        heights.forEach { barHeight ->
            Canvas(
                modifier =
                Modifier
                    .fillMaxHeight()
                    .width(barWidth),
            ) {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x = 0f, y = size.height * (1 - barHeight.floatValue)),
                    size = size.copy(height = barHeight.floatValue * size.height),
                    cornerRadius = CornerRadius(cornerRadius.toPx()),
                )
            }
        }
    }
}

/** The 50 ms each bar rested between two heights. */
private const val PLAYING_BAR_REST_NANOS = 50_000_000L

/** Animatable's own default spring for a Float, from [from] to a random height. */
private fun nextPlayingBarAnimation(from: Float) = TargetBasedAnimation(
    animationSpec = spring(visibilityThreshold = Spring.DefaultDisplacementThreshold),
    typeConverter = Float.VectorConverter,
    initialValue = from,
    targetValue = Random.nextFloat() * 0.9f + 0.1f,
)

@Composable
fun PlayingIndicatorBox(
    modifier: Modifier = Modifier,
    isActive: Boolean,
    playWhenReady: Boolean,
    color: Color = Color.White,
) {
    // isActive gates the wrapper's visibility; [playWhenReady] receives the screen's ALREADY-collected
    // playing state (isPlaying/isEffectivelyPlaying — false on pause and at STATE_ENDED), selecting
    // bars vs. the play icon, so the bars still appear the moment playback starts.
    AnimatedVisibility(
        visible = isActive,
        enter = fadeIn(tween(500)),
        exit = fadeOut(tween(500)),
    ) {
        // This block is composed ONLY for the single ACTIVE row of a screen (isActive gates it), so
        // this playbackState read is one live collection app-wide — NOT the old per-row re-subscribe
        // that every visible list row paid. It keeps the bars honest where the boolean alone can't:
        // no animation while the track is still buffering and the play icon at STATE_ENDED, so the
        // infinite bar animation never runs when nothing is audible (battery/heat rule). Fallback
        // STATE_READY (no player connection in scope) trusts [playWhenReady] alone.
        // While CASTING the LOCAL player sits idle although the cast device is audibly playing, so the
        // STATE_READY gate must not suppress the bars: [playWhenReady] is already cast-aware in callers
        // (isEffectivelyPlaying = castIsPlaying while casting), so trust it alone in that case.
        val playerConnection = LocalPlayerConnection.current
        val playbackState by (
            playerConnection?.playbackState?.collectAsState()
                ?: remember { mutableStateOf(Player.STATE_READY) }
            )
        val isCasting by (
            playerConnection?.service?.castConnectionHandler?.isCasting?.collectAsState()
                ?: remember { mutableStateOf(false) }
            )
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier,
        ) {
            if (playWhenReady && (playbackState == Player.STATE_READY || isCasting)) {
                PlayingIndicator(
                    color = color,
                    modifier = Modifier.height(24.dp),
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.play),
                    contentDescription = null,
                    tint = color,
                )
            }
        }
    }
}
