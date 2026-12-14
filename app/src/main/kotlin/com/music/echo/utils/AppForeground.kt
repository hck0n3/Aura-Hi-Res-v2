package iad1tya.echo.music.utils

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide "is the UI on screen" flag, for work that has no Compose lifecycle of its own
 * (battery/heat audit 2026-10-20).
 *
 * Compose already pauses its FRAME clock when the activity stops (screen off, another app on top), but
 * a ViewModel loop or a `LaunchedEffect { while (true) { delay(..) } }` is not driven by frames and keeps
 * running for as long as the composition exists — which is the whole life of the process while music plays.
 * Anything that only exists to feed a visible screen should park on this instead of ticking with the screen
 * off. Fed by `MainActivity.onStart` / `onStop`, next to `AuraVisualizerHub.setAppVisible`.
 *
 * Starts `false`: until the activity reports STARTED there is no UI to feed. The workers and the playback path never
 * read this — audio keeps going exactly as before; the service reads it only to skip work nobody can see at that moment.
 */
object AppForeground {
    private val _visible = MutableStateFlow(false)

    /** True between `MainActivity.onStart` and `onStop`. */
    val visible: StateFlow<Boolean> = _visible.asStateFlow()

    fun set(visible: Boolean) {
        _visible.value = visible
    }

    private val _inPictureInPicture = MutableStateFlow(false)

    /**
     * Row 1274: true while `MainActivity` floats as a picture-in-picture window — still started, so [visible] stays true,
     * but the home screen is showing around it. [visible] keeps its meaning for everyone else.
     */
    val inPictureInPicture: StateFlow<Boolean> = _inPictureInPicture.asStateFlow()

    fun setPictureInPicture(inPip: Boolean) {
        _inPictureInPicture.value = inPip
    }
}
