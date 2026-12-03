package iad1tya.echo.music.ui.tv

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import iad1tya.echo.music.utils.LeanMode

/**
 * How a TV page comes in and goes (owner 2026-12-03: «sus animaciones también», Spotify on Android TV): never the phone's
 * full-width slide — a quick fade with a slight grow for the page that arrives ([TV_PAGE_ENTER_MS]) and a quicker fade for
 * the one that leaves ([TV_PAGE_EXIT_MS]). Layer animations only (alpha, scale), no re-layout. «Modo ligero» turns them off,
 * as it does the phone's.
 */
internal object TvNavMotion {
    fun enter(): EnterTransition =
        if (LeanMode.isOn()) {
            EnterTransition.None
        } else {
            fadeIn(tween(TV_PAGE_ENTER_MS, easing = FastOutSlowInEasing)) +
                scaleIn(tween(TV_PAGE_ENTER_MS, easing = FastOutSlowInEasing), initialScale = TV_PAGE_ENTER_SCALE)
        }

    fun exit(): ExitTransition =
        if (LeanMode.isOn()) ExitTransition.None else fadeOut(tween(TV_PAGE_EXIT_MS))
}

/** A page's entrance and exit on the TV. */
internal const val TV_PAGE_ENTER_MS = 220
internal const val TV_PAGE_EXIT_MS = 150
internal const val TV_PAGE_ENTER_SCALE = 0.97f
