package iad1tya.echo.music.ui.tv

import android.graphics.Rect
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView

// The remote's short ways on the TV pages (owner 2026-12-31, row 2377): Down always leads to the songs, the videos or the cards.

/** Where the page's songs, videos or cards are: the target of every short way. Plain fields: nothing is drawn from them. */
@Stable
internal class TvMusicTarget {
    val requester = FocusRequester()

    /** The first song, on a page whose list starts with something else (chips, doors): where the first visit lands. */
    val first = FocusRequester()
    var hasFocus = false
    var visited = false

    /** Asks twice at most: a list around it turns the first request to what it remembers; the second one is already inside it. */
    fun request(): Boolean {
        if (!visited && tvRequestFocus(first)) return tvRequestFocus(first)
        return tvRequestFocus(requester) && (hasFocus || tvRequestFocus(requester))
    }
}

/** Marks [target]'s place. */
internal fun Modifier.tvMusic(target: TvMusicTarget): Modifier =
    this.focusRequester(target.requester).onFocusChanged {
        target.hasFocus = it.hasFocus
        if (it.hasFocus) target.visited = true
    }

/** Marks [target]'s first song, when this is it ([isFirst]). */
internal fun Modifier.tvFirstSong(target: TvMusicTarget, isFirst: Boolean): Modifier =
    if (isFirst) this.focusRequester(target.first) else this

/**
 * On a page's root: Down from the top bar lands on [music] (its songs or cards; the one the remote left there, when there is
 * one), never on what the page draws above or beside it. Those stay one press away, Up or to the left. While [music] is not on
 * screen (still loading, or [active] says no) the move is Compose's own.
 */
internal fun Modifier.tvDownTo(music: TvMusicTarget, active: () -> Boolean = { true }): Modifier = this
    .focusProperties {
        onEnter = {
            if (requestedFocusDirection == FocusDirection.Down && active()) music.request()
        }
    }
    .focusGroup()

/**
 * On the column at the left of a page (cover, name, buttons): Down goes to [TvFocusMemory.music] straight from the big play
 * ([TvFocusMemory.play]), and from the others past the last one below; coming back from the songs lands on the big play, or on
 * the chosen one of [chips] (marked with [tvFirstSong]) when the remote left from them.
 */
@Composable
internal fun Modifier.tvBesideMusic(memory: TvFocusMemory, chips: TvMusicTarget? = null): Modifier {
    val focusManager = LocalFocusManager.current
    val walk = remember { TvColumnWalk() }
    val view = LocalView.current
    return this
        .onKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
            if (event.key == Key.DirectionRight) {
                val fromChips = chips?.hasFocus == true
                val from = Rect().also(view::getFocusedRect)
                if (!focusManager.moveFocus(FocusDirection.Right)) return@onKeyEvent false
                val to = Rect().also(view::getFocusedRect)
                // The end of a line of buttons: what is beside it is the music, not a button of another line.
                if (!memory.music.hasFocus && (to.top >= from.bottom || to.bottom <= from.top)) memory.music.request()
                walk.fromChips = fromChips
                return@onKeyEvent true
            }
            if (event.key != Key.DirectionDown) return@onKeyEvent false
            if (memory.play.hasFocus && memory.music.request()) return@onKeyEvent true
            walk.searching = true
            walk.left = false
            val moved = try {
                focusManager.moveFocus(FocusDirection.Down)
            } finally {
                walk.searching = false
            }
            moved && !walk.left || memory.music.request()
        }
        .focusProperties {
            onEnter = {
                if (requestedFocusDirection == FocusDirection.Left && !(walk.fromChips && chips != null && tvRequestFocus(chips.first))) tvRequestFocus(memory.play.requester)
            }
            onExit = {
                if (walk.searching) {
                    walk.left = true
                    cancelFocusChange()
                } else {
                    walk.fromChips = chips?.hasFocus == true
                }
            }
        }
        .focusGroup()
}

/** One Down press inside [tvBesideMusic]: while it searches, the column does not let the remote out. Plain fields. */
private class TvColumnWalk {
    var searching = false
    var left = false
    var fromChips = false
}
