package iad1tya.echo.music.ui.tv

import android.view.KeyEvent as NativeKeyEvent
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
 * the top bar and the bottom shade fade out after [HIDE_AFTER_MS] without a key and the title card fades in at the bottom left
 * ([TvVideoTitleCard], owner 2026-12-24: only over a video). Any key brings everything back, and that first key does nothing else — OK never
 * pauses, Left/Right never seek, Back never closes the player. The controls are only transparent, never removed: the focus
 * stays where it was. Main thread only.
 */
internal object TvVideoChrome {
    const val HIDE_AFTER_MS = 5_000L

    /** The chrome is faded out (read by the player and the top bar). */
    var hidden by mutableStateOf(false)

    /** Bumped on every key press: the hide timer starts again from it (read with snapshotFlow, never in a composition). */
    val presses = mutableIntStateOf(0)

    /** Something of the shell is over the player («Suscripción Pro», the Aura menu): the chrome stays as it is. */
    var shellOverlayOpen by mutableStateOf(false)

    private var swallowUp: Int? = null

    /**
     * One key of the remote. True when it is consumed: the press that brought the chrome back, its auto-repeats and its release
     * (held, it would seek or move the focus). The media and volume keys show the chrome and still do their job.
     */
    fun onKey(keyCode: Int, down: Boolean, repeat: Boolean = false): Boolean {
        if (down) {
            if (repeat && swallowUp == keyCode) return true
            if (swallowUp != keyCode) swallowUp = null
            presses.intValue++
            if (!hidden) return false
            hidden = false
            if (keyCode in PASS_THROUGH_KEYS) return false
            swallowUp = keyCode
            return true
        }
        if (swallowUp == keyCode) {
            swallowUp = null
            return true
        }
        return false
    }

    /** Play/pause, next, previous, stop and volume of the remote: never swallowed. */
    private val PASS_THROUGH_KEYS = setOf(
        NativeKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, NativeKeyEvent.KEYCODE_MEDIA_PLAY, NativeKeyEvent.KEYCODE_MEDIA_PAUSE,
        NativeKeyEvent.KEYCODE_MEDIA_NEXT, NativeKeyEvent.KEYCODE_MEDIA_PREVIOUS, NativeKeyEvent.KEYCODE_MEDIA_STOP,
        NativeKeyEvent.KEYCODE_MEDIA_FAST_FORWARD, NativeKeyEvent.KEYCODE_MEDIA_REWIND, NativeKeyEvent.KEYCODE_HEADSETHOOK,
        NativeKeyEvent.KEYCODE_VOLUME_UP, NativeKeyEvent.KEYCODE_VOLUME_DOWN, NativeKeyEvent.KEYCODE_VOLUME_MUTE,
    )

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

/**
 * When the chrome may hide: a video's picture on screen, playing, the player open, nothing (lyrics, queue, a menu) over it, and a
 * remote to bring it back — never with a touchscreen (the TV interface chosen on a tablet: a tap would land on invisible buttons). Pure.
 */
internal fun tvVideoChromeArmed(
    videoShown: Boolean,
    playing: Boolean,
    playerOpen: Boolean,
    overlayOpen: Boolean,
    touchscreen: Boolean = false,
): Boolean = videoShown && playing && playerOpen && !overlayOpen && !touchscreen

/** Every key of the remote, seen first by [TvVideoChrome] (on the player and on the top bar: where the focus is while it is up). */
internal fun Modifier.tvVideoChromeKeys(): Modifier = onPreviewKeyEvent { event ->
    when (event.type) {
        KeyEventType.KeyDown -> TvVideoChrome.onKey(event.nativeKeyEvent.keyCode, down = true, repeat = event.nativeKeyEvent.repeatCount > 0)
        KeyEventType.KeyUp -> TvVideoChrome.onKey(event.nativeKeyEvent.keyCode, down = false)
        else -> false
    }
}
