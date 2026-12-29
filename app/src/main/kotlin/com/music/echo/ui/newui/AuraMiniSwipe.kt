package iad1tya.echo.music.ui.newui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Row 2340: the way back of a swiped mini, about a quarter of a second; under half a pixel from its rest it is there. */
internal val AuraMiniSwipeReturn = spring(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMedium,
    visibilityThreshold = 0.5f,
)

/** Row 2340: the song never waits longer than this for the mini, whatever happens to the frames (slow phone, app left). */
internal const val AURA_MINI_SWIPE_MAX_WAIT_MS = 300L

/**
 * Row 2340 (owner 2026-12-29): brings the swiped mini back to the middle and changes the song THEN. The change runs on the main
 * thread (queue, service, every screen that shows the song); done on release it froze the mini on its way back.
 * [changeSong] runs exactly once: at rest, when a new drag takes the mini over, when the scope ends, or at the time limit.
 */
internal suspend fun returnMiniThenChangeSong(offsetX: Animatable<Float, AnimationVector1D>, changeSong: () -> Unit) {
    var changed = false
    val changeOnce = {
        if (!changed) {
            changed = true
            changeSong()
        }
    }
    try {
        coroutineScope {
            val limit = launch {
                delay(AURA_MINI_SWIPE_MAX_WAIT_MS)
                changeOnce()
            }
            offsetX.animateTo(0f, AuraMiniSwipeReturn)
            limit.cancel()
        }
    } finally {
        changeOnce()
    }
}
