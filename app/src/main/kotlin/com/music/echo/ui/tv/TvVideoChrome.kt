package iad1tya.echo.music.ui.tv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

/**
 * Owner 2026-12-08 («que a los 5 segundos se oculte todo y quede el mini reproductor animado con el título a la izquierda; al
 * pulsar el mando vuelve a aparecer todo»): while a video plays in the full-screen TV player, with nothing over it, the controls,
 * the bar's tabs and avatar and the bottom shade fade out after [HIDE_AFTER_MS] without a key; the now-playing chip stays, in its
 * closed look (title, artist, level bars). Any key brings everything back, and that first key does nothing else — OK never
 * pauses, Left/Right never seek, Back never closes the player. The controls are only transparent, never removed: the focus
 * stays where it was. Main thread only.
 */
internal object TvVideoChrome {
    const val HIDE_AFTER_MS = 5_000L

    /** The chrome is faded out (read by the player and the top bar). */
    var hidden by mutableStateOf(false)

    /** Bumped on every key press: the hide timer starts again from it (read with snapshotFlow, never in a composition). */
    val presses = mutableIntStateOf(0)

    private var swallowUp: Int? = null

    /** One key of the remote. True when it is consumed: the press that brought the chrome back, and its release. */
    fun onKey(keyCode: Int, down: Boolean): Boolean {
        if (down) {
            presses.intValue++
            if (!hidden) return false
            hidden = false
            swallowUp = keyCode
            return true
        }
        if (swallowUp == keyCode) {
            swallowUp = null
            return true
        }
        return false
    }

    /** Back while hidden only brings the chrome back (Back may reach the app as a callback, not as a key). */
    fun show() {
        presses.intValue++
        hidden = false
    }

    fun reset() {
        hidden = false
        swallowUp = null
    }
}

/** When the chrome may hide: a video's picture on screen, playing, the player open and nothing (lyrics, queue, a menu) over it. Pure. */
internal fun tvVideoChromeArmed(videoShown: Boolean, playing: Boolean, playerOpen: Boolean, overlayOpen: Boolean): Boolean =
    videoShown && playing && playerOpen && !overlayOpen

/** Every key of the remote, seen first by [TvVideoChrome] (on the player and on the top bar: where the focus is while it is up). */
internal fun Modifier.tvVideoChromeKeys(): Modifier = onPreviewKeyEvent { event ->
    when (event.type) {
        KeyEventType.KeyDown -> TvVideoChrome.onKey(event.nativeKeyEvent.keyCode, down = true)
        KeyEventType.KeyUp -> TvVideoChrome.onKey(event.nativeKeyEvent.keyCode, down = false)
        else -> false
    }
}
